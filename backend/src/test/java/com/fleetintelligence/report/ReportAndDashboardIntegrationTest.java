package com.fleetintelligence.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetintelligence.alert.AlertReadRepository;
import com.fleetintelligence.alert.AlertRepository;
import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.driver.Driver;
import com.fleetintelligence.driver.DriverRepository;
import com.fleetintelligence.driver.DriverStatus;
import com.fleetintelligence.geofence.Geofence;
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
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerReportPass123!"
})
class ReportAndDashboardIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerReportPass123!";
    private static final String VIEWER_EMAIL = "viewer-report@fleetapp.local";
    private static final String DRIVER1_EMAIL = "driver1-report@fleetapp.local";
    private static final String DRIVER2_EMAIL = "driver2-report@fleetapp.local";
    private static final String TEST_PASSWORD = "ReportTestPass123!";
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
    private AlertReadRepository alertReadRepository;
    @Autowired
    private AlertRepository alertRepository;
    @Autowired
    private GeofenceEventRepository geofenceEventRepository;
    @Autowired
    private GeofenceVehicleStateRepository geofenceStateRepository;
    @Autowired
    private GeofenceRepository geofenceRepository;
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
    private JdbcTemplate jdbcTemplate;

    private Driver driver1;
    private Driver driver2;
    private Vehicle v1;
    private Vehicle v2;
    private Vehicle vMaint;
    private Vehicle vInactive;
    private Geofence depot;
    private Assignment a1;

    @BeforeEach
    void setUp() {
        ensureUser(VIEWER_EMAIL, UserRole.VIEWER);
        driver1 = createDriver("Report Driver 1", DRIVER1_EMAIL, "RPT-DRV-1", DriverStatus.ACTIVE);
        driver2 = createDriver("Report Driver 2", DRIVER2_EMAIL, "RPT-DRV-2", DriverStatus.INACTIVE);

        v1 = vehicleRepository.saveAndFlush(
                new Vehicle("RPT-VEH-1", "Tata", "Prima", 2024, "Truck", "16 tons", VehicleStatus.ACTIVE));
        v2 = vehicleRepository.saveAndFlush(
                new Vehicle("RPT-VEH-2", "Volvo", "FH16", 2024, "Trailer", "25 tons", VehicleStatus.ACTIVE));
        vMaint = vehicleRepository.saveAndFlush(
                new Vehicle("RPT-VEH-3", "Ashok", "Boss", 2023, "Van", "4 tons", VehicleStatus.MAINTENANCE));
        vInactive = vehicleRepository.saveAndFlush(
                new Vehicle("RPT-VEH-4", "Eicher", "Pro", 2022, "Truck", "10 tons", VehicleStatus.INACTIVE));

        depot = geofenceRepository.saveAndFlush(
                new Geofence("Report Depot", null, CENTER_LAT, CENTER_LNG, 500.0, GeofenceStatus.ACTIVE));

        a1 = assignmentRepository.saveAndFlush(
                new Assignment(driver1, v1, Instant.now().minus(4, ChronoUnit.HOURS)));
    }

    @AfterEach
    void cleanUp() {
        alertReadRepository.deleteAll();
        alertRepository.deleteAll();
        geofenceEventRepository.deleteAll();
        geofenceStateRepository.deleteAll();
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
    void dashboardSummaryReturnsExactFleetAndScopedDriverMetrics() throws Exception {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        // Recent trip (IN_PROGRESS): outside -> inside -> outside (1 ENTER + 1 EXIT = 2 events/alerts)
        ingestAt(v1, OUTSIDE_LAT, OUTSIDE_LNG, now.minus(4, ChronoUnit.MINUTES));
        ingestAt(v1, CENTER_LAT, CENTER_LNG, now.minus(3, ChronoUnit.MINUTES));
        ingestAt(v1, OUTSIDE_LAT, OUTSIDE_LNG, now.minus(2, ChronoUnit.MINUTES));

        AuthSession manager = loginAs(MANAGER_EMAIL, MANAGER_PASSWORD);
        AuthSession viewer = loginAs(VIEWER_EMAIL, TEST_PASSWORD);
        AuthSession driver = loginAs(DRIVER1_EMAIL, TEST_PASSWORD);

        JsonNode fleet = OBJECT_MAPPER.readTree(sendGet(manager, "/api/dashboard/summary").body());
        assertThat(fleet.get("totalVehicles").asLong()).isEqualTo(4L);
        assertThat(fleet.get("activeVehicles").asLong()).isEqualTo(2L);
        assertThat(fleet.get("maintenanceVehicles").asLong()).isEqualTo(1L);
        assertThat(fleet.get("inactiveVehicles").asLong()).isEqualTo(1L);
        assertThat(fleet.get("totalDrivers").asLong()).isEqualTo(2L);
        assertThat(fleet.get("activeDrivers").asLong()).isEqualTo(1L);
        assertThat(fleet.get("activeAssignments").asLong()).isEqualTo(1L);
        assertThat(fleet.get("activeTrips").asLong()).isEqualTo(1L);
        assertThat(fleet.get("recentGpsVehicles").asLong()).isEqualTo(1L);
        assertThat(fleet.get("totalLocationsLast24h").asLong()).isEqualTo(3L);
        assertThat(fleet.get("recentGeofenceEvents24h").asLong()).isEqualTo(2L);
        assertThat(fleet.get("unreadAlerts").asLong()).isEqualTo(2L);

        // Viewer gets same fleet-wide counts
        JsonNode viewerSummary = OBJECT_MAPPER.readTree(sendGet(viewer, "/api/dashboard/summary").body());
        assertThat(viewerSummary.get("totalVehicles").asLong()).isEqualTo(4L);

        // Driver gets ONLY self-scoped summary, no fleet-wide totals
        JsonNode driverSummary = OBJECT_MAPPER.readTree(sendGet(driver, "/api/dashboard/summary").body());
        assertThat(driverSummary.has("totalVehicles")).isFalse();
        assertThat(driverSummary.has("totalDrivers")).isFalse();
        assertThat(driverSummary.get("assignedVehicle").get("registrationNumber").asText()).isEqualTo("RPT-VEH-1");
        assertThat(driverSummary.get("activeAssignmentCount").asInt()).isEqualTo(1);
        assertThat(driverSummary.get("activeTrips").asLong()).isEqualTo(1L);
        assertThat(driverSummary.get("completedTrips").asLong()).isZero();
        assertThat(driverSummary.get("totalDistanceKm").asDouble()).isGreaterThan(0.0);
        assertThat(driverSummary.get("unreadAlerts").asLong()).isEqualTo(2L);
    }

    @Test
    void reportsUtilizationGeofencesAndCsvConsistencyAndDriverForbidden() throws Exception {
        Instant t0 = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MICROS);
        // Trip 1 (3 GPS points, 1 ENTER + 1 EXIT)
        ingestAt(v1, OUTSIDE_LAT, OUTSIDE_LNG, t0);
        ingestAt(v1, CENTER_LAT, CENTER_LNG, t0.plusSeconds(60));
        ingestAt(v1, OUTSIDE_LAT, OUTSIDE_LNG, t0.plusSeconds(120));

        // Trip 2 (>10m gap -> separate trip, 2 GPS points, 1 ENTER)
        ingestAt(v1, OUTSIDE_LAT, OUTSIDE_LNG, t0.plus(30, ChronoUnit.MINUTES));
        ingestAt(v1, CENTER_LAT, CENTER_LNG, t0.plus(31, ChronoUnit.MINUTES));

        // Unused geofence for zero-event verification
        Geofence emptyZone = geofenceRepository.saveAndFlush(
                new Geofence("Empty Zone", null, 13.5, 78.0, 200.0, GeofenceStatus.ACTIVE));

        AuthSession manager = loginAs(MANAGER_EMAIL, MANAGER_PASSWORD);
        AuthSession viewer = loginAs(VIEWER_EMAIL, TEST_PASSWORD);
        AuthSession driver = loginAs(DRIVER1_EMAIL, TEST_PASSWORD);

        // Trip report
        JsonNode tripReport = OBJECT_MAPPER.readTree(
                sendGet(manager, "/api/reports/trips?vehicleId=" + v1.getId() + "&driverId=" + driver1.getId()).body());
        assertThat(tripReport.get("summary").get("tripCount").asLong()).isEqualTo(2L);
        assertThat(tripReport.get("summary").get("completedCount").asLong()).isEqualTo(2L);
        assertThat(tripReport.get("rows")).hasSize(2);

        // Filter by non-matching driver returns 0
        JsonNode emptyDriverTrips = OBJECT_MAPPER.readTree(
                sendGet(manager, "/api/reports/trips?driverId=" + driver2.getId()).body());
        assertThat(emptyDriverTrips.get("summary").get("tripCount").asLong()).isZero();

        // Utilization includes zero-trip vehicles and counts GPS points accurately (5, not multiplied)
        JsonNode util = OBJECT_MAPPER.readTree(sendGet(manager, "/api/reports/utilization").body());
        assertThat(util.get("rows")).hasSize(4);
        JsonNode v1Row = findByField(util.get("rows"), "vehicleId", v1.getId());
        JsonNode v2Row = findByField(util.get("rows"), "vehicleId", v2.getId());
        assertThat(v1Row.get("tripCount").asLong()).isEqualTo(2L);
        assertThat(v1Row.get("gpsPointCount").asLong()).isEqualTo(5L);
        assertThat(v1Row.get("lastRecordedAt").asText()).isNotBlank();
        assertThat(v2Row.get("tripCount").asLong()).isZero();
        assertThat(v2Row.get("gpsPointCount").asLong()).isZero();

        // Geofence report
        JsonNode geoReport = OBJECT_MAPPER.readTree(sendGet(viewer, "/api/reports/geofences").body());
        assertThat(geoReport.get("totalEnter").asLong()).isEqualTo(2L);
        assertThat(geoReport.get("totalExit").asLong()).isEqualTo(1L);
        JsonNode depotRow = findByField(geoReport.get("rows"), "geofenceId", depot.getId());
        JsonNode emptyRow = findByField(geoReport.get("rows"), "geofenceId", emptyZone.getId());
        assertThat(depotRow.get("enterCount").asLong()).isEqualTo(2L);
        assertThat(depotRow.get("exitCount").asLong()).isEqualTo(1L);
        assertThat(emptyRow.get("totalEvents").asLong()).isZero();

        // Invalid date range & malformed dates -> 400
        assertThat(sendGet(manager, "/api/reports/trips?from=2026-12-30&to=2026-12-01").statusCode()).isEqualTo(400);
        assertThat(sendGet(manager, "/api/reports/utilization?from=not-a-date").statusCode()).isEqualTo(400);
        assertThat(sendGet(manager, "/api/reports/geofences?to=2026-99-99").statusCode()).isEqualTo(400);

        // CSV exports match JSON filters and set headers
        HttpResponse<String> tripCsv = sendGet(manager, "/api/reports/trips/export?vehicleId=" + v1.getId());
        assertThat(tripCsv.statusCode()).isEqualTo(200);
        assertThat(tripCsv.headers().firstValue("Content-Type").orElse("")).contains("text/csv");
        assertThat(tripCsv.headers().firstValue("Content-Disposition").orElse("")).contains("trip-report.csv");
        assertThat(tripCsv.body().trim().split("\\R")).hasSize(3); // header + 2 rows

        HttpResponse<String> utilCsv = sendGet(viewer, "/api/reports/utilization/export?vehicleId=" + v1.getId());
        assertThat(utilCsv.statusCode()).isEqualTo(200);
        assertThat(utilCsv.body().trim().split("\\R")).hasSize(2); // header + 1 row

        HttpResponse<String> geoCsv = sendGet(viewer, "/api/reports/geofences/export?geofenceId=" + depot.getId());
        assertThat(geoCsv.statusCode()).isEqualTo(200);
        assertThat(geoCsv.body().trim().split("\\R")).hasSize(2); // header + 1 row

        // DRIVER forbidden (403) on all report and export endpoints
        for (String path : List.of(
                "/api/reports/trips",
                "/api/reports/trips/export",
                "/api/reports/utilization",
                "/api/reports/utilization/export",
                "/api/reports/geofences",
                "/api/reports/geofences/export"
        )) {
            assertThat(sendGet(driver, path).statusCode()).isEqualTo(403);
        }
    }

    @Test
    void csvExportHelperEscapesAndNeutralizesFormulaInjection() {
        assertThat(CsvExportHelper.escapeCell("plain")).isEqualTo("plain");
        assertThat(CsvExportHelper.escapeCell("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvExportHelper.escapeCell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(CsvExportHelper.escapeCell("line1\nline2")).isEqualTo("\"line1\nline2\"");
        assertThat(CsvExportHelper.escapeCell("=SUM(A1:A2)")).isEqualTo("'=SUM(A1:A2)");
        assertThat(CsvExportHelper.escapeCell("+123")).isEqualTo("'+123");
        assertThat(CsvExportHelper.escapeCell("-123")).isEqualTo("'-123");
        assertThat(CsvExportHelper.escapeCell("@cmd")).isEqualTo("'@cmd");
        assertThat(CsvExportHelper.escapeCell("\tval")).isEqualTo("'\tval");
        assertThat(CsvExportHelper.escapeCell("\rval")).isEqualTo("\"'\rval\"");
    }

    private JsonNode findByField(JsonNode array, String field, long id) {
        for (JsonNode node : array) {
            if (node.get(field).asLong() == id) {
                return node;
            }
        }
        throw new AssertionError("Node not found with " + field + "=" + id);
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

    private Driver createDriver(String fullName, String email, String licenseNumber, DriverStatus status) {
        User user = ensureUser(email, UserRole.DRIVER);
        return driverRepository.saveAndFlush(new Driver(
                user,
                fullName,
                "9876543210",
                licenseNumber,
                LocalDate.now().plusYears(2),
                status
        ));
    }

    private User ensureUser(String email, UserRole role) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseGet(() -> userRepository.saveAndFlush(
                        new User(email, passwordEncoder.encode(TEST_PASSWORD), role, true)));
    }

    private record AuthSession(HttpClient client, String baseUrl) {
    }

    private AuthSession loginAs(String email, String password) throws Exception {
        String baseUrl = "http://localhost:" + port;
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient client = HttpClient.newBuilder().cookieHandler(cookieManager).build();

        client.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/auth/csrf")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        String csrf = cookieManager.getCookieStore().get(URI.create(baseUrl)).stream()
                .filter(c -> "XSRF-TOKEN".equals(c.getName()))
                .map(HttpCookie::getValue)
                .findFirst()
                .orElse(null);

        HttpRequest loginReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/auth/login"))
                .header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.ofString(OBJECT_MAPPER.writeValueAsString(Map.of(
                        "email", email,
                        "password", password
                ))))
                .build();
        assertThat(client.send(loginReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        return new AuthSession(client, baseUrl);
    }

    private HttpResponse<String> sendGet(AuthSession session, String path) throws Exception {
        return session.client().send(
                HttpRequest.newBuilder(URI.create(session.baseUrl() + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }
}
