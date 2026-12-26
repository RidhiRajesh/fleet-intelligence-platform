package com.fleetintelligence.report;

import com.fleetintelligence.geofence.Geofence;
import com.fleetintelligence.geofence.GeofenceEventRepository;
import com.fleetintelligence.geofence.GeofenceNotFoundException;
import com.fleetintelligence.geofence.GeofenceRepository;
import com.fleetintelligence.location.VehicleLocationRepository;
import com.fleetintelligence.trip.TripDetectionService;
import com.fleetintelligence.trip.TripResponse;
import com.fleetintelligence.trip.TripStatus;
import com.fleetintelligence.vehicle.Vehicle;
import com.fleetintelligence.vehicle.VehicleNotFoundException;
import com.fleetintelligence.vehicle.VehicleRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ReportService {

    private static final Instant MAX_TO_BOUND = Instant.parse("2100-01-01T00:00:00Z");

    private final TripDetectionService tripDetectionService;
    private final VehicleRepository vehicleRepository;
    private final VehicleLocationRepository locationRepository;
    private final GeofenceRepository geofenceRepository;
    private final GeofenceEventRepository geofenceEventRepository;

    public ReportService(
            TripDetectionService tripDetectionService,
            VehicleRepository vehicleRepository,
            VehicleLocationRepository locationRepository,
            GeofenceRepository geofenceRepository,
            GeofenceEventRepository geofenceEventRepository
    ) {
        this.tripDetectionService = tripDetectionService;
        this.vehicleRepository = vehicleRepository;
        this.locationRepository = locationRepository;
        this.geofenceRepository = geofenceRepository;
        this.geofenceEventRepository = geofenceEventRepository;
    }

    @Transactional(readOnly = true)
    public TripReportResponse getTripReport(
            String rawFrom,
            String rawTo,
            Long vehicleId,
            Long driverId,
            Authentication authentication
    ) {
        DateRange range = parseAndValidateRange(rawFrom, rawTo);
        List<TripResponse> trips = tripDetectionService.listTrips(vehicleId, range.from(), range.to(), authentication);
        if (driverId != null) {
            trips = trips.stream()
                    .filter(trip -> driverId.equals(trip.driverId()))
                    .toList();
        }

        double totalDistance = 0.0;
        long totalDuration = 0L;
        long inProgress = 0L;
        long completed = 0L;

        for (TripResponse trip : trips) {
            totalDistance += trip.distanceKm();
            totalDuration += trip.durationSeconds();
            if (trip.status() == TripStatus.IN_PROGRESS) {
                inProgress++;
            } else {
                completed++;
            }
        }

        TripReportResponse.Summary summary = new TripReportResponse.Summary(
                trips.size(),
                roundDistance(totalDistance),
                totalDuration,
                inProgress,
                completed
        );
        return new TripReportResponse(range.from(), range.to(), summary, trips);
    }

    @Transactional(readOnly = true)
    public UtilizationReportResponse getUtilizationReport(
            String rawFrom,
            String rawTo,
            Long vehicleId,
            Authentication authentication
    ) {
        DateRange range = parseAndValidateRange(rawFrom, rawTo);

        List<Vehicle> vehicles;
        if (vehicleId != null) {
            Vehicle vehicle = vehicleRepository.findById(vehicleId)
                    .orElseThrow(() -> new VehicleNotFoundException(vehicleId));
            vehicles = List.of(vehicle);
        } else {
            vehicles = vehicleRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                    .sorted(Comparator.comparing(Vehicle::getRegistrationNumber))
                    .toList();
        }

        // 1. Aggregate trip metrics independently from GPS point counts.
        List<TripResponse> trips = tripDetectionService.listTrips(vehicleId, range.from(), range.to(), authentication);
        Map<Long, long[]> tripCountAndDuration = new HashMap<>();
        Map<Long, Double> tripDistance = new HashMap<>();

        for (TripResponse trip : trips) {
            long[] counts = tripCountAndDuration.computeIfAbsent(trip.vehicleId(), k -> new long[2]);
            counts[0]++;
            counts[1] += trip.durationSeconds();
            tripDistance.merge(trip.vehicleId(), trip.distanceKm(), Double::sum);
        }

        // 2. Aggregate GPS point counts in a separate query to prevent SQL join multiplication.
        Map<Long, long[]> gpsCount = new HashMap<>();
        Map<Long, Instant> gpsLastRecorded = new HashMap<>();
        for (Object[] row : locationRepository.aggregateByVehicleBetween(range.from(), range.to(), vehicleId)) {
            Long vId = (Long) row[0];
            long count = ((Number) row[1]).longValue();
            Instant lastRecorded = (Instant) row[2];
            gpsCount.put(vId, new long[]{count});
            gpsLastRecorded.put(vId, lastRecorded);
        }

        List<UtilizationReportResponse.Row> rows = new ArrayList<>(vehicles.size());
        for (Vehicle vehicle : vehicles) {
            long[] td = tripCountAndDuration.getOrDefault(vehicle.getId(), new long[2]);
            double distance = roundDistance(tripDistance.getOrDefault(vehicle.getId(), 0.0));
            long points = gpsCount.containsKey(vehicle.getId()) ? gpsCount.get(vehicle.getId())[0] : 0L;
            Instant lastRecorded = gpsLastRecorded.get(vehicle.getId());

            rows.add(new UtilizationReportResponse.Row(
                    vehicle.getId(),
                    vehicle.getRegistrationNumber(),
                    vehicle.getStatus(),
                    td[0],
                    distance,
                    td[1],
                    points,
                    lastRecorded
            ));
        }

        return new UtilizationReportResponse(range.from(), range.to(), rows);
    }

    @Transactional(readOnly = true)
    public GeofenceReportResponse getGeofenceReport(
            String rawFrom,
            String rawTo,
            Long geofenceId
    ) {
        DateRange range = parseAndValidateRange(rawFrom, rawTo);

        List<Geofence> geofences;
        if (geofenceId != null) {
            Geofence geofence = geofenceRepository.findById(geofenceId)
                    .orElseThrow(() -> new GeofenceNotFoundException(geofenceId));
            geofences = List.of(geofence);
        } else {
            geofences = geofenceRepository.findAllByOrderByNameAscIdAsc();
        }

        Map<Long, long[]> countsByGeofence = new HashMap<>();
        Map<Long, Instant> lastEventByGeofence = new HashMap<>();
        for (Object[] row : geofenceEventRepository.aggregateByGeofenceBetween(range.from(), range.to(), geofenceId)) {
            Long gId = (Long) row[0];
            long enterCount = row[1] == null ? 0L : ((Number) row[1]).longValue();
            long exitCount = row[2] == null ? 0L : ((Number) row[2]).longValue();
            Instant lastEventAt = (Instant) row[3];
            countsByGeofence.put(gId, new long[]{enterCount, exitCount});
            lastEventByGeofence.put(gId, lastEventAt);
        }

        long totalEnter = 0L;
        long totalExit = 0L;
        List<GeofenceReportResponse.Row> rows = new ArrayList<>(geofences.size());
        for (Geofence geofence : geofences) {
            long[] counts = countsByGeofence.getOrDefault(geofence.getId(), new long[2]);
            long enterCount = counts[0];
            long exitCount = counts[1];
            totalEnter += enterCount;
            totalExit += exitCount;

            rows.add(new GeofenceReportResponse.Row(
                    geofence.getId(),
                    geofence.getName(),
                    geofence.getStatus(),
                    enterCount,
                    exitCount,
                    enterCount + exitCount,
                    lastEventByGeofence.get(geofence.getId())
            ));
        }

        return new GeofenceReportResponse(range.from(), range.to(), totalEnter, totalExit, rows);
    }

    public String exportTripsCsv(TripReportResponse report) {
        List<String> headers = List.of(
                "Trip ID",
                "Vehicle",
                "Driver",
                "Assignment ID",
                "Status",
                "Start Time",
                "End Time",
                "Duration (s)",
                "Distance (km)",
                "Point Count"
        );
        List<List<Object>> rows = report.rows().stream()
                .map(t -> List.<Object>of(
                        t.tripId(),
                        t.vehicleRegistrationNumber(),
                        t.driverName(),
                        t.assignmentId(),
                        t.status().name(),
                        t.startTime().toString(),
                        t.endTime().toString(),
                        t.durationSeconds(),
                        t.distanceKm(),
                        t.pointCount()
                ))
                .toList();
        return CsvExportHelper.toCsv(headers, rows);
    }

    public String exportUtilizationCsv(UtilizationReportResponse report) {
        List<String> headers = List.of(
                "Vehicle ID",
                "Registration Number",
                "Status",
                "Trip Count",
                "Total Distance (km)",
                "Total Duration (s)",
                "GPS Point Count",
                "Last Recorded At"
        );
        List<List<Object>> rows = report.rows().stream()
                .map(r -> List.<Object>of(
                        r.vehicleId(),
                        r.registrationNumber(),
                        r.status().name(),
                        r.tripCount(),
                        r.totalDistanceKm(),
                        r.totalDurationSeconds(),
                        r.gpsPointCount(),
                        r.lastRecordedAt() != null ? r.lastRecordedAt().toString() : ""
                ))
                .toList();
        return CsvExportHelper.toCsv(headers, rows);
    }

    public String exportGeofencesCsv(GeofenceReportResponse report) {
        List<String> headers = List.of(
                "Geofence ID",
                "Geofence Name",
                "Status",
                "Enter Count",
                "Exit Count",
                "Total Events",
                "Last Event At"
        );
        List<List<Object>> rows = report.rows().stream()
                .map(r -> List.<Object>of(
                        r.geofenceId(),
                        r.geofenceName(),
                        r.status().name(),
                        r.enterCount(),
                        r.exitCount(),
                        r.totalEvents(),
                        r.lastEventAt() != null ? r.lastEventAt().toString() : ""
                ))
                .toList();
        return CsvExportHelper.toCsv(headers, rows);
    }

    /**
     * Parses inclusive ISO-8601 date (YYYY-MM-DD) or date-time (Instant) boundaries.
     * Date-only 'from' resolves to 00:00:00Z; date-only 'to' resolves to 23:59:59.999999Z.
     */
    private DateRange parseAndValidateRange(String rawFrom, String rawTo) {
        Instant from = parseBoundary(rawFrom, "from", false, Instant.EPOCH);
        Instant to = parseBoundary(rawTo, "to", true, MAX_TO_BOUND);
        if (from.isAfter(to)) {
            throw new ReportValidationException("from", "'from' date must not be after 'to' date");
        }
        return new DateRange(from, to);
    }

    private Instant parseBoundary(String raw, String field, boolean endOfDay, Instant defaultValue) {
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        String trimmed = raw.trim();
        try {
            if (trimmed.length() == 10 && trimmed.indexOf('T') < 0) {
                LocalDate date = LocalDate.parse(trimmed);
                return endOfDay
                        ? date.atTime(LocalTime.of(23, 59, 59, 999_999_000)).toInstant(ZoneOffset.UTC)
                        : date.atStartOfDay().toInstant(ZoneOffset.UTC);
            }
            return Instant.parse(trimmed);
        } catch (DateTimeParseException ex) {
            throw new ReportValidationException(
                    field,
                    "Invalid ISO-8601 date or timestamp for '" + field + "'"
            );
        }
    }

    private double roundDistance(double km) {
        return Math.round(km * 1000.0) / 1000.0;
    }

    private record DateRange(Instant from, Instant to) {
    }
}
