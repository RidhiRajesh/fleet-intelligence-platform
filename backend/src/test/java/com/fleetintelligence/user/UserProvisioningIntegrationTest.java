package com.fleetintelligence.user;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerUserProvPass123!"
})
class UserProvisioningIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerUserProvPass123!";
    private static final String VIEWER_EMAIL = "viewer-prov@fleetapp.local";
    private static final String DRIVER_EMAIL = "driver-prov@fleetapp.local";
    private static final String TEST_PASSWORD = "UserProvTestPass123!";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        ensureUser(VIEWER_EMAIL, UserRole.VIEWER);
        ensureUser(DRIVER_EMAIL, UserRole.DRIVER);
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM SPRING_SESSION");
        userRepository.findAll().stream()
                .filter(user -> !MANAGER_EMAIL.equals(user.getEmail())
                        && !VIEWER_EMAIL.equals(user.getEmail())
                        && !DRIVER_EMAIL.equals(user.getEmail()))
                .forEach(userRepository::delete);
    }

    @Test
    void managerCanListAndProvisionManagerAndViewerAndTheyCanLogin() throws Exception {
        AuthSession manager = loginAs(MANAGER_EMAIL, MANAGER_PASSWORD);

        // Create second MANAGER with mixed-case/whitespace email
        String newManagerPass = "NewManagerPass123!";
        HttpResponse<String> createMgrRes = sendJson(manager, "POST", "/api/users", Map.of(
                "email", "  Ops.Manager@FleetApp.LOCAL  ",
                "password", newManagerPass,
                "role", "MANAGER"
        ));
        assertThat(createMgrRes.statusCode()).isEqualTo(201);
        assertThat(createMgrRes.headers().firstValue("Location")).isPresent();
        assertThat(createMgrRes.body())
                .doesNotContain("passwordHash")
                .doesNotContain(newManagerPass);

        JsonNode createdMgr = OBJECT_MAPPER.readTree(createMgrRes.body());
        assertThat(createdMgr.get("email").asText()).isEqualTo("ops.manager@fleetapp.local");
        assertThat(createdMgr.get("role").asText()).isEqualTo("MANAGER");
        assertThat(createdMgr.get("enabled").asBoolean()).isTrue();
        assertThat(createdMgr.get("createdAt").asText()).isNotBlank();

        // Create VIEWER
        String newViewerPass = "NewViewerPass123!";
        HttpResponse<String> createViewerRes = sendJson(manager, "POST", "/api/users", Map.of(
                "email", "analyst@fleetapp.local",
                "password", newViewerPass,
                "role", "VIEWER"
        ));
        assertThat(createViewerRes.statusCode()).isEqualTo(201);
        assertThat(createViewerRes.body())
                .doesNotContain("passwordHash")
                .doesNotContain(newViewerPass);

        // List ordered by createdAt DESC, id DESC; no password hashes leaked
        HttpResponse<String> listRes = sendGet(manager, "/api/users");
        assertThat(listRes.statusCode()).isEqualTo(200);
        assertThat(listRes.body()).doesNotContain("passwordHash");
        JsonNode list = OBJECT_MAPPER.readTree(listRes.body());
        assertThat(list).hasSize(5); // bootstrap manager + viewer + driver + 2 created
        assertThat(list.get(0).get("email").asText()).isEqualTo("analyst@fleetapp.local");
        assertThat(list.get(1).get("email").asText()).isEqualTo("ops.manager@fleetapp.local");

        // Newly provisioned accounts can authenticate via /api/auth/login
        AuthSession newMgrSession = loginAs("ops.manager@fleetapp.local", newManagerPass);
        assertThat(sendGet(newMgrSession, "/api/users").statusCode()).isEqualTo(200);

        AuthSession newViewerSession = loginAs("analyst@fleetapp.local", newViewerPass);
        assertThat(sendGet(newViewerSession, "/api/auth/me").statusCode()).isEqualTo(200);
    }

    @Test
    void validationRejectsDriverRoleInvalidEmailShortAndOverlongPasswordsAndDuplicates() throws Exception {
        AuthSession manager = loginAs(MANAGER_EMAIL, MANAGER_PASSWORD);

        // DRIVER role rejected with 400
        HttpResponse<String> driverRoleRes = sendJson(manager, "POST", "/api/users", Map.of(
                "email", "newdriver@fleetapp.local",
                "password", "ValidDriverPass123!",
                "role", "DRIVER"
        ));
        assertThat(driverRoleRes.statusCode()).isEqualTo(400);
        assertThat(OBJECT_MAPPER.readTree(driverRoleRes.body()).get("fieldErrors").has("role")).isTrue();

        // Duplicate email (case-variant) -> 409
        HttpResponse<String> dupRes = sendJson(manager, "POST", "/api/users", Map.of(
                "email", VIEWER_EMAIL.toUpperCase(),
                "password", "ValidViewerPass123!",
                "role", "VIEWER"
        ));
        assertThat(dupRes.statusCode()).isEqualTo(409);

        // Invalid email -> 400
        HttpResponse<String> badEmailRes = sendJson(manager, "POST", "/api/users", Map.of(
                "email", "not-an-email",
                "password", "ValidPass123!",
                "role", "VIEWER"
        ));
        assertThat(badEmailRes.statusCode()).isEqualTo(400);

        // Short password (< 8 chars) -> 400
        HttpResponse<String> shortPassRes = sendJson(manager, "POST", "/api/users", Map.of(
                "email", "shortpass@fleetapp.local",
                "password", "Short1!",
                "role", "VIEWER"
        ));
        assertThat(shortPassRes.statusCode()).isEqualTo(400);

        // Overlong password (> 72 UTF-8 bytes) -> 400
        String tooLongUtf8 = "é".repeat(37); // 74 UTF-8 bytes
        HttpResponse<String> longPassRes = sendJson(manager, "POST", "/api/users", Map.of(
                "email", "longpass@fleetapp.local",
                "password", tooLongUtf8,
                "role", "VIEWER"
        ));
        assertThat(longPassRes.statusCode()).isEqualTo(400);
    }

    @Test
    void unauthorizedAndNonManagerRequestsAreDenied() throws Exception {
        String baseUrl = "http://localhost:" + port;
        HttpClient anon = HttpClient.newHttpClient();
        assertThat(anon.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/users")).GET().build(),
                HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);

        AuthSession viewer = loginAs(VIEWER_EMAIL, TEST_PASSWORD);
        assertThat(sendGet(viewer, "/api/users").statusCode()).isEqualTo(403);
        assertThat(sendJson(viewer, "POST", "/api/users", Map.of(
                "email", "viewer-attempt@fleetapp.local",
                "password", "ValidPass123!",
                "role", "VIEWER"
        )).statusCode()).isEqualTo(403);

        AuthSession driver = loginAs(DRIVER_EMAIL, TEST_PASSWORD);
        assertThat(sendGet(driver, "/api/users").statusCode()).isEqualTo(403);
        assertThat(sendJson(driver, "POST", "/api/users", Map.of(
                "email", "driver-attempt@fleetapp.local",
                "password", "ValidPass123!",
                "role", "MANAGER"
        )).statusCode()).isEqualTo(403);
    }

    private void ensureUser(String email, UserRole role) {
        if (!userRepository.existsByEmailIgnoreCase(email)) {
            userRepository.saveAndFlush(new User(email, passwordEncoder.encode(TEST_PASSWORD), role, true));
        }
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
