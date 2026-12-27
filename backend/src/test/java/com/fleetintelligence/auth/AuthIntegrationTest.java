package com.fleetintelligence.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRepository;
import com.fleetintelligence.user.UserRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayInputStream;
import java.io.ObjectInputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(AuthIntegrationTest.TestRoleProbeConfig.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerTestPass123!"
})
class AuthIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerTestPass123!";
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

    @AfterEach
    void cleanupTestData() {
        jdbcTemplate.update("DELETE FROM SPRING_SESSION");
        userRepository.findAll().stream()
                .filter(user -> !MANAGER_EMAIL.equals(user.getEmail()))
                .forEach(userRepository::delete);
    }

    @Test
    void completeAuthenticationLifecyclePersistsAndDeletesPostgresSession() throws Exception {
        BrowserSessionClient client = newClient();

        // 1. Fetch initial CSRF token
        HttpResponse<String> csrfResponse = client.get("/api/auth/csrf");
        assertThat(csrfResponse.statusCode()).isEqualTo(204);

        List<String> csrfSetCookies = csrfResponse.headers().allValues("Set-Cookie");
        assertThat(csrfSetCookies).anyMatch(header ->
                header.startsWith("XSRF-TOKEN=")
                        && !header.toLowerCase().contains("httponly")
                        && header.toLowerCase().contains("samesite=lax")
                        && header.toLowerCase().contains("path=/"));

        String initialCsrfToken = client.cookieValue("XSRF-TOKEN");
        assertThat(initialCsrfToken).isNotBlank();

        // 2. Authenticate with valid credentials and CSRF token
        HttpResponse<String> loginResponse = client.postJson(
                "/api/auth/login",
                Map.of("email", MANAGER_EMAIL, "password", MANAGER_PASSWORD),
                initialCsrfToken
        );
        assertThat(loginResponse.statusCode()).isEqualTo(200);

        JsonNode loginJson = OBJECT_MAPPER.readTree(loginResponse.body());
        long userId = loginJson.get("id").asLong();
        assertThat(userId).isPositive();
        assertThat(loginJson.get("email").asText()).isEqualTo(MANAGER_EMAIL);
        assertThat(loginJson.get("role").asText()).isEqualTo("MANAGER");
        assertThat(loginJson.has("password")).isFalse();
        assertThat(loginJson.has("passwordHash")).isFalse();

        // 3. Verify real Tomcat Set-Cookie attributes for FLEET_SESSION
        List<String> loginSetCookies = loginResponse.headers().allValues("Set-Cookie");
        assertThat(loginSetCookies).anyMatch(header ->
                header.startsWith("FLEET_SESSION=")
                        && header.toLowerCase().contains("httponly")
                        && header.toLowerCase().contains("samesite=lax")
                        && header.toLowerCase().contains("path=/"));

        // 4. Verify old CSRF token cookie was invalidated (Max-Age=0) and a fresh token is issued
        assertThat(loginSetCookies).anyMatch(header ->
                header.startsWith("XSRF-TOKEN=") && header.toLowerCase().contains("max-age=0"));

        HttpResponse<String> refreshedCsrfResponse = client.get("/api/auth/csrf");
        assertThat(refreshedCsrfResponse.statusCode()).isEqualTo(204);
        String refreshedCsrfToken = client.cookieValue("XSRF-TOKEN");
        assertThat(refreshedCsrfToken).isNotBlank();
        assertThat(refreshedCsrfToken).isNotEqualTo(initialCsrfToken);

        // 5. Verify actual PostgreSQL SPRING_SESSION & SPRING_SESSION_ATTRIBUTES rows
        List<Map<String, Object>> sessionRows = jdbcTemplate.queryForList(
                "SELECT PRIMARY_ID, SESSION_ID, MAX_INACTIVE_INTERVAL, PRINCIPAL_NAME FROM SPRING_SESSION"
        );
        assertThat(sessionRows).hasSize(1);
        Map<String, Object> sessionRow = sessionRows.getFirst();
        assertThat(sessionRow.get("PRINCIPAL_NAME")).isEqualTo(MANAGER_EMAIL);
        assertThat(((Number) sessionRow.get("MAX_INACTIVE_INTERVAL")).intValue()).isEqualTo(1800);

        String primaryId = (String) sessionRow.get("PRIMARY_ID");
        byte[] securityContextBytes = jdbcTemplate.queryForObject(
                "SELECT ATTRIBUTE_BYTES FROM SPRING_SESSION_ATTRIBUTES "
                        + "WHERE SESSION_PRIMARY_ID = ? AND ATTRIBUTE_NAME = 'SPRING_SECURITY_CONTEXT'",
                byte[].class,
                primaryId
        );
        assertThat(securityContextBytes).isNotNull();

        SecurityContext persistedContext;
        try (ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(securityContextBytes))) {
            persistedContext = (SecurityContext) ois.readObject();
        }
        Authentication persistedAuth = persistedContext.getAuthentication();
        assertThat(persistedAuth).isNotNull();
        assertThat(persistedAuth.getCredentials()).isNull();
        assertThat(persistedAuth.getPrincipal()).isInstanceOf(DatabaseUserDetailsService.FleetUserPrincipal.class);

        DatabaseUserDetailsService.FleetUserPrincipal persistedPrincipal =
                (DatabaseUserDetailsService.FleetUserPrincipal) persistedAuth.getPrincipal();
        assertThat(persistedPrincipal.getId()).isEqualTo(userId);
        assertThat(persistedPrincipal.getEmail()).isEqualTo(MANAGER_EMAIL);
        assertThat(persistedPrincipal.getRole()).isEqualTo(UserRole.MANAGER);
        assertThat(persistedPrincipal.getPassword()).isNull();

        // 6. GET /api/auth/me using persisted session cookie
        HttpResponse<String> meResponse = client.get("/api/auth/me");
        assertThat(meResponse.statusCode()).isEqualTo(200);
        JsonNode meJson = OBJECT_MAPPER.readTree(meResponse.body());
        assertThat(meJson.get("id").asLong()).isEqualTo(userId);
        assertThat(meJson.get("email").asText()).isEqualTo(MANAGER_EMAIL);
        assertThat(meJson.get("role").asText()).isEqualTo("MANAGER");
        assertThat(meJson.has("password")).isFalse();
        assertThat(meJson.has("passwordHash")).isFalse();

        // 7. POST /api/auth/logout with fresh CSRF token
        HttpResponse<String> logoutResponse = client.postEmpty("/api/auth/logout", refreshedCsrfToken);
        assertThat(logoutResponse.statusCode()).isEqualTo(204);

        // 8. Verify session & attributes are deleted from PostgreSQL
        Integer remainingSessions = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM SPRING_SESSION", Integer.class
        );
        Integer remainingAttributes = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM SPRING_SESSION_ATTRIBUTES", Integer.class
        );
        assertThat(remainingSessions).isZero();
        assertThat(remainingAttributes).isZero();

        // 9. Verify subsequent GET /api/auth/me returns 401 JSON
        HttpResponse<String> meAfterLogout = client.get("/api/auth/me");
        assertThat(meAfterLogout.statusCode()).isEqualTo(401);
        assertThat(OBJECT_MAPPER.readTree(meAfterLogout.body()).get("error").asText())
                .isEqualTo("Authentication required");
    }

    @Test
    void invalidCredentialsDisabledAccountAndOverlongPasswordReturnIdentical401() throws Exception {
        String disabledEmail = "disabled@fleetapp.local";
        String disabledPassword = "DisabledUserPass123!";
        userRepository.saveAndFlush(new User(
                disabledEmail,
                passwordEncoder.encode(disabledPassword),
                UserRole.DRIVER,
                false
        ));

        BrowserSessionClient client = newClient();
        assertThat(client.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        String csrfToken = client.cookieValue("XSRF-TOKEN");

        HttpResponse<String> unknownUser = client.postJson(
                "/api/auth/login",
                Map.of("email", "unknown@fleetapp.local", "password", "AnyPassword123!"),
                csrfToken
        );
        HttpResponse<String> wrongPassword = client.postJson(
                "/api/auth/login",
                Map.of("email", MANAGER_EMAIL, "password", "WrongPassword123!"),
                csrfToken
        );
        HttpResponse<String> disabledUser = client.postJson(
                "/api/auth/login",
                Map.of("email", disabledEmail, "password", disabledPassword),
                csrfToken
        );
        HttpResponse<String> overlongPassword = client.postJson(
                "/api/auth/login",
                Map.of("email", MANAGER_EMAIL, "password", "a".repeat(73)),
                csrfToken
        );

        for (HttpResponse<String> response : List.of(unknownUser, wrongPassword, disabledUser, overlongPassword)) {
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(OBJECT_MAPPER.readTree(response.body()).get("error").asText())
                    .isEqualTo("Invalid email or password");
        }

        Integer sessionCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION", Integer.class);
        assertThat(sessionCount).isZero();
    }

    @Test
    void logoutWithoutValidCsrfTokenIsRejectedWith403AndKeepsSessionActive() throws Exception {
        BrowserSessionClient client = newClient();
        assertThat(client.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        String initialCsrf = client.cookieValue("XSRF-TOKEN");

        assertThat(client.postJson(
                "/api/auth/login",
                Map.of("email", MANAGER_EMAIL, "password", MANAGER_PASSWORD),
                initialCsrf
        ).statusCode()).isEqualTo(200);

        HttpResponse<String> forbiddenLogout = client.postEmpty("/api/auth/logout", null);
        assertThat(forbiddenLogout.statusCode()).isEqualTo(403);
        assertThat(OBJECT_MAPPER.readTree(forbiddenLogout.body()).get("error").asText())
                .isEqualTo("Access denied");

        Integer sessionCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION", Integer.class);
        assertThat(sessionCount).isEqualTo(1);
        assertThat(client.get("/api/auth/me").statusCode()).isEqualTo(200);
    }

    @Test
    void methodSecurityEnforcesManagerDriverAndViewerRoles() throws Exception {
        String driverEmail = "driver@fleetapp.local";
        String viewerEmail = "viewer@fleetapp.local";
        String testPass = "RoleTestPass123!";

        userRepository.saveAndFlush(new User(driverEmail, passwordEncoder.encode(testPass), UserRole.DRIVER, true));
        userRepository.saveAndFlush(new User(viewerEmail, passwordEncoder.encode(testPass), UserRole.VIEWER, true));

        assertRoleAccess(MANAGER_EMAIL, MANAGER_PASSWORD, "/api/test-auth/manager",
                "/api/test-auth/driver", "/api/test-auth/viewer");
        assertRoleAccess(driverEmail, testPass, "/api/test-auth/driver",
                "/api/test-auth/manager", "/api/test-auth/viewer");
        assertRoleAccess(viewerEmail, testPass, "/api/test-auth/viewer",
                "/api/test-auth/manager", "/api/test-auth/driver");
    }

    @Test
    void browserStartupAndReLoginMaintainSingleAuthenticatedSession() throws Exception {
        BrowserSessionClient client = newClient();

        // 1. Browser startup: fetch CSRF token, then check /api/auth/me unauthenticated
        assertThat(client.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        String initialCsrf = client.cookieValue("XSRF-TOKEN");
        assertThat(initialCsrf).isNotBlank();

        HttpResponse<String> unauthMe = client.get("/api/auth/me");
        assertThat(unauthMe.statusCode()).isEqualTo(401);
        assertThat(client.cookieValue("FLEET_SESSION")).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION", Integer.class))
                .isZero();

        // 2. Login with valid credentials + CSRF token
        HttpResponse<String> loginRes = client.postJson(
                "/api/auth/login",
                Map.of("email", MANAGER_EMAIL, "password", MANAGER_PASSWORD),
                initialCsrf
        );
        assertThat(loginRes.statusCode()).isEqualTo(200);
        String firstSessionCookie = client.cookieValue("FLEET_SESSION");
        assertThat(firstSessionCookie).isNotBlank();

        // 3. Refresh CSRF token and verify /api/auth/me returns 200 with persisted session
        assertThat(client.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        String refreshedCsrf = client.cookieValue("XSRF-TOKEN");
        assertThat(refreshedCsrf).isNotBlank().isNotEqualTo(initialCsrf);

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION", Integer.class))
                .isEqualTo(1);
        HttpResponse<String> meRes = client.get("/api/auth/me");
        assertThat(meRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(meRes.body()).get("email").asText()).isEqualTo(MANAGER_EMAIL);

        // 4. Re-login while carrying an existing session cookie replaces it with a fresh single session
        HttpResponse<String> reLoginRes = client.postJson(
                "/api/auth/login",
                Map.of("email", MANAGER_EMAIL, "password", MANAGER_PASSWORD),
                refreshedCsrf
        );
        assertThat(reLoginRes.statusCode()).isEqualTo(200);
        String secondSessionCookie = client.cookieValue("FLEET_SESSION");
        assertThat(secondSessionCookie).isNotBlank().isNotEqualTo(firstSessionCookie);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION", Integer.class))
                .isEqualTo(1);
        assertThat(client.get("/api/auth/me").statusCode()).isEqualTo(200);
    }

    private void assertRoleAccess(
            String email,
            String password,
            String allowedPath,
            String deniedPath1,
            String deniedPath2
    ) throws Exception {
        BrowserSessionClient client = newClient();
        assertThat(client.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        String csrf = client.cookieValue("XSRF-TOKEN");

        assertThat(client.postJson("/api/auth/login", Map.of("email", email, "password", password), csrf).statusCode())
                .isEqualTo(200);

        assertThat(client.get(allowedPath).statusCode()).isEqualTo(200);

        HttpResponse<String> denied1 = client.get(deniedPath1);
        assertThat(denied1.statusCode()).isEqualTo(403);
        assertThat(OBJECT_MAPPER.readTree(denied1.body()).get("error").asText()).isEqualTo("Access denied");

        HttpResponse<String> denied2 = client.get(deniedPath2);
        assertThat(denied2.statusCode()).isEqualTo(403);
        assertThat(OBJECT_MAPPER.readTree(denied2.body()).get("error").asText()).isEqualTo("Access denied");

        assertThat(client.get("/api/auth/csrf").statusCode()).isEqualTo(204);
        assertThat(client.postEmpty("/api/auth/logout", client.cookieValue("XSRF-TOKEN")).statusCode())
                .isEqualTo(204);
    }

    private BrowserSessionClient newClient() {
        return new BrowserSessionClient("http://localhost:" + port);
    }

    @TestConfiguration
    static class TestRoleProbeConfig {

        @RestController
        @RequestMapping("/api/test-auth")
        static class TestRoleProbeController {

            @GetMapping("/manager")
            @PreAuthorize("hasRole('MANAGER')")
            Map<String, String> managerOnly() {
                return Map.of("role", "MANAGER");
            }

            @GetMapping("/driver")
            @PreAuthorize("hasRole('DRIVER')")
            Map<String, String> driverOnly() {
                return Map.of("role", "DRIVER");
            }

            @GetMapping("/viewer")
            @PreAuthorize("hasRole('VIEWER')")
            Map<String, String> viewerOnly() {
                return Map.of("role", "VIEWER");
            }
        }
    }

    /**
     * Minimal cookie-aware HTTP client mirroring browser cookie storage across requests.
     */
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
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .GET()
                    .build();
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> postJson(String path, Object body, String csrfToken) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(OBJECT_MAPPER.writeValueAsString(body)));
            if (csrfToken != null) {
                builder.header("X-XSRF-TOKEN", csrfToken);
            }
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> postEmpty(String path, String csrfToken) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .POST(HttpRequest.BodyPublishers.noBody());
            if (csrfToken != null) {
                builder.header("X-XSRF-TOKEN", csrfToken);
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
