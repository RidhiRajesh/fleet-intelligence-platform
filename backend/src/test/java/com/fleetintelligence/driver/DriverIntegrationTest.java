package com.fleetintelligence.driver;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRepository;
import com.fleetintelligence.user.UserRole;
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
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerDriverPass123!"
})
class DriverIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerDriverPass123!";
    private static final String VIEWER_EMAIL = "viewer-drv@fleetapp.local";
    private static final String TEST_PASSWORD = "DriverAccountPass123!";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @LocalServerPort
    private int port;

    @Autowired
    private DriverRepository driverRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUpViewer() {
        if (!userRepository.existsByEmailIgnoreCase(VIEWER_EMAIL)) {
            userRepository.saveAndFlush(new User(VIEWER_EMAIL, passwordEncoder.encode(TEST_PASSWORD), UserRole.VIEWER, true));
        }
    }

    @AfterEach
    void cleanUp() {
        driverRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM SPRING_SESSION");
        userRepository.findAll().stream()
                .filter(user -> !MANAGER_EMAIL.equals(user.getEmail()) && !VIEWER_EMAIL.equals(user.getEmail()))
                .forEach(userRepository::delete);
    }

    @Test
    void managerCanCreateListViewUpdateAndSafelyDeactivateDriverWithLinkedUser() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        LocalDate expiry = LocalDate.now().plusYears(2);

        HttpResponse<String> createRes = manager.postJson("/api/drivers", createPayload(
                "  Asha Nair  ",
                "+91 9876543210",
                "  ka-01  2024001 ",
                expiry.toString(),
                "ACTIVE",
                "Asha.Nair@FleetApp.Local",
                TEST_PASSWORD
        ));
        assertThat(createRes.statusCode()).isEqualTo(201);
        assertThat(createRes.headers().firstValue("Location")).isPresent();

        JsonNode created = OBJECT_MAPPER.readTree(createRes.body());
        long driverId = created.get("id").asLong();
        long userId = created.get("userId").asLong();
        assertThat(created.get("email").asText()).isEqualTo("asha.nair@fleetapp.local");
        assertThat(created.get("accountEnabled").asBoolean()).isTrue();
        assertThat(created.get("fullName").asText()).isEqualTo("Asha Nair");
        assertThat(created.get("licenseNumber").asText()).isEqualTo("KA-01 2024001");
        assertThat(created.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(created.has("password")).isFalse();
        assertThat(created.has("passwordHash")).isFalse();

        // Confirm linked User account has DRIVER role and BCrypt hash
        User linkedUser = userRepository.findById(userId).orElseThrow();
        assertThat(linkedUser.getRole()).isEqualTo(UserRole.DRIVER);
        assertThat(linkedUser.isEnabled()).isTrue();
        assertThat(linkedUser.getPasswordHash()).isNotEqualTo(TEST_PASSWORD);
        assertThat(passwordEncoder.matches(TEST_PASSWORD, linkedUser.getPasswordHash())).isTrue();

        // List & Get
        HttpResponse<String> listRes = manager.get("/api/drivers");
        assertThat(listRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(listRes.body())).hasSize(1);
        assertThat(manager.get("/api/drivers/" + driverId).statusCode()).isEqualTo(200);

        // Update
        LocalDate newExpiry = LocalDate.now().plusYears(3);
        HttpResponse<String> updateRes = manager.putJson("/api/drivers/" + driverId, updatePayload(
                "Asha R Nair",
                "+91 9876543299",
                "KA-01 2024001",
                newExpiry.toString(),
                "ACTIVE"
        ));
        assertThat(updateRes.statusCode()).isEqualTo(200);
        JsonNode updated = OBJECT_MAPPER.readTree(updateRes.body());
        assertThat(updated.get("fullName").asText()).isEqualTo("Asha R Nair");
        assertThat(updated.get("licenseExpiryDate").asText()).isEqualTo(newExpiry.toString());

        // Safe deactivation disables linked user login while preserving driver & user rows
        HttpResponse<String> deactivateRes = manager.patchJson(
                "/api/drivers/" + driverId + "/status",
                Map.of("status", "INACTIVE")
        );
        assertThat(deactivateRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(deactivateRes.body()).get("status").asText()).isEqualTo("INACTIVE");
        assertThat(OBJECT_MAPPER.readTree(deactivateRes.body()).get("accountEnabled").asBoolean()).isFalse();
        assertThat(driverRepository.existsById(driverId)).isTrue();
        assertThat(userRepository.findById(userId).orElseThrow().isEnabled()).isFalse();

        // Deactivated driver cannot log in
        BrowserSessionClient driverLoginAttempt = new BrowserSessionClient("http://localhost:" + port);
        assertThat(driverLoginAttempt.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        assertThat(driverLoginAttempt.postJson("/api/auth/login",
                Map.of("email", "asha.nair@fleetapp.local", "password", TEST_PASSWORD)).statusCode())
                .isEqualTo(401);

        // Reactivation re-enables account
        HttpResponse<String> reactivateRes = manager.patchJson(
                "/api/drivers/" + driverId + "/status",
                Map.of("status", "ACTIVE")
        );
        assertThat(reactivateRes.statusCode()).isEqualTo(200);
        assertThat(userRepository.findById(userId).orElseThrow().isEnabled()).isTrue();
    }

    @Test
    void duplicateLicenseNumberAndDuplicateEmailReturn409() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        String expiry = LocalDate.now().plusYears(1).toString();

        assertThat(manager.postJson("/api/drivers", createPayload(
                "Driver One", "+91 1111111111", "MH-12 1001", expiry, "ACTIVE",
                "d1@fleetapp.local", TEST_PASSWORD
        )).statusCode()).isEqualTo(201);

        // Normalized duplicate license number
        assertThat(manager.postJson("/api/drivers", createPayload(
                "Driver Two", "+91 2222222222", "  mh-12   1001 ", expiry, "ACTIVE",
                "d2@fleetapp.local", TEST_PASSWORD
        )).statusCode()).isEqualTo(409);

        // Duplicate account email
        assertThat(manager.postJson("/api/drivers", createPayload(
                "Driver Three", "+91 3333333333", "MH-12 1003", expiry, "ACTIVE",
                "D1@FLEETAPP.LOCAL", TEST_PASSWORD
        )).statusCode()).isEqualTo(409);
    }

    @Test
    void validationRejectsPastExpiryDateAndInvalidPasswordAndMissingFields() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        HttpResponse<String> pastExpiry = manager.postJson("/api/drivers", createPayload(
                "Expired Driver", "+91 4444444444", "DL-01 9999",
                LocalDate.now().minusDays(1).toString(), "ACTIVE",
                "expired@fleetapp.local", TEST_PASSWORD
        ));
        assertThat(pastExpiry.statusCode()).isEqualTo(400);
        assertThat(OBJECT_MAPPER.readTree(pastExpiry.body()).get("fieldErrors").has("licenseExpiryDate")).isTrue();

        HttpResponse<String> overlongPassword = manager.postJson("/api/drivers", createPayload(
                "Long Pass Driver", "+91 5555555555", "DL-01 8888",
                LocalDate.now().plusYears(1).toString(), "ACTIVE",
                "longpass@fleetapp.local", "a".repeat(73)
        ));
        assertThat(overlongPassword.statusCode()).isEqualTo(400);
        assertThat(OBJECT_MAPPER.readTree(overlongPassword.body()).get("fieldErrors").has("password")).isTrue();

        HttpResponse<String> shortPassword = manager.postJson("/api/drivers", createPayload(
                "Short Pass Driver", "+91 5555555556", "DL-01 8887",
                LocalDate.now().plusYears(1).toString(), "ACTIVE",
                "shortpass@fleetapp.local", "short"
        ));
        assertThat(shortPassword.statusCode()).isEqualTo(400);
        assertThat(OBJECT_MAPPER.readTree(shortPassword.body()).get("fieldErrors").has("password")).isTrue();
    }

    @Test
    void driverCanAccessOnlyOwnProfileAndCannotManageDrivers() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        String expiry = LocalDate.now().plusYears(1).toString();

        JsonNode d1 = OBJECT_MAPPER.readTree(manager.postJson("/api/drivers", createPayload(
                "Driver Alpha", "+91 6666666661", "KA-10 A1", expiry, "ACTIVE",
                "alpha@fleetapp.local", TEST_PASSWORD
        )).body());
        JsonNode d2 = OBJECT_MAPPER.readTree(manager.postJson("/api/drivers", createPayload(
                "Driver Beta", "+91 6666666662", "KA-10 B2", expiry, "ACTIVE",
                "beta@fleetapp.local", TEST_PASSWORD
        )).body());

        long d1Id = d1.get("id").asLong();
        long d2Id = d2.get("id").asLong();

        BrowserSessionClient driverAlpha = login("alpha@fleetapp.local", TEST_PASSWORD);

        // Own profile via /me and /{id}
        HttpResponse<String> meRes = driverAlpha.get("/api/drivers/me");
        assertThat(meRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(meRes.body()).get("id").asLong()).isEqualTo(d1Id);
        assertThat(driverAlpha.get("/api/drivers/" + d1Id).statusCode()).isEqualTo(200);

        // Forbidden: another driver's profile, list all, create, update, status
        assertThat(driverAlpha.get("/api/drivers/" + d2Id).statusCode()).isEqualTo(403);
        assertThat(driverAlpha.get("/api/drivers").statusCode()).isEqualTo(403);
        assertThat(driverAlpha.postJson("/api/drivers", createPayload(
                "Unauthorized", "+91 0000000000", "XX-00 0000", expiry, "ACTIVE",
                "unauth@fleetapp.local", TEST_PASSWORD
        )).statusCode()).isEqualTo(403);
        assertThat(driverAlpha.putJson("/api/drivers/" + d1Id, updatePayload(
                "Driver Alpha Edited", "+91 6666666661", "KA-10 A1", expiry, "ACTIVE"
        )).statusCode()).isEqualTo(403);
        assertThat(driverAlpha.patchJson("/api/drivers/" + d1Id + "/status",
                Map.of("status", "INACTIVE")).statusCode()).isEqualTo(403);
    }

    @Test
    void viewerCannotAccessOrManageDriversAndLinkedUserCannotBeDeleted() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        String expiry = LocalDate.now().plusYears(1).toString();

        JsonNode created = OBJECT_MAPPER.readTree(manager.postJson("/api/drivers", createPayload(
                "Integrity Driver", "+91 7777777777", "TN-01 INT1", expiry, "ACTIVE",
                "integrity@fleetapp.local", TEST_PASSWORD
        )).body());
        long driverId = created.get("id").asLong();
        long userId = created.get("userId").asLong();

        // Viewer denied on driver endpoints
        BrowserSessionClient viewer = login(VIEWER_EMAIL, TEST_PASSWORD);
        assertThat(viewer.get("/api/drivers").statusCode()).isEqualTo(403);
        assertThat(viewer.get("/api/drivers/" + driverId).statusCode()).isEqualTo(403);
        assertThat(viewer.postJson("/api/drivers", createPayload(
                "Viewer Attempt", "+91 8888888888", "TN-01 V1", expiry, "ACTIVE",
                "viewerattempt@fleetapp.local", TEST_PASSWORD
        )).statusCode()).isEqualTo(403);
        assertThat(viewer.putJson("/api/drivers/" + driverId, updatePayload(
                "Edited", "+91 7777777777", "TN-01 INT1", expiry, "INACTIVE"
        )).statusCode()).isEqualTo(403);
        assertThat(viewer.patchJson("/api/drivers/" + driverId + "/status",
                Map.of("status", "INACTIVE")).statusCode()).isEqualTo(403);

        // Database FK ON DELETE RESTRICT prevents deleting linked User while driver profile exists
        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Map<String, Object> createPayload(
            String fullName,
            String phoneNumber,
            String licenseNumber,
            String licenseExpiryDate,
            String status,
            String email,
            String password
    ) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("fullName", fullName);
        payload.put("phoneNumber", phoneNumber);
        payload.put("licenseNumber", licenseNumber);
        payload.put("licenseExpiryDate", licenseExpiryDate);
        payload.put("status", status);
        payload.put("email", email);
        payload.put("password", password);
        return payload;
    }

    private Map<String, Object> updatePayload(
            String fullName,
            String phoneNumber,
            String licenseNumber,
            String licenseExpiryDate,
            String status
    ) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("fullName", fullName);
        payload.put("phoneNumber", phoneNumber);
        payload.put("licenseNumber", licenseNumber);
        payload.put("licenseExpiryDate", licenseExpiryDate);
        payload.put("status", status);
        return payload;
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
            return sendJson("POST", path, body);
        }

        private HttpResponse<String> putJson(String path, Object body) throws Exception {
            return sendJson("PUT", path, body);
        }

        private HttpResponse<String> patchJson(String path, Object body) throws Exception {
            return sendJson("PATCH", path, body);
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
