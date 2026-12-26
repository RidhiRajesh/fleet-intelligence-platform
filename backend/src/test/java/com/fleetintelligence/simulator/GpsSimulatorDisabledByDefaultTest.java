package com.fleetintelligence.simulator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetintelligence.location.VehicleLocationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ContextConfiguration(initializers = GpsSimulatorDisabledByDefaultTest.ExcludeLocalPropertiesInitializer.class)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerSimOffPass123!"
})
class GpsSimulatorDisabledByDefaultTest {

    static class ExcludeLocalPropertiesInitializer
            implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override
        public void initialize(ConfigurableApplicationContext context) {
            MutablePropertySources sources = context.getEnvironment().getPropertySources();
            List<String> toRemove = new ArrayList<>();
            for (PropertySource<?> source : sources) {
                if (source.getName().contains("application-local.properties")) {
                    toRemove.add(source.getName());
                }
            }
            toRemove.forEach(sources::remove);
        }
    }

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @LocalServerPort
    private int port;

    @Autowired
    private VehicleLocationRepository locationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM SPRING_SESSION");
    }

    @Test
    void simulatorIsDisabledByDefaultAndRefusesToStart() throws Exception {
        String baseUrl = "http://localhost:" + port;
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient client = HttpClient.newBuilder().cookieHandler(cookieManager).build();

        assertThat(sendGet(client, baseUrl + "/api/auth/csrf").statusCode()).isEqualTo(204);
        String csrf = cookieValue(cookieManager, baseUrl, "XSRF-TOKEN");

        HttpRequest loginReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/auth/login"))
                .header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.ofString(OBJECT_MAPPER.writeValueAsString(Map.of(
                        "email", "manager@fleetapp.local",
                        "password", "ManagerSimOffPass123!"
                ))))
                .build();
        assertThat(client.send(loginReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        assertThat(sendGet(client, baseUrl + "/api/auth/csrf").statusCode()).isEqualTo(204);
        String refreshedCsrf = cookieValue(cookieManager, baseUrl, "XSRF-TOKEN");

        HttpResponse<String> statusRes = sendGet(client, baseUrl + "/api/simulator/status");
        assertThat(statusRes.statusCode()).isEqualTo(200);
        JsonNode status = OBJECT_MAPPER.readTree(statusRes.body());
        assertThat(status.get("enabled").asBoolean()).isFalse();
        assertThat(status.get("running").asBoolean()).isFalse();
        assertThat(status.get("intervalMs").asLong()).isEqualTo(5000L);

        HttpRequest startReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/simulator/start"))
                .header("X-XSRF-TOKEN", refreshedCsrf)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> startRes = client.send(startReq, HttpResponse.BodyHandlers.ofString());
        assertThat(startRes.statusCode()).isEqualTo(409);
        assertThat(locationRepository.count()).isZero();
    }

    private HttpResponse<String> sendGet(HttpClient client, String url) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private String cookieValue(CookieManager cookieManager, String baseUrl, String name) {
        return cookieManager.getCookieStore().get(URI.create(baseUrl)).stream()
                .filter(cookie -> name.equals(cookie.getName()))
                .map(HttpCookie::getValue)
                .findFirst()
                .orElse(null);
    }
}
