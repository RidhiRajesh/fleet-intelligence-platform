package com.fleetintelligence.geofence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.driver.Driver;
import com.fleetintelligence.driver.DriverRepository;
import com.fleetintelligence.driver.DriverStatus;
import com.fleetintelligence.location.IngestLocationRequest;
import com.fleetintelligence.location.LocationIngestionService;
import com.fleetintelligence.location.LocationSource;
import com.fleetintelligence.location.VehicleLocation;
import com.fleetintelligence.location.VehicleLocationRepository;
import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRepository;
import com.fleetintelligence.user.UserRole;
import com.fleetintelligence.vehicle.Vehicle;
import com.fleetintelligence.vehicle.VehicleConflictException;
import com.fleetintelligence.vehicle.VehicleRepository;
import com.fleetintelligence.vehicle.VehicleService;
import com.fleetintelligence.vehicle.VehicleStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerGeoPass123!"
})
class GeofenceIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerGeoPass123!";
    private static final String VIEWER_EMAIL = "viewer-geo@fleetapp.local";
    private static final String DRIVER_EMAIL = "driver-geo@fleetapp.local";
    private static final String TEST_PASSWORD = "GeoTestPass123!";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final double CENTER_LAT = 12.9716;
    private static final double CENTER_LNG = 77.5946;
    private static final double OUTSIDE_LAT = 12.9900; // ~2.05 km north
    private static final double OUTSIDE_LNG = 77.5946;

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @LocalServerPort
    private int port;

    @Autowired
    private GeofenceRepository geofenceRepository;

    @Autowired
    private GeofenceVehicleStateRepository stateRepository;

    @Autowired
    private GeofenceEventRepository eventRepository;

    @Autowired
    private VehicleLocationRepository locationRepository;

    @Autowired
    private AssignmentRepository assignmentRepository;

    @Autowired
    private DriverRepository driverRepository;

    @Autowired
    private VehicleRepository vehicleRepository;

    @Autowired
    private VehicleService vehicleService;

    @Autowired
    private LocationIngestionService locationIngestionService;

    @Autowired
    private GeofenceEventEvaluator geofenceEventEvaluator;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Vehicle vehicle;
    private Assignment assignment;

    @BeforeEach
    void setUp() {
        ensureUser(VIEWER_EMAIL, UserRole.VIEWER);
        Driver driver = createDriver("Geo Driver", DRIVER_EMAIL, "GEO-DRV-1");
        vehicle = vehicleRepository.saveAndFlush(
                new Vehicle("GEO-VEH-1", "Tata", "Prima", 2024, "Truck", "16 tons", VehicleStatus.ACTIVE));
        assignment = assignmentRepository.saveAndFlush(
                new Assignment(driver, vehicle, Instant.now().minus(2, ChronoUnit.HOURS)));
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM alert_reads");
        jdbcTemplate.update("DELETE FROM alerts");
        eventRepository.deleteAll();
        stateRepository.deleteAll();
        geofenceRepository.deleteAll();
        locationRepository.deleteAll();
        assignmentRepository.deleteAll();
        driverRepository.deleteAll();
        vehicleRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM SPRING_SESSION");
        userRepository.findAll().stream()
                .filter(user -> !MANAGER_EMAIL.equals(user.getEmail()) && !VIEWER_EMAIL.equals(user.getEmail()))
                .forEach(userRepository::delete);
    }

    @Test
    void crudValidationAndDuplicateNameEnforcement() throws Exception {
        AuthSession manager = loginAs(MANAGER_EMAIL, MANAGER_PASSWORD);

        // Create valid geofence (name whitespace normalized)
        HttpResponse<String> createdRes = sendJson(manager, "POST", "/api/geofences", Map.of(
                "name", "  Central   Depot  ",
                "description", "Main yard",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 500.0
        ));
        assertThat(createdRes.statusCode()).isEqualTo(201);
        JsonNode created = OBJECT_MAPPER.readTree(createdRes.body());
        long geofenceId = created.get("id").asLong();
        assertThat(created.get("name").asText()).isEqualTo("Central Depot");
        assertThat(created.get("geofenceType").asText()).isEqualTo("CIRCLE");
        assertThat(created.get("status").asText()).isEqualTo("ACTIVE");

        // Duplicate name (case-insensitive) -> 409
        HttpResponse<String> dupRes = sendJson(manager, "POST", "/api/geofences", Map.of(
                "name", "central depot",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 300.0
        ));
        assertThat(dupRes.statusCode()).isEqualTo(409);

        // Validation failures -> 400
        assertThat(sendJson(manager, "POST", "/api/geofences", Map.of(
                "name", "   ",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 500.0
        )).statusCode()).isEqualTo(400);

        assertThat(sendJson(manager, "POST", "/api/geofences", Map.of(
                "name", "Bad Lat",
                "centerLatitude", 95.0,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 500.0
        )).statusCode()).isEqualTo(400);

        assertThat(sendJson(manager, "POST", "/api/geofences", Map.of(
                "name", "Bad Lng",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", -185.0,
                "radiusMeters", 500.0
        )).statusCode()).isEqualTo(400);

        assertThat(sendJson(manager, "POST", "/api/geofences", Map.of(
                "name", "Too Small",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 9.9
        )).statusCode()).isEqualTo(400);

        assertThat(sendJson(manager, "POST", "/api/geofences", Map.of(
                "name", "Too Large",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 100_000.1
        )).statusCode()).isEqualTo(400);

        // Missing geofence -> 404
        assertThat(sendGet(manager, "/api/geofences/999999").statusCode()).isEqualTo(404);

        // Read back
        HttpResponse<String> getRes = sendGet(manager, "/api/geofences/" + geofenceId);
        assertThat(getRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(getRes.body()).get("radiusMeters").asDouble()).isEqualTo(500.0);
    }

    @Test
    void circleContainmentAndBoundaryBehaviour() {
        assertThat(GeofenceGeometry.containsPoint(CENTER_LAT, CENTER_LNG, 500.0, CENTER_LAT, CENTER_LNG)).isTrue();
        double distanceToOutside = GeofenceGeometry.haversineMeters(CENTER_LAT, CENTER_LNG, OUTSIDE_LAT, OUTSIDE_LNG);
        assertThat(distanceToOutside).isGreaterThan(1900.0);
        assertThat(GeofenceGeometry.containsPoint(CENTER_LAT, CENTER_LNG, 500.0, OUTSIDE_LAT, OUTSIDE_LNG)).isFalse();
        assertThat(GeofenceGeometry.containsPoint(CENTER_LAT, CENTER_LNG, distanceToOutside, OUTSIDE_LAT, OUTSIDE_LNG))
                .isTrue();
    }

    @Test
    void baselineEnterExitNoDuplicatesAndOutOfOrderTimestamps() {
        Geofence depot = geofenceRepository.saveAndFlush(
                new Geofence("Depot Alpha", null, CENTER_LAT, CENTER_LNG, 500.0, GeofenceStatus.ACTIVE));

        Instant t0 = Instant.now().minus(30, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS);

        // 1. First reading outside -> silent baseline
        ingestAt(OUTSIDE_LAT, OUTSIDE_LNG, t0);
        assertThat(eventRepository.count()).isZero();
        assertThat(stateRepository.findAll()).hasSize(1);
        assertThat(stateRepository.findAll().getFirst().isInside()).isFalse();

        // 2. Repeated outside -> no event
        ingestAt(OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(30));
        assertThat(eventRepository.count()).isZero();

        // 3. Outside -> Inside -> ENTER event with exact vehicle/assignment/location refs
        var enterLoc = ingestAt(CENTER_LAT, CENTER_LNG, t0.plusSeconds(60));
        assertThat(eventRepository.findAll()).hasSize(1);
        GeofenceEvent enterEvent = eventRepository.findAll().getFirst();
        assertThat(enterEvent.getEventType()).isEqualTo(GeofenceEventType.ENTER);
        assertThat(enterEvent.getGeofence().getId()).isEqualTo(depot.getId());
        assertThat(enterEvent.getVehicle().getId()).isEqualTo(vehicle.getId());
        assertThat(enterEvent.getAssignment().getId()).isEqualTo(assignment.getId());
        assertThat(enterEvent.getLocation().getId()).isEqualTo(enterLoc.id());
        assertThat(enterEvent.getRecordedAt()).isEqualTo(t0.plusSeconds(60));

        // 4. Repeated inside -> no duplicate ENTER
        ingestAt(CENTER_LAT, CENTER_LNG, t0.plusSeconds(90));
        assertThat(eventRepository.count()).isEqualTo(1);

        // 5. Out-of-order older reading outside -> must NOT flip state or emit EXIT
        ingestAt(OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(45));
        assertThat(eventRepository.count()).isEqualTo(1);
        assertThat(stateRepository.findAll().getFirst().isInside()).isTrue();
        assertThat(stateRepository.findAll().getFirst().getLastRecordedAt()).isEqualTo(t0.plusSeconds(90));

        // 6. Inside -> Outside -> EXIT event
        var exitLoc = ingestAt(OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(120));
        assertThat(eventRepository.count()).isEqualTo(2);
        GeofenceEvent latest = eventRepository.findAll().stream()
                .filter(e -> e.getEventType() == GeofenceEventType.EXIT)
                .findFirst()
                .orElseThrow();
        assertThat(latest.getLocation().getId()).isEqualTo(exitLoc.id());
        assertThat(latest.getAssignment().getId()).isEqualTo(assignment.getId());

        // Vehicle deletion is protected when referenced by geofence events
        assertThatThrownBy(() -> vehicleService.deleteVehicle(vehicle.getId()))
                .isInstanceOf(VehicleConflictException.class);
    }

    @Test
    void firstReadingInsideEstablishesBaselineSilently() {
        geofenceRepository.saveAndFlush(
                new Geofence("Depot Inside Start", null, CENTER_LAT, CENTER_LNG, 500.0, GeofenceStatus.ACTIVE));

        Instant t0 = Instant.now().minus(10, ChronoUnit.MINUTES);
        ingestAt(CENTER_LAT, CENTER_LNG, t0);
        assertThat(eventRepository.count()).isZero();
        assertThat(stateRepository.findAll().getFirst().isInside()).isTrue();

        ingestAt(OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(60));
        assertThat(eventRepository.findAll()).hasSize(1);
        assertThat(eventRepository.findAll().getFirst().getEventType()).isEqualTo(GeofenceEventType.EXIT);
    }

    @Test
    void deactivationReactivationAndGeometryResetPreserveHistory() throws Exception {
        AuthSession manager = loginAs(MANAGER_EMAIL, MANAGER_PASSWORD);

        HttpResponse<String> createdRes = sendJson(manager, "POST", "/api/geofences", Map.of(
                "name", "North Yard",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 500.0
        ));
        long geofenceId = OBJECT_MAPPER.readTree(createdRes.body()).get("id").asLong();

        Instant t0 = Instant.now().minus(20, ChronoUnit.MINUTES);
        ingestAt(OUTSIDE_LAT, OUTSIDE_LNG, t0);
        ingestAt(CENTER_LAT, CENTER_LNG, t0.plusSeconds(30)); // ENTER (#1)
        assertThat(eventRepository.count()).isEqualTo(1);

        // Deactivate -> historical event preserved, no new events generated
        assertThat(sendJson(manager, "PATCH", "/api/geofences/" + geofenceId + "/status",
                Map.of("status", "INACTIVE")).statusCode()).isEqualTo(200);
        ingestAt(OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(60));
        assertThat(eventRepository.count()).isEqualTo(1);

        // Reactivate -> historical event still preserved
        assertThat(sendJson(manager, "PATCH", "/api/geofences/" + geofenceId + "/status",
                Map.of("status", "ACTIVE")).statusCode()).isEqualTo(200);

        // Update geometry -> vehicle state reset; next reading establishes new baseline silently
        assertThat(sendJson(manager, "PUT", "/api/geofences/" + geofenceId, Map.of(
                "name", "North Yard",
                "description", "Expanded radius",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 1000.0
        )).statusCode()).isEqualTo(200);
        assertThat(stateRepository.count()).isZero();
        assertThat(eventRepository.count()).isEqualTo(1); // preserved

        // First reading after geometry change establishes baseline silently
        ingestAt(OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(90));
        assertThat(eventRepository.count()).isEqualTo(1);
        assertThat(stateRepository.count()).isEqualTo(1);

        // Subsequent transition emits ENTER (#2)
        ingestAt(CENTER_LAT, CENTER_LNG, t0.plusSeconds(120));
        assertThat(eventRepository.count()).isEqualTo(2);
    }

    @Test
    void roleAuthorizationEnforcedForManagerViewerAndDriver() throws Exception {
        AuthSession manager = loginAs(MANAGER_EMAIL, MANAGER_PASSWORD);
        AuthSession viewer = loginAs(VIEWER_EMAIL, TEST_PASSWORD);
        AuthSession driver = loginAs(DRIVER_EMAIL, TEST_PASSWORD);

        HttpResponse<String> createdRes = sendJson(manager, "POST", "/api/geofences", Map.of(
                "name", "Port Zone",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 500.0
        ));
        assertThat(createdRes.statusCode()).isEqualTo(201);
        long geofenceId = OBJECT_MAPPER.readTree(createdRes.body()).get("id").asLong();

        // Generate one ENTER event
        Instant t0 = Instant.now().minus(5, ChronoUnit.MINUTES);
        ingestAt(OUTSIDE_LAT, OUTSIDE_LNG, t0);
        ingestAt(CENTER_LAT, CENTER_LNG, t0.plusSeconds(30));

        // Viewer: read allowed, writes forbidden
        assertThat(sendGet(viewer, "/api/geofences").statusCode()).isEqualTo(200);
        assertThat(sendGet(viewer, "/api/geofences/" + geofenceId).statusCode()).isEqualTo(200);
        HttpResponse<String> viewerEvents = sendGet(viewer, "/api/geofence-events?geofenceId=" + geofenceId);
        assertThat(viewerEvents.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(viewerEvents.body())).hasSize(1);

        assertThat(sendJson(viewer, "POST", "/api/geofences", Map.of(
                "name", "Viewer Zone",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 300.0
        )).statusCode()).isEqualTo(403);
        assertThat(sendJson(viewer, "PUT", "/api/geofences/" + geofenceId, Map.of(
                "name", "Port Zone",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 300.0
        )).statusCode()).isEqualTo(403);
        assertThat(sendJson(viewer, "PATCH", "/api/geofences/" + geofenceId + "/status",
                Map.of("status", "INACTIVE")).statusCode()).isEqualTo(403);

        // Driver: all geofence and geofence-event endpoints forbidden
        assertThat(sendGet(driver, "/api/geofences").statusCode()).isEqualTo(403);
        assertThat(sendGet(driver, "/api/geofences/" + geofenceId).statusCode()).isEqualTo(403);
        assertThat(sendGet(driver, "/api/geofence-events").statusCode()).isEqualTo(403);
        assertThat(sendJson(driver, "POST", "/api/geofences", Map.of(
                "name", "Driver Zone",
                "centerLatitude", CENTER_LAT,
                "centerLongitude", CENTER_LNG,
                "radiusMeters", 300.0
        )).statusCode()).isEqualTo(403);
    }

    @Test
    void concurrentFirstReadingsEstablishSingleBaselineWithoutConstraintFailure() throws Exception {
        geofenceRepository.saveAndFlush(
                new Geofence("Concurrent Zone", null, CENTER_LAT, CENTER_LNG, 500.0, GeofenceStatus.ACTIVE));

        Instant t0 = Instant.now().minus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS);
        VehicleLocation loc1 = locationRepository.saveAndFlush(new VehicleLocation(
                vehicle, null, assignment, OUTSIDE_LAT, OUTSIDE_LNG, 40.0, 90.0, 5.0, t0, LocationSource.DEVICE_API));
        VehicleLocation loc2 = locationRepository.saveAndFlush(new VehicleLocation(
                vehicle, null, assignment, CENTER_LAT, CENTER_LNG, 40.0, 90.0, 5.0, t0.plusSeconds(30), LocationSource.DEVICE_API));

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> f1 = executor.submit(() -> {
                ready.countDown();
                awaitLatch(start);
                txTemplate.executeWithoutResult(status -> geofenceEventEvaluator.evaluate(loc1));
            });
            Future<?> f2 = executor.submit(() -> {
                ready.countDown();
                awaitLatch(start);
                txTemplate.executeWithoutResult(status -> geofenceEventEvaluator.evaluate(loc2));
            });

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            f1.get(15, TimeUnit.SECONDS);
            f2.get(15, TimeUnit.SECONDS);
        }

        // Exactly one state row exists, no unique-constraint failure occurred,
        // and the final state reflects the newer loc2 (inside).
        assertThat(stateRepository.findAll()).hasSize(1);
        GeofenceVehicleState state = stateRepository.findAll().getFirst();
        assertThat(state.isInside()).isTrue();
        assertThat(state.getLastRecordedAt()).isEqualTo(loc2.getRecordedAt());
        assertThat(state.getLastLocation().getId()).isEqualTo(loc2.getId());
        // If loc1 inserted baseline first (outside), loc2 emitted 1 ENTER; if loc2 inserted first (inside), loc1 was stale (0 events).
        assertThat(eventRepository.count()).isLessThanOrEqualTo(1);
    }

    @Test
    void mandatoryTransactionBoundaryAndRollbackConsistency() {
        geofenceRepository.saveAndFlush(
                new Geofence("Rollback Zone", null, CENTER_LAT, CENTER_LNG, 500.0, GeofenceStatus.ACTIVE));

        Instant t0 = Instant.now().minus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS);
        VehicleLocation detached = locationRepository.saveAndFlush(new VehicleLocation(
                vehicle, null, assignment, OUTSIDE_LAT, OUTSIDE_LNG, 30.0, 0.0, 5.0, t0, LocationSource.DEVICE_API));

        // Propagation.MANDATORY rejects calls outside an active transaction
        assertThatThrownBy(() -> geofenceEventEvaluator.evaluate(detached))
                .isInstanceOf(IllegalTransactionStateException.class);

        long initialLocCount = locationRepository.count();
        long initialStateCount = stateRepository.count();
        long initialEventCount = eventRepository.count();

        // Rollback after ingestion removes location, state, and event together
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
            ingestAt(OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(10));
            ingestAt(CENTER_LAT, CENTER_LNG, t0.plusSeconds(20));
            throw new IllegalStateException("Simulated failure after ingestion");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(locationRepository.count()).isEqualTo(initialLocCount);
        assertThat(stateRepository.count()).isEqualTo(initialStateCount);
        assertThat(eventRepository.count()).isEqualTo(initialEventCount);
    }

    private void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for concurrent start latch");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted waiting for latch", ex);
        }
    }

    private com.fleetintelligence.location.VehicleLocationResponse ingestAt(double lat, double lng, Instant recordedAt) {
        return locationIngestionService.ingest(new IngestLocationRequest(
                vehicle.getId(),
                null,
                lat,
                lng,
                40.0,
                90.0,
                5.0,
                recordedAt,
                LocationSource.DEVICE_API
        ));
    }

    private Driver createDriver(String fullName, String email, String licenseNumber) {
        User user = ensureUser(email, UserRole.DRIVER);
        return driverRepository.saveAndFlush(new Driver(
                user,
                fullName,
                "9876543210",
                licenseNumber,
                LocalDate.now().plusYears(2),
                DriverStatus.ACTIVE
        ));
    }

    private User ensureUser(String email, UserRole role) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseGet(() -> userRepository.saveAndFlush(
                        new User(email, passwordEncoder.encode(TEST_PASSWORD), role, true)));
    }

    private record AuthSession(HttpClient client, String baseUrl, String csrfToken) {
    }

    private AuthSession loginAs(String email, String password) throws Exception {
        String baseUrl = "http://localhost:" + port;
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient client = HttpClient.newBuilder().cookieHandler(cookieManager).build();

        client.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/auth/csrf")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        String csrf = cookieValue(cookieManager, baseUrl, "XSRF-TOKEN");

        HttpRequest loginReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/auth/login"))
                .header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.ofString(OBJECT_MAPPER.writeValueAsString(Map.of(
                        "email", email,
                        "password", password
                ))))
                .build();
        assertThat(client.send(loginReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        client.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/auth/csrf")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        return new AuthSession(client, baseUrl, cookieValue(cookieManager, baseUrl, "XSRF-TOKEN"));
    }

    private HttpResponse<String> sendGet(AuthSession session, String path) throws Exception {
        return session.client().send(
                HttpRequest.newBuilder(URI.create(session.baseUrl() + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private HttpResponse<String> sendJson(AuthSession session, String method, String path, Object body) throws Exception {
        return session.client().send(
                HttpRequest.newBuilder(URI.create(session.baseUrl() + path))
                        .header("Content-Type", "application/json")
                        .header("X-XSRF-TOKEN", session.csrfToken())
                        .method(method, HttpRequest.BodyPublishers.ofString(OBJECT_MAPPER.writeValueAsString(body)))
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private String cookieValue(CookieManager cookieManager, String baseUrl, String name) {
        return cookieManager.getCookieStore().get(URI.create(baseUrl)).stream()
                .filter(cookie -> name.equals(cookie.getName()))
                .map(HttpCookie::getValue)
                .findFirst()
                .orElse(null);
    }
}
