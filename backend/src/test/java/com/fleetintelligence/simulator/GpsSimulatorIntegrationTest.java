package com.fleetintelligence.simulator;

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
import org.springframework.data.domain.PageRequest;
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
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerSimPass123!",
        "app.simulator.enabled=true",
        "app.simulator.interval-ms=200",
        "app.simulator.base-latitude=40.7128",
        "app.simulator.base-longitude=-74.0060"
})
class GpsSimulatorIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerSimPass123!";
    private static final String VIEWER_EMAIL = "viewer-sim@fleetapp.local";
    private static final String DRIVER1_EMAIL = "driver1-sim@fleetapp.local";
    private static final String DRIVER2_EMAIL = "driver2-sim@fleetapp.local";
    private static final String TEST_PASSWORD = "SimTestPass123!";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @LocalServerPort
    private int port;

    @Autowired
    private GpsSimulatorService simulatorService;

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
    private Driver driver3;
    private Vehicle vehicle1;
    private Vehicle vehicle2;
    private Vehicle unassignedVehicle;
    private Vehicle maintenanceVehicle;
    private Vehicle inactiveVehicle;
    private Assignment assignment1;
    private Assignment assignment2;

    @BeforeEach
    void setUp() {
        ensureUser(VIEWER_EMAIL, UserRole.VIEWER);
        driver1 = createDriver("Sim Driver 1", DRIVER1_EMAIL, "SIM-DRV-1");
        driver2 = createDriver("Sim Driver 2", DRIVER2_EMAIL, "SIM-DRV-2");
        driver3 = createDriver("Sim Driver 3", "driver3-sim@fleetapp.local", "SIM-DRV-3");

        vehicle1 = vehicleRepository.saveAndFlush(
                new Vehicle("SIM-VEH-1", "Tata", "Prima", 2024, "Truck", "16 tons", VehicleStatus.ACTIVE));
        vehicle2 = vehicleRepository.saveAndFlush(
                new Vehicle("SIM-VEH-2", "Volvo", "FH16", 2024, "Trailer", "25 tons", VehicleStatus.ACTIVE));
        unassignedVehicle = vehicleRepository.saveAndFlush(
                new Vehicle("SIM-VEH-3", "Isuzu", "D-Max", 2023, "Pickup", "1.5 tons", VehicleStatus.ACTIVE));
        maintenanceVehicle = vehicleRepository.saveAndFlush(
                new Vehicle("SIM-VEH-4", "Eicher", "Pro", 2023, "Van", "2 tons", VehicleStatus.MAINTENANCE));
        inactiveVehicle = vehicleRepository.saveAndFlush(
                new Vehicle("SIM-VEH-5", "Ashok", "Dost", 2022, "Van", "1 ton", VehicleStatus.INACTIVE));

        assignment1 = assignmentRepository.saveAndFlush(new Assignment(driver1, vehicle1, Instant.now().minusSeconds(60)));
        assignment2 = assignmentRepository.saveAndFlush(new Assignment(driver2, vehicle2, Instant.now().minusSeconds(60)));
        // Create an active assignment on a non-ACTIVE vehicle to verify simulator filters by vehicle status too.
        assignmentRepository.saveAndFlush(new Assignment(driver3, maintenanceVehicle, Instant.now().minusSeconds(60)));
    }

    @AfterEach
    void cleanUp() {
        simulatorService.stop();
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
                new Driver(user, name, "+91 9000000009", license, LocalDate.now().plusYears(2), DriverStatus.ACTIVE));
    }

    @Test
    void onlyManagerCanControlAndInspectSimulator() throws Exception {
        BrowserSessionClient viewer = login(VIEWER_EMAIL, TEST_PASSWORD);
        assertThat(viewer.get("/api/simulator/status").statusCode()).isEqualTo(403);
        assertThat(viewer.postEmpty("/api/simulator/start").statusCode()).isEqualTo(403);
        assertThat(viewer.postEmpty("/api/simulator/stop").statusCode()).isEqualTo(403);

        BrowserSessionClient driver = login(DRIVER1_EMAIL, TEST_PASSWORD);
        assertThat(driver.get("/api/simulator/status").statusCode()).isEqualTo(403);
        assertThat(driver.postEmpty("/api/simulator/start").statusCode()).isEqualTo(403);
        assertThat(driver.postEmpty("/api/simulator/stop").statusCode()).isEqualTo(403);
    }

    @Test
    void simulatorLifecycleFiltersVehiclesMovesCoordinatesStopsCleanlyAndRespectsEndedAssignments() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        // Start simulator (plus repeated start to verify idempotency / no duplicate tasks)
        HttpResponse<String> start1 = manager.postEmpty("/api/simulator/start");
        assertThat(start1.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(start1.body()).get("enabled").asBoolean()).isTrue();
        assertThat(OBJECT_MAPPER.readTree(start1.body()).get("running").asBoolean()).isTrue();

        HttpResponse<String> start2 = manager.postEmpty("/api/simulator/start");
        assertThat(start2.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(start2.body()).get("running").asBoolean()).isTrue();

        // Wait for at least 3 ticks so both vehicles advance across multiple points
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (simulatorService.getStatus().ticksCompleted() >= 3) {
                break;
            }
            Thread.sleep(100);
        }
        assertThat(simulatorService.getStatus().ticksCompleted()).isGreaterThanOrEqualTo(3);

        // Stop simulator and verify no subsequent ticks accumulate
        HttpResponse<String> stopRes = manager.postEmpty("/api/simulator/stop");
        assertThat(stopRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(stopRes.body()).get("running").asBoolean()).isFalse();

        long countAtStop = locationRepository.count();
        Thread.sleep(600);
        assertThat(locationRepository.count()).isEqualTo(countAtStop);

        // Only vehicle1 and vehicle2 (ACTIVE with ACTIVE assignments) received updates
        List<VehicleLocation> v1Locs = locationRepository.findLatestForVehicle(vehicle1.getId(), PageRequest.of(0, 50));
        List<VehicleLocation> v2Locs = locationRepository.findLatestForVehicle(vehicle2.getId(), PageRequest.of(0, 50));
        assertThat(v1Locs.size()).isGreaterThanOrEqualTo(3);
        assertThat(v2Locs.size()).isGreaterThanOrEqualTo(3);
        assertThat(v1Locs).allSatisfy(loc -> {
            assertThat(loc.getSource()).isEqualTo(LocationSource.SIMULATOR);
            assertThat(loc.getDevice()).isNull();
            assertThat(loc.getAssignment().getId()).isEqualTo(assignment1.getId());
        });
        assertThat(v2Locs).allSatisfy(loc -> {
            assertThat(loc.getSource()).isEqualTo(LocationSource.SIMULATOR);
            assertThat(loc.getAssignment().getId()).isEqualTo(assignment2.getId());
        });

        // Coordinates change across ticks (not identical every tick) and differ between vehicles
        assertThat(v1Locs.getFirst().getLatitude()).isNotEqualTo(v1Locs.getLast().getLatitude());
        assertThat(v1Locs.getFirst().getLongitude()).isNotEqualTo(v1Locs.getLast().getLongitude());
        assertThat(v1Locs.getFirst().getLatitude()).isNotEqualTo(v2Locs.getFirst().getLatitude());

        // Zero updates for unassigned, maintenance, and inactive vehicles
        assertThat(locationRepository.existsByVehicleId(unassignedVehicle.getId())).isFalse();
        assertThat(locationRepository.existsByVehicleId(maintenanceVehicle.getId())).isFalse();
        assertThat(locationRepository.existsByVehicleId(inactiveVehicle.getId())).isFalse();

        // End assignment1, restart briefly, confirm vehicle1 stops receiving updates while vehicle2 continues
        int v1BeforeRestart = v1Locs.size();
        int v2BeforeRestart = v2Locs.size();
        assertThat(manager.patchEmpty("/api/assignments/" + assignment1.getId() + "/end").statusCode()).isEqualTo(200);

        long ticksBeforeRestart = simulatorService.getStatus().ticksCompleted();
        assertThat(manager.postEmpty("/api/simulator/start").statusCode()).isEqualTo(200);
        deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (simulatorService.getStatus().ticksCompleted() >= ticksBeforeRestart + 2) {
                break;
            }
            Thread.sleep(100);
        }
        assertThat(manager.postEmpty("/api/simulator/stop").statusCode()).isEqualTo(200);

        int v1AfterRestart = locationRepository.findLatestForVehicle(vehicle1.getId(), PageRequest.of(0, 100)).size();
        int v2AfterRestart = locationRepository.findLatestForVehicle(vehicle2.getId(), PageRequest.of(0, 100)).size();
        assertThat(v1AfterRestart).isEqualTo(v1BeforeRestart);
        assertThat(v2AfterRestart).isGreaterThan(v2BeforeRestart);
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
            addCsrf(builder);
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> postEmpty(String path) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .POST(HttpRequest.BodyPublishers.noBody());
            addCsrf(builder);
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> patchEmpty(String path) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .method("PATCH", HttpRequest.BodyPublishers.noBody());
            addCsrf(builder);
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }

        private void addCsrf(HttpRequest.Builder builder) {
            String csrf = cookieManager.getCookieStore().get(URI.create(baseUrl)).stream()
                    .filter(cookie -> "XSRF-TOKEN".equals(cookie.getName()))
                    .map(HttpCookie::getValue)
                    .findFirst()
                    .orElse(null);
            if (csrf != null) {
                builder.header("X-XSRF-TOKEN", csrf);
            }
        }
    }
}
