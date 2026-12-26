package com.fleetintelligence.assignment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetintelligence.driver.Driver;
import com.fleetintelligence.driver.DriverRepository;
import com.fleetintelligence.driver.DriverStatus;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerAssignPass123!"
})
class AssignmentIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerAssignPass123!";
    private static final String VIEWER_EMAIL = "viewer-asgn@fleetapp.local";
    private static final String TEST_PASSWORD = "AssignTestPass123!";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @LocalServerPort
    private int port;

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
    private Driver inactiveDriver;
    private Vehicle vehicle1;
    private Vehicle vehicle2;
    private Vehicle maintenanceVehicle;

    @BeforeEach
    void setUp() {
        ensureUser(VIEWER_EMAIL, UserRole.VIEWER, true);

        driver1 = createDriver("Driver One", "drv1-asgn@fleetapp.local", "KA-ASGN-1", DriverStatus.ACTIVE);
        driver2 = createDriver("Driver Two", "drv2-asgn@fleetapp.local", "KA-ASGN-2", DriverStatus.ACTIVE);
        inactiveDriver = createDriver("Inactive Driver", "drv3-asgn@fleetapp.local", "KA-ASGN-3", DriverStatus.INACTIVE);

        vehicle1 = vehicleRepository.saveAndFlush(
                new Vehicle("KA-01 AS 1001", "Tata", "Prima", 2024, "Truck", "16 tons", VehicleStatus.ACTIVE));
        vehicle2 = vehicleRepository.saveAndFlush(
                new Vehicle("KA-01 AS 1002", "Volvo", "FH16", 2024, "Trailer", "25 tons", VehicleStatus.ACTIVE));
        maintenanceVehicle = vehicleRepository.saveAndFlush(
                new Vehicle("KA-01 AS 1003", "Eicher", "Pro", 2023, "Van", "2 tons", VehicleStatus.MAINTENANCE));
    }

    @AfterEach
    void cleanUp() {
        assignmentRepository.deleteAll();
        driverRepository.deleteAll();
        vehicleRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM SPRING_SESSION");
        userRepository.findAll().stream()
                .filter(user -> !MANAGER_EMAIL.equals(user.getEmail()) && !VIEWER_EMAIL.equals(user.getEmail()))
                .forEach(userRepository::delete);
    }

    private User ensureUser(String email, UserRole role, boolean enabled) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseGet(() -> userRepository.saveAndFlush(
                        new User(email, passwordEncoder.encode(TEST_PASSWORD), role, enabled)));
    }

    private Driver createDriver(String name, String email, String license, DriverStatus status) {
        User user = ensureUser(email, UserRole.DRIVER, status == DriverStatus.ACTIVE);
        return driverRepository.saveAndFlush(
                new Driver(user, name, "+91 9000000000", license, LocalDate.now().plusYears(2), status));
    }

    @Test
    void createEndAndReassignPreservesHistoryAndBlocksVehicleDeletion() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        // Create assignment
        HttpResponse<String> createRes = manager.postJson("/api/assignments",
                Map.of("driverId", driver1.getId(), "vehicleId", vehicle1.getId()));
        assertThat(createRes.statusCode()).isEqualTo(201);
        JsonNode created = OBJECT_MAPPER.readTree(createRes.body());
        long assignmentId = created.get("id").asLong();
        assertThat(created.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(created.get("endedAt").isNull()).isTrue();
        assertThat(created.get("driverId").asLong()).isEqualTo(driver1.getId());
        assertThat(created.get("vehicleId").asLong()).isEqualTo(vehicle1.getId());

        // End assignment
        HttpResponse<String> endRes = manager.patchEmpty("/api/assignments/" + assignmentId + "/end");
        assertThat(endRes.statusCode()).isEqualTo(200);
        JsonNode ended = OBJECT_MAPPER.readTree(endRes.body());
        assertThat(ended.get("status").asText()).isEqualTo("ENDED");
        assertThat(ended.get("endedAt").isNull()).isFalse();

        // Ending an already ended assignment returns 409
        assertThat(manager.patchEmpty("/api/assignments/" + assignmentId + "/end").statusCode()).isEqualTo(409);

        // Reassign driver1 to vehicle2 after ending previous assignment
        HttpResponse<String> reassignRes = manager.postJson("/api/assignments",
                Map.of("driverId", driver1.getId(), "vehicleId", vehicle2.getId()));
        assertThat(reassignRes.statusCode()).isEqualTo(201);

        // Vehicle assignment history preserves ended record on vehicle1
        HttpResponse<String> historyRes = manager.get("/api/vehicles/" + vehicle1.getId() + "/assignment-history");
        assertThat(historyRes.statusCode()).isEqualTo(200);
        JsonNode history = OBJECT_MAPPER.readTree(historyRes.body());
        assertThat(history).hasSize(1);
        assertThat(history.get(0).get("id").asLong()).isEqualTo(assignmentId);
        assertThat(history.get(0).get("status").asText()).isEqualTo("ENDED");

        // VehicleReferenceCheck prevents deleting vehicle1 even though assignment is ENDED
        HttpResponse<String> deleteVehicle1 = manager.delete("/api/vehicles/" + vehicle1.getId());
        assertThat(deleteVehicle1.statusCode()).isEqualTo(409);
        assertThat(vehicleRepository.existsById(vehicle1.getId())).isTrue();

        // Also prevents deleting vehicle2 with ACTIVE assignment
        assertThat(manager.delete("/api/vehicles/" + vehicle2.getId()).statusCode()).isEqualTo(409);
        assertThat(vehicleRepository.existsById(vehicle2.getId())).isTrue();
    }

    @Test
    void enforcesOneActiveAssignmentPerDriverAndPerVehicleAndRejectsInactive() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        assertThat(manager.postJson("/api/assignments",
                Map.of("driverId", inactiveDriver.getId(), "vehicleId", vehicle1.getId())).statusCode())
                .isEqualTo(409);
        assertThat(manager.postJson("/api/assignments",
                Map.of("driverId", driver1.getId(), "vehicleId", maintenanceVehicle.getId())).statusCode())
                .isEqualTo(409);

        assertThat(manager.postJson("/api/assignments",
                Map.of("driverId", driver1.getId(), "vehicleId", vehicle1.getId())).statusCode())
                .isEqualTo(201);

        // Same driver cannot get second active vehicle
        assertThat(manager.postJson("/api/assignments",
                Map.of("driverId", driver1.getId(), "vehicleId", vehicle2.getId())).statusCode())
                .isEqualTo(409);

        // Same vehicle cannot get second active driver
        assertThat(manager.postJson("/api/assignments",
                Map.of("driverId", driver2.getId(), "vehicleId", vehicle1.getId())).statusCode())
                .isEqualTo(409);
    }

    @Test
    void concurrentAssignmentAttemptsForSameVehicleAllowExactlyOneSuccess() throws Exception {
        BrowserSessionClient m1 = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        BrowserSessionClient m2 = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<HttpResponse<String>> f1 = executor.submit(() -> {
                ready.countDown();
                start.await();
                return m1.postJson("/api/assignments",
                        Map.of("driverId", driver1.getId(), "vehicleId", vehicle1.getId()));
            });
            Future<HttpResponse<String>> f2 = executor.submit(() -> {
                ready.countDown();
                start.await();
                return m2.postJson("/api/assignments",
                        Map.of("driverId", driver2.getId(), "vehicleId", vehicle1.getId()));
            });

            ready.await();
            start.countDown();

            List<Integer> statuses = List.of(f1.get().statusCode(), f2.get().statusCode());
            assertThat(statuses).containsExactlyInAnyOrder(201, 409);
            assertThat(assignmentRepository.count()).isEqualTo(1L);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void enforcesRoleAuthorizationAndDriverPrivacy() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        long a1Id = OBJECT_MAPPER.readTree(manager.postJson("/api/assignments",
                Map.of("driverId", driver1.getId(), "vehicleId", vehicle1.getId())).body()).get("id").asLong();
        long a2Id = OBJECT_MAPPER.readTree(manager.postJson("/api/assignments",
                Map.of("driverId", driver2.getId(), "vehicleId", vehicle2.getId())).body()).get("id").asLong();

        // Driver1 sees only own assignment
        BrowserSessionClient d1Client = login("drv1-asgn@fleetapp.local", TEST_PASSWORD);
        HttpResponse<String> d1Current = d1Client.get("/api/drivers/me/assignment");
        assertThat(d1Current.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(d1Current.body()).get("id").asLong()).isEqualTo(a1Id);

        JsonNode d1List = OBJECT_MAPPER.readTree(d1Client.get("/api/assignments").body());
        assertThat(d1List).hasSize(1);
        assertThat(d1List.get(0).get("id").asLong()).isEqualTo(a1Id);

        assertThat(d1Client.get("/api/assignments/" + a1Id).statusCode()).isEqualTo(200);
        assertThat(d1Client.get("/api/assignments/" + a2Id).statusCode()).isEqualTo(403);
        assertThat(d1Client.get("/api/vehicles/" + vehicle2.getId() + "/assignment-history").statusCode())
                .isEqualTo(403);
        assertThat(d1Client.postJson("/api/assignments",
                Map.of("driverId", driver1.getId(), "vehicleId", vehicle2.getId())).statusCode()).isEqualTo(403);
        assertThat(d1Client.patchEmpty("/api/assignments/" + a1Id + "/end").statusCode()).isEqualTo(403);

        // Viewer has read-only access
        BrowserSessionClient viewer = login(VIEWER_EMAIL, TEST_PASSWORD);
        assertThat(OBJECT_MAPPER.readTree(viewer.get("/api/assignments").body())).hasSize(2);
        assertThat(viewer.get("/api/assignments/" + a1Id).statusCode()).isEqualTo(200);
        assertThat(viewer.get("/api/vehicles/" + vehicle1.getId() + "/assignment-history").statusCode())
                .isEqualTo(200);
        assertThat(viewer.postJson("/api/assignments",
                Map.of("driverId", driver1.getId(), "vehicleId", vehicle2.getId())).statusCode()).isEqualTo(403);
        assertThat(viewer.patchEmpty("/api/assignments/" + a1Id + "/end").statusCode()).isEqualTo(403);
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

        private HttpResponse<String> patchEmpty(String path) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .method("PATCH", HttpRequest.BodyPublishers.noBody());
            addCsrf(builder);
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> delete(String path) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .DELETE();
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
