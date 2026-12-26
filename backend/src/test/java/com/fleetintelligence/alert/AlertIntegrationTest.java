package com.fleetintelligence.alert;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.driver.Driver;
import com.fleetintelligence.driver.DriverRepository;
import com.fleetintelligence.driver.DriverStatus;
import com.fleetintelligence.geofence.Geofence;
import com.fleetintelligence.geofence.GeofenceEvent;
import com.fleetintelligence.geofence.GeofenceEventRepository;
import com.fleetintelligence.geofence.GeofenceRepository;
import com.fleetintelligence.geofence.GeofenceStatus;
import com.fleetintelligence.geofence.GeofenceVehicleStateRepository;
import com.fleetintelligence.location.IngestLocationRequest;
import com.fleetintelligence.location.LocationIngestionService;
import com.fleetintelligence.location.LocationSource;
import com.fleetintelligence.location.VehicleLocationRepository;
import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRepository;
import com.fleetintelligence.user.UserRole;
import com.fleetintelligence.vehicle.Vehicle;
import com.fleetintelligence.vehicle.VehicleRepository;
import com.fleetintelligence.vehicle.VehicleStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerAlertPass123!"
})
class AlertIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerAlertPass123!";
    private static final String VIEWER_EMAIL = "viewer-alert@fleetapp.local";
    private static final String DRIVER1_EMAIL = "driver1-alert@fleetapp.local";
    private static final String DRIVER2_EMAIL = "driver2-alert@fleetapp.local";
    private static final String TEST_PASSWORD = "AlertTestPass123!";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final double CENTER_LAT = 12.9716;
    private static final double CENTER_LNG = 77.5946;
    private static final double OUTSIDE_LAT = 12.9900;
    private static final double OUTSIDE_LNG = 77.5946;

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @LocalServerPort
    private int port;

    @Autowired
    private AlertRepository alertRepository;

    @Autowired
    private AlertReadRepository alertReadRepository;

    @Autowired
    private AlertService alertService;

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
    private LocationIngestionService locationIngestionService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Driver driver1;
    private Driver driver2;
    private Vehicle vehicle1;
    private Vehicle vehicle2;
    private Geofence depot;
    private Assignment assignment1;
    private Assignment assignment2;

    @BeforeEach
    void setUp() {
        ensureUser(VIEWER_EMAIL, UserRole.VIEWER);
        driver1 = createDriver("Alert Driver 1", DRIVER1_EMAIL, "ALERT-DRV-1");
        driver2 = createDriver("Alert Driver 2", DRIVER2_EMAIL, "ALERT-DRV-2");
        vehicle1 = vehicleRepository.saveAndFlush(
                new Vehicle("ALERT-VEH-1", "Tata", "Prima", 2024, "Truck", "16 tons", VehicleStatus.ACTIVE));
        vehicle2 = vehicleRepository.saveAndFlush(
                new Vehicle("ALERT-VEH-2", "Volvo", "FH16", 2024, "Trailer", "25 tons", VehicleStatus.ACTIVE));
        depot = geofenceRepository.saveAndFlush(
                new Geofence("Alert Depot", null, CENTER_LAT, CENTER_LNG, 500.0, GeofenceStatus.ACTIVE));
        assignment1 = assignmentRepository.saveAndFlush(
                new Assignment(driver1, vehicle1, Instant.now().minus(3, ChronoUnit.HOURS)));
        assignment2 = assignmentRepository.saveAndFlush(
                new Assignment(driver2, vehicle2, Instant.now().minus(3, ChronoUnit.HOURS)));
    }

    @AfterEach
    void cleanUp() {
        alertReadRepository.deleteAll();
        alertRepository.deleteAll();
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
    void alertsGeneratedOnEnterAndExitWithUniqueEventConstraint() {
        Instant t0 = Instant.now().minus(30, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS);

        // Baseline outside -> no event, no alert
        ingestAt(vehicle1, OUTSIDE_LAT, OUTSIDE_LNG, t0);
        assertThat(alertRepository.count()).isZero();

        // ENTER -> INFO alert
        ingestAt(vehicle1, CENTER_LAT, CENTER_LNG, t0.plusSeconds(30));
        // EXIT -> WARNING alert
        ingestAt(vehicle1, OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(60));

        var alerts = alertRepository.findAll();
        assertThat(alerts).hasSize(2);
        assertThat(alerts).anySatisfy(a -> {
            assertThat(a.getAlertType()).isEqualTo(AlertType.GEOFENCE_ENTER);
            assertThat(a.getSeverity()).isEqualTo(AlertSeverity.INFO);
            assertThat(a.getMessage()).contains("ALERT-VEH-1").contains("entered").contains("Alert Depot");
        });
        assertThat(alerts).anySatisfy(a -> {
            assertThat(a.getAlertType()).isEqualTo(AlertType.GEOFENCE_EXIT);
            assertThat(a.getSeverity()).isEqualTo(AlertSeverity.WARNING);
            assertThat(a.getMessage()).contains("ALERT-VEH-1").contains("exited").contains("Alert Depot");
        });

        // Duplicate alert for same geofence event rejected by DB unique constraint
        GeofenceEvent existingEvent = eventRepository.findAll().getFirst();
        Alert duplicate = new Alert(AlertType.GEOFENCE_ENTER, AlertSeverity.INFO, "Duplicate", existingEvent);
        assertThatThrownBy(() -> alertRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void inactiveGeofenceGeneratesNoAlerts() {
        depot.setStatus(GeofenceStatus.INACTIVE);
        geofenceRepository.saveAndFlush(depot);

        Instant t0 = Instant.now().minus(20, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS);
        ingestAt(vehicle1, OUTSIDE_LAT, OUTSIDE_LNG, t0);
        ingestAt(vehicle1, CENTER_LAT, CENTER_LNG, t0.plusSeconds(30));

        assertThat(eventRepository.count()).isZero();
        assertThat(alertRepository.count()).isZero();
    }

    @Test
    void perUserReadIsolationMarkOneAndMarkAllAndFilters() throws Exception {
        Instant t0 = Instant.now().minus(25, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS);
        ingestAt(vehicle1, OUTSIDE_LAT, OUTSIDE_LNG, t0);
        ingestAt(vehicle1, CENTER_LAT, CENTER_LNG, t0.plusSeconds(30)); // ENTER v1
        ingestAt(vehicle1, OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(60)); // EXIT v1
        ingestAt(vehicle2, OUTSIDE_LAT, OUTSIDE_LNG, t0);
        ingestAt(vehicle2, CENTER_LAT, CENTER_LNG, t0.plusSeconds(30)); // ENTER v2

        AuthSession manager = loginAs(MANAGER_EMAIL, MANAGER_PASSWORD);
        AuthSession viewer = loginAs(VIEWER_EMAIL, TEST_PASSWORD);

        // Both Manager and Viewer see all 3 unread alerts
        assertThat(OBJECT_MAPPER.readTree(sendGet(manager, "/api/alerts/unread-count").body()).get("unreadCount").asLong())
                .isEqualTo(3L);
        assertThat(OBJECT_MAPPER.readTree(sendGet(viewer, "/api/alerts/unread-count").body()).get("unreadCount").asLong())
                .isEqualTo(3L);

        // Filters & limits
        JsonNode warnings = OBJECT_MAPPER.readTree(sendGet(manager, "/api/alerts?severity=WARNING").body());
        assertThat(warnings).hasSize(1);
        assertThat(warnings.get(0).get("alertType").asText()).isEqualTo("GEOFENCE_EXIT");

        JsonNode v1Enters = OBJECT_MAPPER.readTree(
                sendGet(manager, "/api/alerts?alertType=GEOFENCE_ENTER&vehicleId=" + vehicle1.getId()).body());
        assertThat(v1Enters).hasSize(1);
        long firstAlertId = v1Enters.get(0).get("id").asLong();

        assertThat(sendGet(manager, "/api/alerts?limit=0").statusCode()).isEqualTo(400);
        assertThat(sendGet(manager, "/api/alerts?limit=501").statusCode()).isEqualTo(400);

        // Manager marks one alert read (idempotent) -> Manager unread=2, Viewer unread still=3
        HttpResponse<String> readRes = sendEmpty(manager, "PATCH", "/api/alerts/" + firstAlertId + "/read");
        assertThat(readRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(readRes.body()).get("read").asBoolean()).isTrue();
        assertThat(sendEmpty(manager, "PATCH", "/api/alerts/" + firstAlertId + "/read").statusCode()).isEqualTo(200);

        assertThat(OBJECT_MAPPER.readTree(sendGet(manager, "/api/alerts/unread-count").body()).get("unreadCount").asLong())
                .isEqualTo(2L);
        assertThat(OBJECT_MAPPER.readTree(sendGet(viewer, "/api/alerts/unread-count").body()).get("unreadCount").asLong())
                .isEqualTo(3L);

        JsonNode managerUnread = OBJECT_MAPPER.readTree(sendGet(manager, "/api/alerts?unreadOnly=true").body());
        assertThat(managerUnread).hasSize(2);

        // Viewer marks all read -> Viewer unread=0, Manager unread still=2
        assertThat(sendEmpty(viewer, "POST", "/api/alerts/mark-all-read").statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(sendGet(viewer, "/api/alerts/unread-count").body()).get("unreadCount").asLong())
                .isZero();
        assertThat(OBJECT_MAPPER.readTree(sendGet(manager, "/api/alerts/unread-count").body()).get("unreadCount").asLong())
                .isEqualTo(2L);

        // Missing alert -> 404
        assertThat(sendGet(manager, "/api/alerts/999999").statusCode()).isEqualTo(404);
    }

    @Test
    void driverScopedToOwnActiveAndEndedAssignmentsAndCannotAccessOthers() throws Exception {
        Instant t0 = Instant.now().minus(40, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS);
        ingestAt(vehicle1, OUTSIDE_LAT, OUTSIDE_LNG, t0);
        ingestAt(vehicle1, CENTER_LAT, CENTER_LNG, t0.plusSeconds(30)); // driver1 alert (active then ended)
        ingestAt(vehicle2, OUTSIDE_LAT, OUTSIDE_LNG, t0);
        ingestAt(vehicle2, CENTER_LAT, CENTER_LNG, t0.plusSeconds(30)); // driver2 alert

        // End driver1's assignment so it becomes historical
        assignment1.end(t0.plusSeconds(120));
        assignmentRepository.saveAndFlush(assignment1);

        AuthSession driver1Session = loginAs(DRIVER1_EMAIL, TEST_PASSWORD);
        AuthSession driver2Session = loginAs(DRIVER2_EMAIL, TEST_PASSWORD);

        // Driver 1 sees ONLY their own historical alert
        JsonNode d1Alerts = OBJECT_MAPPER.readTree(sendGet(driver1Session, "/api/alerts").body());
        assertThat(d1Alerts).hasSize(1);
        assertThat(d1Alerts.get(0).get("vehicleId").asLong()).isEqualTo(vehicle1.getId());
        long d1AlertId = d1Alerts.get(0).get("id").asLong();

        // Arbitrary vehicleId filter cannot bypass driver scoping
        JsonNode d1AttemptV2 = OBJECT_MAPPER.readTree(
                sendGet(driver1Session, "/api/alerts?vehicleId=" + vehicle2.getId()).body());
        assertThat(d1AttemptV2).isEmpty();

        // Driver 2's alert ID is forbidden (403) for Driver 1 on both GET and PATCH /read
        JsonNode d2Alerts = OBJECT_MAPPER.readTree(sendGet(driver2Session, "/api/alerts").body());
        assertThat(d2Alerts).hasSize(1);
        long d2AlertId = d2Alerts.get(0).get("id").asLong();

        assertThat(sendGet(driver1Session, "/api/alerts/" + d2AlertId).statusCode()).isEqualTo(403);
        assertThat(sendEmpty(driver1Session, "PATCH", "/api/alerts/" + d2AlertId + "/read").statusCode())
                .isEqualTo(403);

        // Driver 1 mark-all-read only affects Driver 1's alert, leaving Driver 2's unread
        assertThat(sendEmpty(driver1Session, "POST", "/api/alerts/mark-all-read").statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(sendGet(driver1Session, "/api/alerts/unread-count").body())
                .get("unreadCount").asLong()).isZero();
        assertThat(OBJECT_MAPPER.readTree(sendGet(driver2Session, "/api/alerts/unread-count").body())
                .get("unreadCount").asLong()).isEqualTo(1L);
        assertThat(OBJECT_MAPPER.readTree(sendGet(driver1Session, "/api/alerts/" + d1AlertId).body())
                .get("read").asBoolean()).isTrue();
    }

    @Test
    void mandatoryTransactionBoundaryAndRollbackConsistency() {
        Instant t0 = Instant.now().minus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MICROS);
        ingestAt(vehicle1, OUTSIDE_LAT, OUTSIDE_LNG, t0);
        ingestAt(vehicle1, CENTER_LAT, CENTER_LNG, t0.plusSeconds(30));
        GeofenceEvent existingEvent = eventRepository.findAll().getFirst();

        // Calling createFromGeofenceEvent outside a transaction is rejected
        assertThatThrownBy(() -> alertService.createFromGeofenceEvent(existingEvent))
                .isInstanceOf(IllegalTransactionStateException.class);

        long locCount = locationRepository.count();
        long stateCount = stateRepository.count();
        long eventCount = eventRepository.count();
        long alertCount = alertRepository.count();

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
            ingestAt(vehicle1, OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(60));
            throw new IllegalStateException("Simulated rollback after EXIT");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(locationRepository.count()).isEqualTo(locCount);
        assertThat(stateRepository.count()).isEqualTo(stateCount);
        assertThat(eventRepository.count()).isEqualTo(eventCount);
        assertThat(alertRepository.count()).isEqualTo(alertCount);
    }

    private void ingestAt(Vehicle vehicle, double lat, double lng, Instant recordedAt) {
        locationIngestionService.ingest(new IngestLocationRequest(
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

    private HttpResponse<String> sendEmpty(AuthSession session, String method, String path) throws Exception {
        return session.client().send(
                HttpRequest.newBuilder(URI.create(session.baseUrl() + path))
                        .header("X-XSRF-TOKEN", session.csrfToken())
                        .method(method, HttpRequest.BodyPublishers.noBody())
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
