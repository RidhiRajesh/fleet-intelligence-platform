package com.fleetintelligence.location;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.driver.Driver;
import com.fleetintelligence.driver.DriverRepository;
import com.fleetintelligence.driver.DriverStatus;
import com.fleetintelligence.tracking.TrackingDeviceRepository;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=ManagerLocPass123!"
})
class LocationIngestionIntegrationTest {

    private static final String MANAGER_EMAIL = "manager@fleetapp.local";
    private static final String MANAGER_PASSWORD = "ManagerLocPass123!";
    private static final String VIEWER_EMAIL = "viewer-loc@fleetapp.local";
    private static final String DRIVER1_EMAIL = "driver1-loc@fleetapp.local";
    private static final String DRIVER2_EMAIL = "driver2-loc@fleetapp.local";
    private static final String TEST_PASSWORD = "LocTestPass123!";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @LocalServerPort
    private int port;

    @Autowired
    private VehicleLocationRepository locationRepository;

    @Autowired
    private LocationIngestionService locationIngestionService;

    @Autowired
    private TrackingDeviceRepository trackingDeviceRepository;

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
    private Vehicle unassignedVehicle;
    private Vehicle maintenanceVehicle;
    private Assignment assignment1;
    private Assignment assignment2;

    @BeforeEach
    void setUp() {
        ensureUser(VIEWER_EMAIL, UserRole.VIEWER);
        driver1 = createDriver("Driver One", DRIVER1_EMAIL, "LOC-DRV-1");
        driver2 = createDriver("Driver Two", DRIVER2_EMAIL, "LOC-DRV-2");

        vehicle1 = vehicleRepository.saveAndFlush(
                new Vehicle("KA-01 LOC 1", "Tata", "Prima", 2024, "Truck", "16 tons", VehicleStatus.ACTIVE));
        vehicle2 = vehicleRepository.saveAndFlush(
                new Vehicle("KA-01 LOC 2", "Volvo", "FH16", 2024, "Trailer", "25 tons", VehicleStatus.ACTIVE));
        unassignedVehicle = vehicleRepository.saveAndFlush(
                new Vehicle("KA-01 LOC 3", "Isuzu", "D-Max", 2023, "Pickup", "1.5 tons", VehicleStatus.ACTIVE));
        maintenanceVehicle = vehicleRepository.saveAndFlush(
                new Vehicle("KA-01 LOC 4", "Eicher", "Pro", 2023, "Van", "2 tons", VehicleStatus.MAINTENANCE));

        assignment1 = assignmentRepository.saveAndFlush(new Assignment(driver1, vehicle1, Instant.now().minus(1, ChronoUnit.HOURS)));
        assignment2 = assignmentRepository.saveAndFlush(new Assignment(driver2, vehicle2, Instant.now().minus(1, ChronoUnit.HOURS)));
    }

    @AfterEach
    void cleanUp() {
        locationRepository.deleteAll();
        trackingDeviceRepository.deleteAll();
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
                new Driver(user, name, "+91 9000000001", license, LocalDate.now().plusYears(2), DriverStatus.ACTIVE));
    }

    @Test
    void trackingDeviceLifecycleAndVehicleDeletionProtection() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        // Create device attached to vehicle1
        HttpResponse<String> createRes = manager.postJson("/api/tracking-devices", Map.of(
                "deviceIdentifier", "  gps-unit-001 ",
                "vehicleId", vehicle1.getId(),
                "status", "ACTIVE"
        ));
        assertThat(createRes.statusCode()).isEqualTo(201);
        JsonNode created = OBJECT_MAPPER.readTree(createRes.body());
        long deviceId = created.get("id").asLong();
        assertThat(created.get("deviceIdentifier").asText()).isEqualTo("GPS-UNIT-001");
        assertThat(created.get("vehicleId").asLong()).isEqualTo(vehicle1.getId());

        // Duplicate normalized identifier -> 409
        assertThat(manager.postJson("/api/tracking-devices", Map.of(
                "deviceIdentifier", "GPS-UNIT-001",
                "status", "ACTIVE"
        )).statusCode()).isEqualTo(409);

        // Second device attached to same vehicle -> 409
        assertThat(manager.postJson("/api/tracking-devices", Map.of(
                "deviceIdentifier", "GPS-UNIT-002",
                "vehicleId", vehicle1.getId(),
                "status", "ACTIVE"
        )).statusCode()).isEqualTo(409);

        // Detach vehicle1, then delete vehicle fails? Wait: vehicle1 has assignment1 too, test on unassignedVehicle
        HttpResponse<String> unassignedDeviceRes = manager.postJson("/api/tracking-devices", Map.of(
                "deviceIdentifier", "GPS-UNIT-UNASGN",
                "vehicleId", unassignedVehicle.getId(),
                "status", "ACTIVE"
        ));
        assertThat(unassignedDeviceRes.statusCode()).isEqualTo(201);
        long unassignedDeviceId = OBJECT_MAPPER.readTree(unassignedDeviceRes.body()).get("id").asLong();

        // VehicleTrackingDeviceReferenceCheck blocks deleting unassignedVehicle while device is attached
        assertThat(manager.delete("/api/vehicles/" + unassignedVehicle.getId()).statusCode()).isEqualTo(409);

        // Detach and deactivate device
        HttpResponse<String> detachRes = manager.patchJson("/api/tracking-devices/" + unassignedDeviceId + "/vehicle",
                new HashMap<>());
        assertThat(detachRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(detachRes.body()).get("vehicleId").isNull()).isTrue();

        HttpResponse<String> statusRes = manager.patchJson("/api/tracking-devices/" + deviceId + "/status",
                Map.of("status", "INACTIVE"));
        assertThat(statusRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(statusRes.body()).get("status").asText()).isEqualTo("INACTIVE");

        // Viewer can read devices, cannot mutate
        BrowserSessionClient viewer = login(VIEWER_EMAIL, TEST_PASSWORD);
        assertThat(viewer.get("/api/tracking-devices").statusCode()).isEqualTo(200);
        assertThat(viewer.get("/api/tracking-devices/" + deviceId).statusCode()).isEqualTo(200);
        assertThat(viewer.postJson("/api/tracking-devices", Map.of(
                "deviceIdentifier", "GPS-VIEWER",
                "status", "ACTIVE"
        )).statusCode()).isEqualTo(403);
        assertThat(viewer.patchJson("/api/tracking-devices/" + deviceId + "/status",
                Map.of("status", "ACTIVE")).statusCode()).isEqualTo(403);

        // Driver cannot access tracking devices
        BrowserSessionClient driver = login(DRIVER1_EMAIL, TEST_PASSWORD);
        assertThat(driver.get("/api/tracking-devices").statusCode()).isEqualTo(403);
    }

    @Test
    void ingestsValidLocationsAndEnforcesConsistencyAndValidation() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        // Attach active device to vehicle1
        HttpResponse<String> devRes = manager.postJson("/api/tracking-devices", Map.of(
                "deviceIdentifier", "GPS-V1",
                "vehicleId", vehicle1.getId(),
                "status", "ACTIVE"
        ));
        assertThat(devRes.statusCode()).isEqualTo(201);

        // Valid ingest with device
        Instant recordedAt = Instant.now().minus(2, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        HttpResponse<String> ingestRes = manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), "gps-v1", 12.9716, 77.5946, 48.5, 90.0, 4.2, recordedAt, "DEVICE_API"
        ));
        assertThat(ingestRes.statusCode()).isEqualTo(201);
        JsonNode saved = OBJECT_MAPPER.readTree(ingestRes.body());
        assertThat(saved.get("vehicleId").asLong()).isEqualTo(vehicle1.getId());
        assertThat(saved.get("deviceIdentifier").asText()).isEqualTo("GPS-V1");
        assertThat(saved.get("assignmentId").asLong()).isEqualTo(assignment1.getId());
        assertThat(Instant.parse(saved.get("recordedAt").asText())).isEqualTo(recordedAt);
        assertThat(Instant.parse(saved.get("ingestedAt").asText())).isAfterOrEqualTo(recordedAt);

        // Mismatched device (GPS-V1 belongs to vehicle1, not vehicle2) -> 409
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle2.getId(), "GPS-V1", 13.0, 77.6, 40.0, 180.0, 5.0, recordedAt, "DEVICE_API"
        )).statusCode()).isEqualTo(409);

        // Unknown device -> 404
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), "NO-SUCH-DEVICE", 13.0, 77.6, 40.0, 180.0, 5.0, recordedAt, "DEVICE_API"
        )).statusCode()).isEqualTo(404);

        // Inactive device -> 409
        long deviceId = OBJECT_MAPPER.readTree(devRes.body()).get("id").asLong();
        manager.patchJson("/api/tracking-devices/" + deviceId + "/status", Map.of("status", "INACTIVE"));
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), "GPS-V1", 13.0, 77.6, 40.0, 180.0, 5.0, recordedAt, "DEVICE_API"
        )).statusCode()).isEqualTo(409);

        // Unassigned vehicle -> 409
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                unassignedVehicle.getId(), null, 13.0, 77.6, 10.0, 0.0, 3.0, recordedAt, "SIMULATOR"
        )).statusCode()).isEqualTo(409);

        // Maintenance vehicle -> 409
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                maintenanceVehicle.getId(), null, 13.0, 77.6, 0.0, 0.0, 3.0, recordedAt, "SIMULATOR"
        )).statusCode()).isEqualTo(409);

        // Validation errors -> 400
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 95.0, 77.6, 10.0, 90.0, 3.0, recordedAt, "SIMULATOR"
        )).statusCode()).isEqualTo(400);
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 12.9, 190.0, 10.0, 90.0, 3.0, recordedAt, "SIMULATOR"
        )).statusCode()).isEqualTo(400);
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 12.9, 77.6, -5.0, 90.0, 3.0, recordedAt, "SIMULATOR"
        )).statusCode()).isEqualTo(400);
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 12.9, 77.6, 10.0, 365.0, 3.0, recordedAt, "SIMULATOR"
        )).statusCode()).isEqualTo(400);
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 12.9, 77.6, 10.0, 90.0, -1.0, recordedAt, "SIMULATOR"
        )).statusCode()).isEqualTo(400);
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 12.9, 77.6, 10.0, 90.0, 3.0,
                Instant.now().plus(15, ChronoUnit.MINUTES), "SIMULATOR"
        )).statusCode()).isEqualTo(400);
    }

    @Test
    void latestLocationsHistoryFilteringAndRoleAuthorization() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        Instant t1 = Instant.now().minus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        Instant t2 = Instant.now().minus(5, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        Instant t3 = Instant.now().minus(2, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);

        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 10.0, 20.0, 30.0, 45.0, 5.0, t1, "SIMULATOR"
        )).statusCode()).isEqualTo(201);
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 10.1, 20.1, 35.0, 50.0, 4.0, t2, "SIMULATOR"
        )).statusCode()).isEqualTo(201);
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle2.getId(), null, 11.0, 21.0, 55.0, 120.0, 3.0, t3, "SIMULATOR"
        )).statusCode()).isEqualTo(201);

        // Manager & Viewer see latest per vehicle (2 vehicles)
        BrowserSessionClient viewer = login(VIEWER_EMAIL, TEST_PASSWORD);
        JsonNode latestViewer = OBJECT_MAPPER.readTree(viewer.get("/api/locations/latest").body());
        assertThat(latestViewer).hasSize(2);
        assertThat(latestViewer.get(0).get("vehicleId").asLong()).isEqualTo(vehicle2.getId());
        assertThat(latestViewer.get(1).get("vehicleId").asLong()).isEqualTo(vehicle1.getId());
        assertThat(latestViewer.get(1).get("latitude").asDouble()).isEqualTo(10.1);

        // History ordering + limit
        JsonNode historyAll = OBJECT_MAPPER.readTree(
                viewer.get("/api/vehicles/" + vehicle1.getId() + "/locations").body()
        );
        assertThat(historyAll).hasSize(2);
        assertThat(historyAll.get(0).get("latitude").asDouble()).isEqualTo(10.1);
        assertThat(historyAll.get(1).get("latitude").asDouble()).isEqualTo(10.0);

        JsonNode historyLimited = OBJECT_MAPPER.readTree(
                viewer.get("/api/vehicles/" + vehicle1.getId() + "/locations?limit=1").body()
        );
        assertThat(historyLimited).hasSize(1);

        // Viewer cannot ingest
        assertThat(viewer.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 10.2, 20.2, 40.0, 60.0, 3.0, Instant.now(), "SIMULATOR"
        )).statusCode()).isEqualTo(403);

        // Driver1 sees only vehicle1 latest and history, denied vehicle2 history & ingest
        BrowserSessionClient driver1Client = login(DRIVER1_EMAIL, TEST_PASSWORD);
        JsonNode driver1Latest = OBJECT_MAPPER.readTree(driver1Client.get("/api/locations/latest").body());
        assertThat(driver1Latest).hasSize(1);
        assertThat(driver1Latest.get(0).get("vehicleId").asLong()).isEqualTo(vehicle1.getId());
        assertThat(driver1Latest.get(0).get("assignmentId").asLong()).isEqualTo(assignment1.getId());

        assertThat(driver1Client.get("/api/vehicles/" + vehicle1.getId() + "/locations").statusCode()).isEqualTo(200);
        assertThat(driver1Client.get("/api/vehicles/" + vehicle2.getId() + "/locations").statusCode()).isEqualTo(403);
        assertThat(driver1Client.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 10.2, 20.2, 40.0, 60.0, 3.0, Instant.now(), "SIMULATOR"
        )).statusCode()).isEqualTo(403);

        // Double-check assignment2 reference exists cleanly
        assertThat(assignment2.getId()).isPositive();
    }

    @Test
    void unassignedDriverGetsEmptyLatestAnd403OnHistory() throws Exception {
        String unassignedDriverEmail = "unassigned-drv-loc@fleetapp.local";
        createDriver("Unassigned Driver", unassignedDriverEmail, "LOC-DRV-UNASGN");

        BrowserSessionClient driverClient = login(unassignedDriverEmail, TEST_PASSWORD);

        HttpResponse<String> latestRes = driverClient.get("/api/locations/latest");
        assertThat(latestRes.statusCode()).isEqualTo(200);
        assertThat(OBJECT_MAPPER.readTree(latestRes.body())).isEmpty();

        HttpResponse<String> historyRes = driverClient.get("/api/vehicles/" + vehicle1.getId() + "/locations");
        assertThat(historyRes.statusCode()).isEqualTo(403);
    }

    @Test
    void vehicleWithLocationHistoryOnlyCannotBeDeleted() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);

        // Ingest location WITHOUT a tracking device
        Instant recordedAt = Instant.now().minus(1, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 12.9, 77.5, 25.0, 90.0, 4.0, recordedAt, "SIMULATOR"
        )).statusCode()).isEqualTo(201);

        // Confirm no tracking device is attached to vehicle1
        assertThat(trackingDeviceRepository.existsByVehicleId(vehicle1.getId())).isFalse();
        assertThat(locationRepository.existsByVehicleId(vehicle1.getId())).isTrue();

        // End the assignment so only location history (+ ended assignment) references vehicle1
        assertThat(manager.patchEmpty("/api/assignments/" + assignment1.getId() + "/end").statusCode()).isEqualTo(200);

        // Delete must be rejected with 409
        HttpResponse<String> deleteRes = manager.delete("/api/vehicles/" + vehicle1.getId());
        assertThat(deleteRes.statusCode()).isEqualTo(409);
        assertThat(vehicleRepository.existsById(vehicle1.getId())).isTrue();
    }

    @Test
    void latestLocationBreaksTiedTimestampsDeterministicallyByHighestId() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        Instant tiedTimestamp = Instant.now().minus(3, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);

        HttpResponse<String> first = manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 10.0, 20.0, 10.0, 0.0, 5.0, tiedTimestamp, "SIMULATOR"
        ));
        HttpResponse<String> second = manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 10.5, 20.5, 20.0, 90.0, 3.0, tiedTimestamp, "SIMULATOR"
        ));
        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(second.statusCode()).isEqualTo(201);
        long secondId = OBJECT_MAPPER.readTree(second.body()).get("id").asLong();

        JsonNode latest = OBJECT_MAPPER.readTree(manager.get("/api/locations/latest").body());
        assertThat(latest).hasSize(1);
        assertThat(latest.get(0).get("id").asLong()).isEqualTo(secondId);
        assertThat(latest.get(0).get("latitude").asDouble()).isEqualTo(10.5);
    }

    @Test
    void historySupportsFromToFilteringAndRejectsInvalidRangesAndLimits() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        Instant t1 = Instant.now().minus(30, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        Instant t2 = Instant.now().minus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        Instant t3 = Instant.now().minus(5, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);

        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 1.0, 1.0, 10.0, 0.0, 2.0, t1, "SIMULATOR"
        )).statusCode()).isEqualTo(201);
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 2.0, 2.0, 20.0, 90.0, 2.0, t2, "SIMULATOR"
        )).statusCode()).isEqualTo(201);
        assertThat(manager.postJson("/api/locations/ingest", locationPayload(
                vehicle1.getId(), null, 3.0, 3.0, 30.0, 180.0, 2.0, t3, "SIMULATOR"
        )).statusCode()).isEqualTo(201);

        // Valid from/to range returns only t2
        Instant from = t1.plus(5, ChronoUnit.MINUTES);
        Instant to = t3.minus(5, ChronoUnit.MINUTES);
        JsonNode filtered = OBJECT_MAPPER.readTree(
                manager.get("/api/vehicles/" + vehicle1.getId() + "/locations?from=" + from + "&to=" + to).body()
        );
        assertThat(filtered).hasSize(1);
        assertThat(filtered.get(0).get("latitude").asDouble()).isEqualTo(2.0);

        // Invalid range: from > to -> 400
        HttpResponse<String> badRange = manager.get(
                "/api/vehicles/" + vehicle1.getId() + "/locations?from=" + t3 + "&to=" + t1
        );
        assertThat(badRange.statusCode()).isEqualTo(400);

        // Invalid limits: 0 and 501 -> 400
        assertThat(manager.get("/api/vehicles/" + vehicle1.getId() + "/locations?limit=0").statusCode())
                .isEqualTo(400);
        assertThat(manager.get("/api/vehicles/" + vehicle1.getId() + "/locations?limit=501").statusCode())
                .isEqualTo(400);
    }

    @Test
    void nonFiniteGpsValuesAreRejectedWith400() throws Exception {
        BrowserSessionClient manager = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        Instant recordedAt = Instant.now().minus(1, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);

        // HTTP JSON literal NaN / Infinity / -Infinity must return 400, never 500
        for (String badValue : List.of("NaN", "Infinity", "-Infinity")) {
            String rawLat = """
                    {"vehicleId":%d,"latitude":%s,"longitude":77.5,"recordedAt":"%s","source":"SIMULATOR"}
                    """.formatted(vehicle1.getId(), badValue, recordedAt);
            assertThat(manager.postRawJson("/api/locations/ingest", rawLat).statusCode()).isEqualTo(400);

            String rawLng = """
                    {"vehicleId":%d,"latitude":12.9,"longitude":%s,"recordedAt":"%s","source":"SIMULATOR"}
                    """.formatted(vehicle1.getId(), badValue, recordedAt);
            assertThat(manager.postRawJson("/api/locations/ingest", rawLng).statusCode()).isEqualTo(400);

            String rawSpeed = """
                    {"vehicleId":%d,"latitude":12.9,"longitude":77.5,"speedKmh":%s,"recordedAt":"%s","source":"SIMULATOR"}
                    """.formatted(vehicle1.getId(), badValue, recordedAt);
            assertThat(manager.postRawJson("/api/locations/ingest", rawSpeed).statusCode()).isEqualTo(400);

            String rawHeading = """
                    {"vehicleId":%d,"latitude":12.9,"longitude":77.5,"headingDeg":%s,"recordedAt":"%s","source":"SIMULATOR"}
                    """.formatted(vehicle1.getId(), badValue, recordedAt);
            assertThat(manager.postRawJson("/api/locations/ingest", rawHeading).statusCode()).isEqualTo(400);

            String rawAccuracy = """
                    {"vehicleId":%d,"latitude":12.9,"longitude":77.5,"accuracyMeters":%s,"recordedAt":"%s","source":"SIMULATOR"}
                    """.formatted(vehicle1.getId(), badValue, recordedAt);
            assertThat(manager.postRawJson("/api/locations/ingest", rawAccuracy).statusCode()).isEqualTo(400);
        }

        // Service-level guard rejects Java Double.NaN / Infinity directly (protects internal callers like simulator)
        for (double bad : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThatThrownBy(() -> locationIngestionService.ingest(
                    new IngestLocationRequest(vehicle1.getId(), null, bad, 77.5, 10.0, 90.0, 5.0, recordedAt, LocationSource.SIMULATOR)))
                    .isInstanceOf(LocationValidationException.class);
            assertThatThrownBy(() -> locationIngestionService.ingest(
                    new IngestLocationRequest(vehicle1.getId(), null, 12.9, bad, 10.0, 90.0, 5.0, recordedAt, LocationSource.SIMULATOR)))
                    .isInstanceOf(LocationValidationException.class);
            assertThatThrownBy(() -> locationIngestionService.ingest(
                    new IngestLocationRequest(vehicle1.getId(), null, 12.9, 77.5, bad, 90.0, 5.0, recordedAt, LocationSource.SIMULATOR)))
                    .isInstanceOf(LocationValidationException.class);
            assertThatThrownBy(() -> locationIngestionService.ingest(
                    new IngestLocationRequest(vehicle1.getId(), null, 12.9, 77.5, 10.0, bad, 5.0, recordedAt, LocationSource.SIMULATOR)))
                    .isInstanceOf(LocationValidationException.class);
            assertThatThrownBy(() -> locationIngestionService.ingest(
                    new IngestLocationRequest(vehicle1.getId(), null, 12.9, 77.5, 10.0, 90.0, bad, recordedAt, LocationSource.SIMULATOR)))
                    .isInstanceOf(LocationValidationException.class);
        }
    }

    @Test
    void concurrentAssignmentEndingAndLocationIngestionAreSerializedByRowLock() throws Exception {
        BrowserSessionClient m1 = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        BrowserSessionClient m2 = login(MANAGER_EMAIL, MANAGER_PASSWORD);
        Instant recordedAt = Instant.now().minus(30, ChronoUnit.SECONDS).truncatedTo(ChronoUnit.MILLIS);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<HttpResponse<String>> ingestFuture = executor.submit(() -> {
                ready.countDown();
                start.await();
                return m1.postJson("/api/locations/ingest", locationPayload(
                        vehicle1.getId(), null, 12.97, 77.59, 40.0, 90.0, 4.0, recordedAt, "SIMULATOR"
                ));
            });
            Future<HttpResponse<String>> endFuture = executor.submit(() -> {
                ready.countDown();
                start.await();
                return m2.patchEmpty("/api/assignments/" + assignment1.getId() + "/end");
            });

            ready.await();
            start.countDown();

            int ingestStatus = ingestFuture.get().statusCode();
            int endStatus = endFuture.get().statusCode();

            assertThat(endStatus).isEqualTo(200);
            // Serialized outcome: either ingestion won the lock (201, 1 row) or end won first (409, 0 rows)
            assertThat(ingestStatus).isIn(201, 409);
            long persistedLocations = locationRepository.count();
            if (ingestStatus == 201) {
                assertThat(persistedLocations).isEqualTo(1L);
            } else {
                assertThat(persistedLocations).isZero();
            }
            assertThat(assignmentRepository.findById(assignment1.getId()).orElseThrow().getStatus().name())
                    .isEqualTo("ENDED");
        } finally {
            executor.shutdownNow();
        }
    }

    private Map<String, Object> locationPayload(
            Long vehicleId,
            String deviceIdentifier,
            Double latitude,
            Double longitude,
            Double speedKmh,
            Double headingDeg,
            Double accuracyMeters,
            Instant recordedAt,
            String source
    ) {
        Map<String, Object> map = new HashMap<>();
        map.put("vehicleId", vehicleId);
        map.put("deviceIdentifier", deviceIdentifier);
        map.put("latitude", latitude);
        map.put("longitude", longitude);
        map.put("speedKmh", speedKmh);
        map.put("headingDeg", headingDeg);
        map.put("accuracyMeters", accuracyMeters);
        map.put("recordedAt", recordedAt.toString());
        map.put("source", source);
        return map;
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
            return postRawJson(path, OBJECT_MAPPER.writeValueAsString(body));
        }

        private HttpResponse<String> postRawJson(String path, String rawJson) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(rawJson));
            addCsrf(builder);
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> patchEmpty(String path) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .method("PATCH", HttpRequest.BodyPublishers.noBody());
            addCsrf(builder);
            return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }

        private HttpResponse<String> patchJson(String path, Object body) throws Exception {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .header("Content-Type", "application/json")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(OBJECT_MAPPER.writeValueAsString(body)));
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
