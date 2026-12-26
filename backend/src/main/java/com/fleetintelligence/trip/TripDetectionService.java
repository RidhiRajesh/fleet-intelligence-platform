package com.fleetintelligence.trip;

import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.assignment.AssignmentStatus;
import com.fleetintelligence.auth.DatabaseUserDetailsService;
import com.fleetintelligence.location.VehicleLocation;
import com.fleetintelligence.location.VehicleLocationRepository;
import com.fleetintelligence.vehicle.VehicleNotFoundException;
import com.fleetintelligence.vehicle.VehicleRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stateless, deterministic trip detection derived directly from append-only
 * GPS location history and vehicle-driver assignments.
 */
@Service
public class TripDetectionService {

    public static final Duration GAP_THRESHOLD = Duration.ofMinutes(10);
    private static final double EARTH_RADIUS_KM = 6371.0088;
    private static final Pattern TRIP_ID_PATTERN = Pattern.compile("^(\\d+)-(\\d+)-(\\d+)$");

    private static final Comparator<VehicleLocation> CHRONOLOGICAL_ORDER =
            Comparator.comparing(VehicleLocation::getRecordedAt)
                    .thenComparing(VehicleLocation::getId);

    private static final Comparator<TripResponse> NEWEST_FIRST =
            Comparator.comparing(TripResponse::startTime).reversed()
                    .thenComparing(TripResponse::assignmentId, Comparator.reverseOrder());

    private final VehicleLocationRepository locationRepository;
    private final VehicleRepository vehicleRepository;
    private final AssignmentRepository assignmentRepository;

    public TripDetectionService(
            VehicleLocationRepository locationRepository,
            VehicleRepository vehicleRepository,
            AssignmentRepository assignmentRepository
    ) {
        this.locationRepository = locationRepository;
        this.vehicleRepository = vehicleRepository;
        this.assignmentRepository = assignmentRepository;
    }

    @Transactional(readOnly = true)
    public List<TripResponse> listTrips(
            Long vehicleId,
            Instant from,
            Instant to,
            Authentication authentication
    ) {
        validateRange(from, to);

        List<VehicleLocation> locations;
        if (isManagerOrViewer(authentication)) {
            if (vehicleId != null) {
                if (!vehicleRepository.existsById(vehicleId)) {
                    throw new VehicleNotFoundException(vehicleId);
                }
                locations = locationRepository.findByVehicleIdForTripDetection(vehicleId);
            } else {
                locations = locationRepository.findAllForTripDetection();
            }
        } else {
            Long currentUserId = extractUserId(authentication);
            locations = locationRepository.findByDriverUserIdForTripDetection(currentUserId);
            if (vehicleId != null) {
                locations = locations.stream()
                        .filter(loc -> loc.getVehicle().getId().equals(vehicleId))
                        .toList();
            }
        }

        Instant now = Instant.now();
        return detectTrips(locations, now).stream()
                .map(DetectedTrip::trip)
                .filter(trip -> matchesRange(trip, from, to))
                .sorted(NEWEST_FIRST)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TripResponse> listTripsForVehicle(
            Long vehicleId,
            Instant from,
            Instant to,
            Authentication authentication
    ) {
        validateRange(from, to);

        List<VehicleLocation> locations;
        if (isManagerOrViewer(authentication)) {
            if (!vehicleRepository.existsById(vehicleId)) {
                throw new VehicleNotFoundException(vehicleId);
            }
            locations = locationRepository.findByVehicleIdForTripDetection(vehicleId);
        } else {
            Long currentUserId = extractUserId(authentication);
            List<VehicleLocation> driverLocations = locationRepository
                    .findByDriverUserIdForTripDetection(currentUserId)
                    .stream()
                    .filter(loc -> loc.getVehicle().getId().equals(vehicleId))
                    .toList();
            if (driverLocations.isEmpty()) {
                throw new AccessDeniedException("Drivers may only view trips for their own assignments");
            }
            locations = driverLocations;
        }

        Instant now = Instant.now();
        return detectTrips(locations, now).stream()
                .map(DetectedTrip::trip)
                .filter(trip -> matchesRange(trip, from, to))
                .sorted(NEWEST_FIRST)
                .toList();
    }

    @Transactional(readOnly = true)
    public TripDetailResponse getTripDetail(String tripId, Authentication authentication) {
        ParsedTripId parsed = parseTripId(tripId);

        Assignment assignment = assignmentRepository.findByIdWithDetails(parsed.assignmentId())
                .orElseThrow(() -> new TripNotFoundException("Trip not found: " + tripId));

        if (!isManagerOrViewer(authentication)) {
            Long currentUserId = extractUserId(authentication);
            if (!assignment.getDriver().getUser().getId().equals(currentUserId)) {
                throw new AccessDeniedException("Drivers may only view their own trips");
            }
        }

        List<VehicleLocation> assignmentLocations =
                locationRepository.findByAssignmentIdForTripDetection(parsed.assignmentId());

        Instant now = Instant.now();
        return detectTripsForAssignment(assignment, assignmentLocations, now).stream()
                .filter(detected -> detected.trip().tripId().equals(tripId))
                .findFirst()
                .map(detected -> new TripDetailResponse(
                        detected.trip(),
                        detected.points().stream().map(TripPointResponse::from).toList()
                ))
                .orElseThrow(() -> new TripNotFoundException("Trip not found: " + tripId));
    }

    private List<DetectedTrip> detectTrips(List<VehicleLocation> locations, Instant now) {
        if (locations.isEmpty()) {
            return List.of();
        }

        Map<Long, List<VehicleLocation>> byAssignment = new LinkedHashMap<>();
        for (VehicleLocation location : locations) {
            byAssignment
                    .computeIfAbsent(location.getAssignment().getId(), ignored -> new ArrayList<>())
                    .add(location);
        }

        List<DetectedTrip> trips = new ArrayList<>();
        for (List<VehicleLocation> group : byAssignment.values()) {
            Assignment assignment = group.getFirst().getAssignment();
            trips.addAll(detectTripsForAssignment(assignment, group, now));
        }
        return trips;
    }

    List<DetectedTrip> detectTripsForAssignment(
            Assignment assignment,
            List<VehicleLocation> rawLocations,
            Instant now
    ) {
        if (rawLocations.isEmpty()) {
            return List.of();
        }

        List<VehicleLocation> sorted = new ArrayList<>(rawLocations);
        sorted.sort(CHRONOLOGICAL_ORDER);

        List<List<VehicleLocation>> segments = new ArrayList<>();
        List<VehicleLocation> currentSegment = new ArrayList<>();

        for (VehicleLocation point : sorted) {
            if (currentSegment.isEmpty()) {
                currentSegment.add(point);
                continue;
            }

            VehicleLocation previous = currentSegment.getLast();
            Duration gap = Duration.between(previous.getRecordedAt(), point.getRecordedAt());
            if (gap.compareTo(GAP_THRESHOLD) > 0) {
                segments.add(currentSegment);
                currentSegment = new ArrayList<>();
            }
            currentSegment.add(point);
        }
        segments.add(currentSegment);

        List<DetectedTrip> detected = new ArrayList<>(segments.size());
        for (int index = 0; index < segments.size(); index++) {
            List<VehicleLocation> segment = segments.get(index);
            boolean isLatestSegment = index == segments.size() - 1;
            TripStatus status = resolveStatus(assignment, segment.getLast(), isLatestSegment, now);
            detected.add(new DetectedTrip(buildTripResponse(assignment, segment, status), segment));
        }
        return detected;
    }

    private TripStatus resolveStatus(
            Assignment assignment,
            VehicleLocation lastPoint,
            boolean isLatestSegment,
            Instant now
    ) {
        if (!isLatestSegment || assignment.getStatus() != AssignmentStatus.ACTIVE) {
            return TripStatus.COMPLETED;
        }
        Duration silence = Duration.between(lastPoint.getRecordedAt(), now);
        return silence.compareTo(GAP_THRESHOLD) <= 0
                ? TripStatus.IN_PROGRESS
                : TripStatus.COMPLETED;
    }

    private TripResponse buildTripResponse(
            Assignment assignment,
            List<VehicleLocation> segment,
            TripStatus status
    ) {
        VehicleLocation start = segment.getFirst();
        VehicleLocation end = segment.getLast();

        String tripId = assignment.getId() + "-" + start.getId() + "-" + end.getId();
        long durationSeconds = Math.max(0L, Duration.between(start.getRecordedAt(), end.getRecordedAt()).getSeconds());
        double distanceKm = calculateTotalDistanceKm(segment);

        return new TripResponse(
                tripId,
                start.getVehicle().getId(),
                start.getVehicle().getRegistrationNumber(),
                assignment.getDriver().getId(),
                assignment.getDriver().getFullName(),
                assignment.getId(),
                start.getRecordedAt(),
                end.getRecordedAt(),
                durationSeconds,
                start.getLatitude(),
                start.getLongitude(),
                end.getLatitude(),
                end.getLongitude(),
                distanceKm,
                segment.size(),
                status
        );
    }

    static double calculateTotalDistanceKm(List<VehicleLocation> orderedPoints) {
        if (orderedPoints.size() < 2) {
            return 0.0;
        }
        double total = 0.0;
        for (int i = 1; i < orderedPoints.size(); i++) {
            VehicleLocation prev = orderedPoints.get(i - 1);
            VehicleLocation curr = orderedPoints.get(i);
            total += haversineKm(prev.getLatitude(), prev.getLongitude(), curr.getLatitude(), curr.getLongitude());
        }
        return total;
    }

    static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double radLat1 = Math.toRadians(lat1);
        double radLat2 = Math.toRadians(lat2);

        double sinHalfLat = Math.sin(dLat / 2.0);
        double sinHalfLon = Math.sin(dLon / 2.0);

        double a = sinHalfLat * sinHalfLat
                + Math.cos(radLat1) * Math.cos(radLat2) * sinHalfLon * sinHalfLon;
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));
        return EARTH_RADIUS_KM * c;
    }

    private ParsedTripId parseTripId(String tripId) {
        if (tripId == null || tripId.isBlank()) {
            throw new TripValidationException("Trip identifier is required");
        }
        Matcher matcher = TRIP_ID_PATTERN.matcher(tripId);
        if (!matcher.matches()) {
            throw new TripValidationException("Invalid trip identifier format");
        }
        try {
            long assignmentId = Long.parseLong(matcher.group(1));
            long startLocationId = Long.parseLong(matcher.group(2));
            long endLocationId = Long.parseLong(matcher.group(3));
            return new ParsedTripId(assignmentId, startLocationId, endLocationId);
        } catch (NumberFormatException ex) {
            throw new TripValidationException("Invalid trip identifier format");
        }
    }

    private void validateRange(Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new TripValidationException("'from' timestamp must not be after 'to' timestamp");
        }
    }

    private boolean matchesRange(TripResponse trip, Instant from, Instant to) {
        if (from != null && trip.endTime().isBefore(from)) {
            return false;
        }
        if (to != null && trip.startTime().isAfter(to)) {
            return false;
        }
        return true;
    }

    private boolean isManagerOrViewer(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> "ROLE_MANAGER".equals(role) || "ROLE_VIEWER".equals(role));
    }

    private Long extractUserId(Authentication authentication) {
        if (authentication == null
                || !(authentication.getPrincipal() instanceof DatabaseUserDetailsService.FleetUserPrincipal principal)) {
            throw new AccessDeniedException("Authentication required");
        }
        return principal.getId();
    }

    record DetectedTrip(TripResponse trip, List<VehicleLocation> points) {
    }

    private record ParsedTripId(long assignmentId, long startLocationId, long endLocationId) {
    }
}
