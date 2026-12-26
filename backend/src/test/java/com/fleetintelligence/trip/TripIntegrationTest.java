package com.fleetintelligence.trip;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.driver.Driver;
import com.fleetintelligence.driver.DriverRepository;
import com.fleetintelligence.driver.DriverStatus;
import com.fleetintelligence.location.LocationSource;
import com.fleetintelligence.location.VehicleLocation;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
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
import static org.assertj.core.api.Assertions.within;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerTripPass123!"
})
class TripIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerTripPass123!";
    private static final String VIEWER_EMAIL = "viewer-trip@fleetapp.local";
    private static final String DRIVER1_EMAIL = "driver1-trip@fleetapp.local";
    private static final String DRIVER2_EMAIL = "driver2-trip@fleetapp.local";
    private static final String TEST_PASSWORD = "TripTestPass123!";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @LocalServerPort
    private int port;

    @Autowired
    private VehicleLocationRepository locationRepository;

    @Autowired
    private AssignmentRepository assignmentRepository;

    @Autowired
    private DriverRepository driverRepository;

    @Autowired
    private VehicleRepository vehicleRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Driver driver1;
    private Driver driver2;
    private Vehicle vehicle1;
    private Vehicle vehicle2;

    @BeforeEach
    void setUp() {
        ensureUser(VIEWER_EMAIL, UserRole.VIEWER);
        driver1 = createDriver("Trip Driver 1", DRIVER1_EMAIL, "TRIP-DRV-1");
        driver2 = createDriver("Trip Driver 2", DRIVER2_EMAIL, "TRIP-DRV-2");

        vehicle1 = vehicleRepository.saveAndFlush(
                new Vehicle("TRIP-VEH-1", "Tata", "Prima", 2024, "Truck", "16 tons", VehicleStatus.ACTIVE));
        vehicle2 = vehicleRepository.saveAndFlush(
                new Vehicle("TRIP-VEH-2", "Volvo", "FH16", 2024, "Trailer", "25 tons", VehicleStatus.ACTIVE));
    }

    @AfterEach
    void cleanUp() {
        locationRepository.deleteAll();
        assignmentRepository.deleteAll();
        driverRepository.deleteAll();
        vehicleRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM SPRING_SESSION");
        userRepository.findAll().stream()
                .filter(user -> !MANAGER_EMAIL.equals(user.getEmail()) && !VIEWER_EMAIL.equals(user.getEmail()))
                .forEach(userRepository::delete);
    }

    private User ensureUser(String email, UserRole role) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseGet(() -> userRepository.saveAndFlush(
                        new User(email, passwordEncoder.encode(TEST_PASSWORD), role, true)));
    }

    private Driver createDriver(String name, String email, String license) {
        User user = ensureUser(email, UserRole.DRIVER);
        return driverRepository.saveAndFlush(
                new Driver(user, name, "+91 9000000008", license, LocalDate.now().plusYears(2), DriverStatus.ACTIVE));
    }

    private VehicleLocation savePoint(
            Vehicle vehicle,
            Assignment assignment,
            double lat,
            double lng,
            Double speed,
            Instant recordedAt
    ) {
        return locationRepository.saveAndFlush(new VehicleLocation(
                vehicle,
                null,
                assignment,
                lat,
                lng,
                speed,
                90.0,
                4.0,
                recordedAt,
                LocationSource.SIMULATOR
        ));
    }

    @Test
    void haversineDistanceMatchesKnownReference() {
        // ~111.19 km per degree of latitude
        double distance = TripDetectionService.haversineKm(0.0, 0.0, 1.0, 0.0);
        assertThat(distance).isCloseTo(111.195, within(0.1));
    }

    @Test
    void emptyHistoryReturnsEmptyList() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        JsonNode trips = OBJECT_MAPPER.readTree(manager.get("/api/trips").body());
        assertThat(trips).isEmpty();
    }

    @Test
    void detectsTripsWithGapSplitOutOfOrderTimestampsNullSpeedAndSinglePoint() throws Exception {
        Assignment a1 = assignmentRepository.saveAndFlush(
                new Assignment(driver1, vehicle1, Instant.now().minus(60, ChronoUnit.MINUTES)));

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        // Trip 1 (older, split by 20-minute gap, inserted out of order, includes null speed & stationary points)
        Instant t1a = now.minus(40, ChronoUnit.MINUTES);
        Instant t1b = now.minus(37, ChronoUnit.MINUTES); // same coordinates (must NOT split)
        Instant t1c = now.minus(34, ChronoUnit.MINUTES);

        // Save out of chronological order
        VehicleLocation p1c = savePoint(vehicle1, a1, 12.9800, 77.6000, null, t1c);
        VehicleLocation p1a = savePoint(vehicle1, a1, 12.9700, 77.5900, 30.0, t1a);
        savePoint(vehicle1, a1, 12.9700, 77.5900, 0.0, t1b);

        // Trip 2 (single point within 2 minutes -> IN_PROGRESS, distance 0)
        Instant t2 = now.minus(2, ChronoUnit.MINUTES);
        VehicleLocation p2 = savePoint(vehicle1, a1, 13.0000, 77.6200, null, t2);

        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        JsonNode trips = OBJECT_MAPPER.readTree(manager.get("/api/vehicles/" + vehicle1.getId() + "/trips").body());

        assertThat(trips).hasSize(2);

        // Newest first: Trip 2 (single point, IN_PROGRESS)
        JsonNode latestTrip = trips.get(0);
        assertThat(latestTrip.get("tripId").asText()).isEqualTo(a1.getId() + "-" + p2.getId() + "-" + p2.getId());
        assertThat(latestTrip.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(latestTrip.get("pointCount").asInt()).isEqualTo(1);
        assertThat(latestTrip.get("distanceKm").asDouble()).isEqualTo(0.0);
        assertThat(latestTrip.get("durationSeconds").asLong()).isZero();

        // Older: Trip 1 (3 points, COMPLETED because not latest segment, positive distance)
        JsonNode olderTrip = trips.get(1);
        String olderTripId = a1.getId() + "-" + p1a.getId() + "-" + p1c.getId();
        assertThat(olderTrip.get("tripId").asText()).isEqualTo(olderTripId);
        assertThat(olderTrip.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(olderTrip.get("pointCount").asInt()).isEqualTo(3);
        assertThat(olderTrip.get("distanceKm").asDouble()).isGreaterThan(1.0);
        assertThat(olderTrip.get("durationSeconds").asLong()).isEqualTo(360L);

        // Detail endpoint returns replay points strictly in chronological order
        HttpResponse<String> detailRes = manager.get("/api/trips/" + olderTripId);
        assertThat(detailRes.statusCode()).isEqualTo(200);
        JsonNode points = OBJECT_MAPPER.readTree(detailRes.body()).get("points");
        assertThat(points).hasSize(3);
        assertThat(points.get(0).get("id").asLong()).isEqualTo(p1a.getId());
        assertThat(points.get(2).get("id").asLong()).isEqualTo(p1c.getId());
    }

    @Test
    void separatesAssignmentsClosesEndedAssignmentAndEnforcesHistoricalDriverAccess() throws Exception {
        Instant base = Instant.now().minus(5, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);

        // Assignment 1 (driver1 -> vehicle1), then ENDED
        Assignment a1 = assignmentRepository.saveAndFlush(new Assignment(driver1, vehicle1, base.minus(20, ChronoUnit.MINUTES)));
        VehicleLocation a1p1 = savePoint(vehicle1, a1, 10.000, 20.000, 40.0, base.minus(3, ChronoUnit.MINUTES));
        VehicleLocation a1p2 = savePoint(vehicle1, a1, 10.010, 20.010, 45.0, base.minus(2, ChronoUnit.MINUTES));
        a1.end(base.minus(1, ChronoUnit.MINUTES));
        assignmentRepository.saveAndFlush(a1);

        // Assignment 2 (driver2 -> same vehicle1, ACTIVE, timestamps within 10 min of a1!)
        Assignment a2 = assignmentRepository.saveAndFlush(new Assignment(driver2, vehicle1, base.minus(50, ChronoUnit.SECONDS)));
        VehicleLocation a2p1 = savePoint(vehicle1, a2, 10.020, 20.020, 50.0, base.minus(40, ChronoUnit.SECONDS));
        VehicleLocation a2p2 = savePoint(vehicle1, a2, 10.030, 20.030, 52.0, base.minus(20, ChronoUnit.SECONDS));

        String trip1Id = a1.getId() + "-" + a1p1.getId() + "-" + a1p2.getId();
        String trip2Id = a2.getId() + "-" + a2p1.getId() + "-" + a2p2.getId();

        // MANAGER and VIEWER see both trips separately
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        BrowserSessionClient viewer = login(VIEWER_EMAIL, TEST_PASSWORD);

        JsonNode viewerTrips = OBJECT_MAPPER.readTree(viewer.get("/api/trips").body());
        assertThat(viewerTrips).hasSize(2);
        assertThat(viewerTrips.get(0).get("tripId").asText()).isEqualTo(trip2Id);
        assertThat(viewerTrips.get(0).get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(viewerTrips.get(1).get("tripId").asText()).isEqualTo(trip1Id);
        assertThat(viewerTrips.get(1).get("status").asText()).isEqualTo("COMPLETED");

        // DRIVER1 retains historical access to ended assignment trip1Id, but CANNOT view trip2Id
        BrowserSessionClient d1 = login(DRIVER1_EMAIL, TEST_PASSWORD);
        JsonNode d1Trips = OBJECT_MAPPER.readTree(d1.get("/api/trips").body());
        assertThat(d1Trips).hasSize(1);
        assertThat(d1Trips.get(0).get("tripId").asText()).isEqualTo(trip1Id);
        assertThat(d1.get("/api/trips/" + trip1Id).statusCode()).isEqualTo(200);
        assertThat(d1.get("/api/trips/" + trip2Id).statusCode()).isEqualTo(403);

        // DRIVER1 calling vehicle2 (never assigned) gets 403
        assertThat(d1.get("/api/vehicles/" + vehicle2.getId() + "/trips").statusCode()).isEqualTo(403);

        // Invalid & fabricated trip IDs
        assertThat(manager.get("/api/trips/not-a-valid-id").statusCode()).isEqualTo(400);
        assertThat(manager.get("/api/trips/" + a1.getId() + "-" + a1p1.getId() + "-999999").statusCode())
                .isEqualTo(404);
        assertThat(manager.get("/api/trips/999999-1-2").statusCode()).isEqualTo(404);
    }

    @Test
    void activeAssignmentWithStaleGpsReadingIsCompleted() throws Exception {
        Assignment a1 = assignmentRepository.saveAndFlush(
                new Assignment(driver1, vehicle1, Instant.now().minus(60, ChronoUnit.MINUTES)));
        savePoint(vehicle1, a1, 12.97, 77.59, 20.0, Instant.now().minus(25, ChronoUnit.MINUTES));

        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        JsonNode trips = OBJECT_MAPPER.readTree(manager.get("/api/trips").body());
        assertThat(trips).hasSize(1);
        assertThat(trips.get(0).get("status").asText()).isEqualTo("COMPLETED");
    }

    private BrowserSessionClient login(String email, String password) throws Exception {
        BrowserSessionClient client = new BrowserSessionClient("http://localhost:" + port);
        assertThat(client.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        assertThat(client.postJson("/api/auth/login", Map.of("email", email, "password", password)).statusCode())
                .isEqualTo(200);
        assertThat(client.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        return client;
    }

    private static final class BrowserSessionClient {

        private final String baseUrl;
        private final CookieManager cookieManager;
        private final HttpClient httpClient;

        private BrowserSessionClient(String baseUrl) {
            this.baseUrl = baseUrl;
            this.cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
            this.httpClient = HttpClient.newBuilder()
                    .cookieHandler(cookieManager)
                    .build();
        }

        private HttpResponse<String> get(String path) throws Exception {
            return httpClient.send(
                    HttpRequest.newBuilder(URI.create(baseUrl + path)).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
            );
        }

        private HttpResponse<String> postJson(String path, Object body) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(OBJECT_MAPPER.writeValueAsString(body)));
            String csrf = cookieManager.getCookieStore().get(URI.create(baseUrl)).stream()
                    .filter(cookie -> "XSRF-TOKEN".equals(cookie.getName()))
                    .map(HttpCookie::getValue)
                    .findFirst()
                    .orElse(null);
            if (csrf != null) {
                builder.header("X-XSRF-TOKEN", csrf);
            }
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
