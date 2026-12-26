package com.fleetintelligence.vehicle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.driver.Driver;
import com.fleetintelligence.driver.DriverRepository;
import com.fleetintelligence.driver.DriverStatus;
import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRepository;
import com.fleetintelligence.user.UserRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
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
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(VehicleIntegrationTest.TestReferenceCheckConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerVehiclePass123!"
})
class VehicleIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerVehiclePass123!";
    private static final String VIEWER_EMAIL = "viewer-veh@fleetapp.local";
    private static final String DRIVER_EMAIL = "driver-veh@fleetapp.local";
    private static final String TEST_PASSWORD = "RoleVehiclePass123!";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @LocalServerPort
    private int port;

    @Autowired
    private VehicleRepository vehicleRepository;

    @Autowired
    private DriverRepository driverRepository;

    @Autowired
    private AssignmentRepository assignmentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TestReferenceCheck testReferenceCheck;

    @BeforeEach
    void setUpUsers() {
        ensureUser(VIEWER_EMAIL, UserRole.VIEWER);
        ensureUser(DRIVER_EMAIL, UserRole.DRIVER);
    }

    @AfterEach
    void cleanUp() {
        testReferenceCheck.clear();
        assignmentRepository.deleteAll();
        driverRepository.deleteAll();
        vehicleRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM SPRING_SESSION");
    }

    private void ensureUser(String email, UserRole role) {
        if (!userRepository.existsByEmailIgnoreCase(email)) {
            userRepository.saveAndFlush(new User(email, passwordEncoder.encode(TEST_PASSWORD), role, true));
        }
    }

    @Test
    void managerCanPerformFullVehicleCrudAndNormalizeRegistration() throws Exception {
        BrowserSessionClient client = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        Map<String, Object> createPayload = vehiclePayload(
                "  ka-01  ab 1234 ",
                "Tata",
                "Prima",
                2024,
                "Heavy Truck",
                "16 tons",
                "ACTIVE"
        );
        HttpResponse<String> createRes = client.postJson("/api/vehicles", createPayload);
        assertThat(createRes.statusCode()).isEqualTo(201);
        assertThat(createRes.headers().firstValue("Location")).isPresent();

        JsonNode created = OBJECT_MAPPER.readTree(createRes.body());
        long id = created.get("id").asLong();
        assertThat(created.get("registrationNumber").asText()).isEqualTo("KA-01 AB 1234");
        assertThat(created.get("make").asText()).isEqualTo("Tata");
        assertThat(created.get("model").asText()).isEqualTo("Prima");
        assertThat(created.get("manufacturingYear").asInt()).isEqualTo(2024);
        assertThat(created.get("vehicleType").asText()).isEqualTo("Heavy Truck");
        assertThat(created.get("capacity").asText()).isEqualTo("16 tons");
        assertThat(created.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(created.get("createdAt").asText()).isNotBlank();
        assertThat(created.get("updatedAt").asText()).isNotBlank();

        // List
        HttpResponse<String> listRes = client.get("/api/vehicles");
        assertThat(listRes.statusCode()).isEqualTo(200);
        JsonNode listJson = OBJECT_MAPPER.readTree(listRes.body());
        assertThat(listJson).hasSize(1);
        assertThat(listJson.get(0).get("id").asLong()).isEqualTo(id);

        // Get by ID
        HttpResponse<String> getRes = client.get("/api/vehicles/" + id);
        assertThat(getRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(getRes.body()).get("registrationNumber").asText())
                .isEqualTo("KA-01 AB 1234");

        // Update
        Map<String, Object> updatePayload = vehiclePayload(
                "ka-01 ab 1234",
                "Tata",
                "Prima FL",
                2025,
                "Heavy Truck",
                "   ",
                "MAINTENANCE"
        );
        HttpResponse<String> updateRes = client.putJson("/api/vehicles/" + id, updatePayload);
        assertThat(updateRes.statusCode()).isEqualTo(200);
        JsonNode updated = OBJECT_MAPPER.readTree(updateRes.body());
        assertThat(updated.get("model").asText()).isEqualTo("Prima FL");
        assertThat(updated.get("manufacturingYear").asInt()).isEqualTo(2025);
        assertThat(updated.get("capacity").isNull()).isTrue();
        assertThat(updated.get("status").asText()).isEqualTo("MAINTENANCE");

        // Delete
        HttpResponse<String> deleteRes = client.delete("/api/vehicles/" + id);
        assertThat(deleteRes.statusCode()).isEqualTo(204);
        assertThat(vehicleRepository.count()).isZero();

        // Subsequent GET returns 404
        HttpResponse<String> missingRes = client.get("/api/vehicles/" + id);
        assertThat(missingRes.statusCode()).isEqualTo(404);
    }

    @Test
    void validationRejectsMissingRequiredFieldsAndInvalidValues() throws Exception {
        BrowserSessionClient client = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        Map<String, Object> invalidPayload = new HashMap<>();
        invalidPayload.put("registrationNumber", "   ");
        invalidPayload.put("make", "");
        invalidPayload.put("model", "");
        invalidPayload.put("manufacturingYear", 1800);
        invalidPayload.put("vehicleType", "");
        invalidPayload.put("status", "ACTIVE");

        HttpResponse<String> response = client.postJson("/api/vehicles", invalidPayload);
        assertThat(response.statusCode()).isEqualTo(400);

        JsonNode json = OBJECT_MAPPER.readTree(response.body());
        assertThat(json.get("error").asText()).isEqualTo("Validation failed");
        JsonNode fieldErrors = json.get("fieldErrors");
        assertThat(fieldErrors.has("registrationNumber")).isTrue();
        assertThat(fieldErrors.has("make")).isTrue();
        assertThat(fieldErrors.has("model")).isTrue();
        assertThat(fieldErrors.has("manufacturingYear")).isTrue();
        assertThat(fieldErrors.has("vehicleType")).isTrue();

        // Invalid enum value
        Map<String, Object> badEnum = vehiclePayload("MH-12 CD 5678", "Ashok", "Dost", 2023, "Van", "1 ton", "UNKNOWN");
        HttpResponse<String> badEnumRes = client.postJson("/api/vehicles", badEnum);
        assertThat(badEnumRes.statusCode()).isEqualTo(400);
    }

    @Test
    void duplicateRegistrationNumberReturns409OnCreateAndUpdate() throws Exception {
        BrowserSessionClient client = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        HttpResponse<String> first = client.postJson("/api/vehicles",
                vehiclePayload("KA-01 AA 1111", "Mahindra", "Bolero", 2022, "Pickup", "1.5 tons", "ACTIVE"));
        assertThat(first.statusCode()).isEqualTo(201);

        // Case-insensitive and whitespace-normalized duplicate
        HttpResponse<String> duplicateCreate = client.postJson("/api/vehicles",
                vehiclePayload("  ka-01  aa  1111 ", "Isuzu", "D-Max", 2023, "Pickup", "1.7 tons", "ACTIVE"));
        assertThat(duplicateCreate.statusCode()).isEqualTo(409);

        HttpResponse<String> second = client.postJson("/api/vehicles",
                vehiclePayload("KA-02 BB 2222", "Isuzu", "D-Max", 2023, "Pickup", "1.7 tons", "ACTIVE"));
        assertThat(second.statusCode()).isEqualTo(201);
        long secondId = OBJECT_MAPPER.readTree(second.body()).get("id").asLong();

        HttpResponse<String> duplicateUpdate = client.putJson("/api/vehicles/" + secondId,
                vehiclePayload("ka-01 aa 1111", "Isuzu", "D-Max", 2023, "Pickup", "1.7 tons", "ACTIVE"));
        assertThat(duplicateUpdate.statusCode()).isEqualTo(409);
    }

    @Test
    void viewerCanListAndViewButCannotMutateVehicles() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        HttpResponse<String> createdRes = manager.postJson("/api/vehicles",
                vehiclePayload("DL-01 EF 9090", "Volvo", "FH16", 2024, "Trailer", "25 tons", "ACTIVE"));
        long id = OBJECT_MAPPER.readTree(createdRes.body()).get("id").asLong();

        BrowserSessionClient viewer = login(VIEWER_EMAIL, TEST_PASSWORD);
        assertThat(viewer.get("/api/vehicles").statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(viewer.get("/api/vehicles").body())).hasSize(1);
        assertThat(viewer.get("/api/vehicles/" + id).statusCode()).isEqualTo(200);

        assertThat(viewer.postJson("/api/vehicles",
                vehiclePayload("DL-02 GH 1111", "Volvo", "FM", 2023, "Truck", "10 tons", "ACTIVE")).statusCode())
                .isEqualTo(403);
        assertThat(viewer.putJson("/api/vehicles/" + id,
                vehiclePayload("DL-01 EF 9090", "Volvo", "FH16", 2024, "Trailer", "25 tons", "INACTIVE")).statusCode())
                .isEqualTo(403);
        assertThat(viewer.delete("/api/vehicles/" + id).statusCode()).isEqualTo(403);
    }

    @Test
    void driverCannotListFleetOrAccessArbitraryVehicle() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        HttpResponse<String> createdRes = manager.postJson("/api/vehicles",
                vehiclePayload("TN-09 XY 4321", "Eicher", "Pro 2049", 2023, "Light Truck", "3 tons", "ACTIVE"));
        long id = OBJECT_MAPPER.readTree(createdRes.body()).get("id").asLong();

        BrowserSessionClient driver = login(DRIVER_EMAIL, TEST_PASSWORD);

        HttpResponse<String> listRes = driver.get("/api/vehicles");
        assertThat(listRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(listRes.body())).isEmpty();

        HttpResponse<String> detailRes = driver.get("/api/vehicles/" + id);
        assertThat(detailRes.statusCode()).isEqualTo(403);

        assertThat(driver.postJson("/api/vehicles",
                vehiclePayload("TN-09 ZZ 0000", "Eicher", "Pro", 2023, "Van", "1 ton", "ACTIVE")).statusCode())
                .isEqualTo(403);
        assertThat(driver.putJson("/api/vehicles/" + id,
                vehiclePayload("TN-09 XY 4321", "Eicher", "Pro", 2023, "Van", "1 ton", "INACTIVE")).statusCode())
                .isEqualTo(403);
        assertThat(driver.delete("/api/vehicles/" + id).statusCode()).isEqualTo(403);
    }

    @Test
    void driverCanViewOnlyCurrentlyAssignedVehicleAndLosesAccessWhenAssignmentEnds() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        HttpResponse<String> assignedRes = manager.postJson("/api/vehicles",
                vehiclePayload("KA-01 ASG 1001", "Tata", "Prima", 2024, "Truck", "16 tons", "ACTIVE"));
        long assignedId = OBJECT_MAPPER.readTree(assignedRes.body()).get("id").asLong();

        HttpResponse<String> otherRes = manager.postJson("/api/vehicles",
                vehiclePayload("KA-02 OTH 2002", "Volvo", "FH16", 2024, "Trailer", "25 tons", "ACTIVE"));
        long otherId = OBJECT_MAPPER.readTree(otherRes.body()).get("id").asLong();

        User driverUser = userRepository.findByEmailIgnoreCase(DRIVER_EMAIL).orElseThrow();
        Driver driverProfile = driverRepository.saveAndFlush(new Driver(
                driverUser,
                "Assigned Driver",
                "9876543210",
                "DRV-VEH-1001",
                LocalDate.now().plusYears(2),
                DriverStatus.ACTIVE
        ));
        Vehicle assignedVehicle = vehicleRepository.findById(assignedId).orElseThrow();
        Assignment assignment = assignmentRepository.saveAndFlush(
                new Assignment(driverProfile, assignedVehicle, Instant.now().minusSeconds(3600)));

        BrowserSessionClient driver = login(DRIVER_EMAIL, TEST_PASSWORD);

        // Active assignment: list returns ONLY the assigned vehicle
        HttpResponse<String> listRes = driver.get("/api/vehicles");
        assertThat(listRes.statusCode()).isEqualTo(200);
        JsonNode listJson = OBJECT_MAPPER.readTree(listRes.body());
        assertThat(listJson).hasSize(1);
        assertThat(listJson.get(0).get("id").asLong()).isEqualTo(assignedId);
        assertThat(listJson.get(0).get("registrationNumber").asText()).isEqualTo("KA-01 ASG 1001");

        // Active assignment: detail allowed for assigned vehicle, 403 for other vehicle
        HttpResponse<String> detailRes = driver.get("/api/vehicles/" + assignedId);
        assertThat(detailRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(detailRes.body()).get("id").asLong()).isEqualTo(assignedId);
        assertThat(driver.get("/api/vehicles/" + otherId).statusCode()).isEqualTo(403);

        // Mutations remain forbidden even on assigned vehicle
        assertThat(driver.putJson("/api/vehicles/" + assignedId,
                vehiclePayload("KA-01 ASG 1001", "Tata", "Prima", 2024, "Truck", "16 tons", "INACTIVE")).statusCode())
                .isEqualTo(403);
        assertThat(driver.delete("/api/vehicles/" + assignedId).statusCode()).isEqualTo(403);

        // End assignment: driver loses current vehicle access immediately
        assignment.end(Instant.now());
        assignmentRepository.saveAndFlush(assignment);

        HttpResponse<String> afterEndList = driver.get("/api/vehicles");
        assertThat(afterEndList.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(afterEndList.body())).isEmpty();
        assertThat(driver.get("/api/vehicles/" + assignedId).statusCode()).isEqualTo(403);
    }

    @Test
    void missingVehicleReturns404AndReferencedVehicleDeletionIsRejectedWith409() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        assertThat(manager.get("/api/vehicles/999999").statusCode()).isEqualTo(404);
        assertThat(manager.putJson("/api/vehicles/999999",
                vehiclePayload("KA-99 XX 9999", "Tata", "Ace", 2022, "Mini Truck", "1 ton", "ACTIVE")).statusCode())
                .isEqualTo(404);
        assertThat(manager.delete("/api/vehicles/999999").statusCode()).isEqualTo(404);

        HttpResponse<String> createdRes = manager.postJson("/api/vehicles",
                vehiclePayload("KA-05 REF 001", "BharatBenz", "1617R", 2024, "Truck", "10 tons", "ACTIVE"));
        long id = OBJECT_MAPPER.readTree(createdRes.body()).get("id").asLong();

        testReferenceCheck.markReferenced(id);
        HttpResponse<String> deleteBlocked = manager.delete("/api/vehicles/" + id);
        assertThat(deleteBlocked.statusCode()).isEqualTo(409);
        assertThat(OBJECT_MAPPER.readTree(deleteBlocked.body()).get("error").asText())
                .contains("referenced by existing operational records");
        assertThat(vehicleRepository.existsById(id)).isTrue();
    }

    private Map<String, Object> vehiclePayload(
            String registrationNumber,
            String make,
            String model,
            Integer manufacturingYear,
            String vehicleType,
            String capacity,
            String status
    ) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("registrationNumber", registrationNumber);
        payload.put("make", make);
        payload.put("model", model);
        payload.put("manufacturingYear", manufacturingYear);
        payload.put("vehicleType", vehicleType);
        payload.put("capacity", capacity);
        payload.put("status", status);
        return payload;
    }

    private BrowserSessionClient login(String email, String password) throws Exception {
        BrowserSessionClient client = new BrowserSessionClient("http://localhost:" + port);
        assertThat(client.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        HttpResponse<String> loginRes = client.postJson("/api/auth/login",
                Map.of("email", email, "password", password));
        assertThat(loginRes.statusCode()).isEqualTo(200);
        // Refresh CSRF token after login rotation
        assertThat(client.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        return client;
    }

    @TestConfiguration
    static class TestReferenceCheckConfig {
        @Bean
        TestReferenceCheck testReferenceCheck() {
            return new TestReferenceCheck();
        }
    }

    static class TestReferenceCheck implements VehicleReferenceCheck {
        private final Set<Long> referencedIds = ConcurrentHashMap.newKeySet();

        void markReferenced(Long id) {
            referencedIds.add(id);
        }

        void clear() {
            referencedIds.clear();
        }

        @Override
        public boolean isVehicleReferenced(Long vehicleId) {
            return referencedIds.contains(vehicleId);
        }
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
            return sendJson("POST", path, body);
        }

        private HttpResponse<String> putJson(String path, Object body) throws Exception {
            return sendJson("PUT", path, body);
        }

        private HttpResponse<String> delete(String path) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .DELETE();
            String csrf = cookieValue("XSRF-TOKEN");
            if (csrf != null) {
                builder.header("X-XSRF-TOKEN", csrf);
            }
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> sendJson(String method, String path, Object body) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(OBJECT_MAPPER.writeValueAsString(body)));
            String csrf = cookieValue("XSRF-TOKEN");
            if (csrf != null) {
                builder.header("X-XSRF-TOKEN", csrf);
            }
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }

        private String cookieValue(String name) {
            return cookieManager.getCookieStore().get(URI.create(baseUrl)).stream()
                    .filter(cookie -> name.equals(cookie.getName()))
                    .map(HttpCookie::getValue)
                    .findFirst()
                    .orElse(null);
        }
    }
}
