package com.fleetintelligence.location;

import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.assignment.AssignmentStatus;
import com.fleetintelligence.auth.DatabaseUserDetailsService;
import com.fleetintelligence.geofence.GeofenceEventEvaluator;
import com.fleetintelligence.tracking.TrackingDevice;
import com.fleetintelligence.tracking.TrackingDeviceNotFoundException;
import com.fleetintelligence.tracking.TrackingDeviceRepository;
import com.fleetintelligence.tracking.TrackingDeviceStatus;
import com.fleetintelligence.vehicle.Vehicle;
import com.fleetintelligence.vehicle.VehicleNotFoundException;
import com.fleetintelligence.vehicle.VehicleRepository;
import com.fleetintelligence.vehicle.VehicleStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class LocationIngestionService {

    private static final Duration MAX_FUTURE_SKEW = Duration.ofMinutes(5);
    private static final int DEFAULT_HISTORY_LIMIT = 100;
    private static final int MAX_HISTORY_LIMIT = 500;
    private static final Instant MAX_HISTORY_TO = Instant.parse("2100-01-01T00:00:00Z");

    private final VehicleLocationRepository locationRepository;
    private final VehicleRepository vehicleRepository;
    private final TrackingDeviceRepository trackingDeviceRepository;
    private final AssignmentRepository assignmentRepository;
    private final GeofenceEventEvaluator geofenceEventEvaluator;

    public LocationIngestionService(
            VehicleLocationRepository locationRepository,
            VehicleRepository vehicleRepository,
            TrackingDeviceRepository trackingDeviceRepository,
            AssignmentRepository assignmentRepository,
            GeofenceEventEvaluator geofenceEventEvaluator
    ) {
        this.locationRepository = locationRepository;
        this.vehicleRepository = vehicleRepository;
        this.trackingDeviceRepository = trackingDeviceRepository;
        this.assignmentRepository = assignmentRepository;
        this.geofenceEventEvaluator = geofenceEventEvaluator;
    }

    @Transactional
    public VehicleLocationResponse ingest(IngestLocationRequest request) {
        validateCoordinatesAndMetrics(request);
        validateRecordedAt(request.recordedAt());

        Vehicle vehicle = vehicleRepository.findById(request.vehicleId())
                .orElseThrow(() -> new VehicleNotFoundException(request.vehicleId()));

        if (vehicle.getStatus() != VehicleStatus.ACTIVE) {
            throw new LocationConflictException(
                    "Locations can only be ingested for ACTIVE vehicles (vehicle '"
                            + vehicle.getRegistrationNumber() + "' is " + vehicle.getStatus() + ")"
            );
        }

        TrackingDevice device = resolveAndValidateDevice(request.deviceIdentifier(), vehicle);

        // Acquire row lock on the active assignment to serialize with concurrent assignment ending.
        Assignment activeAssignment = assignmentRepository.findActiveByVehicleIdForUpdate(vehicle.getId())
                .orElseThrow(() -> new LocationConflictException(
                        "Vehicle '" + vehicle.getRegistrationNumber()
                                + "' does not have an active driver assignment"
                ));

        if (activeAssignment.getStatus() != AssignmentStatus.ACTIVE
                || !activeAssignment.getVehicle().getId().equals(vehicle.getId())) {
            throw new LocationConflictException(
                    "Active assignment mismatch for vehicle '" + vehicle.getRegistrationNumber() + "'"
            );
        }

        LocationSource source = request.source() != null ? request.source() : LocationSource.DEVICE_API;

        VehicleLocation location = new VehicleLocation(
                vehicle,
                device,
                activeAssignment,
                request.latitude(),
                request.longitude(),
                request.speedKmh(),
                request.headingDeg(),
                request.accuracyMeters(),
                request.recordedAt(),
                source
        );

        VehicleLocation saved = locationRepository.saveAndFlush(location);
        geofenceEventEvaluator.evaluate(saved);
        return VehicleLocationResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<VehicleLocationResponse> getLatestLocations(Authentication authentication) {
        if (hasRole(authentication, "ROLE_MANAGER") || hasRole(authentication, "ROLE_VIEWER")) {
            List<Long> latestIds = locationRepository.findLatestLocationIdsPerVehicle();
            if (latestIds.isEmpty()) {
                return List.of();
            }
            return locationRepository.findByIdsWithDetails(latestIds)
                    .stream()
                    .map(VehicleLocationResponse::from)
                    .toList();
        }

        Long currentUserId = extractUserId(authentication);
        Optional<Assignment> activeAssignment = assignmentRepository.findActiveByDriverUserId(currentUserId);
        if (activeAssignment.isEmpty()) {
            return List.of();
        }

        Long assignedVehicleId = activeAssignment.get().getVehicle().getId();
        return locationRepository.findLatestForVehicle(assignedVehicleId, PageRequest.of(0, 1))
                .stream()
                .map(VehicleLocationResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<VehicleLocationResponse> getVehicleHistory(
            Long vehicleId,
            Instant from,
            Instant to,
            Integer limit,
            Authentication authentication
    ) {
        if (!hasRole(authentication, "ROLE_MANAGER") && !hasRole(authentication, "ROLE_VIEWER")) {
            Long currentUserId = extractUserId(authentication);
            Optional<Assignment> activeAssignment = assignmentRepository.findActiveByDriverUserId(currentUserId);
            if (activeAssignment.isEmpty() || !activeAssignment.get().getVehicle().getId().equals(vehicleId)) {
                throw new AccessDeniedException("Drivers may only view location history for their assigned vehicle");
            }
        } else if (!vehicleRepository.existsById(vehicleId)) {
            throw new VehicleNotFoundException(vehicleId);
        }

        Instant effectiveFrom = from != null ? from : Instant.EPOCH;
        Instant effectiveTo = to != null ? to : MAX_HISTORY_TO;
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new LocationValidationException("from", "'from' timestamp must not be after 'to' timestamp");
        }

        int effectiveLimit = normalizeLimit(limit);
        return locationRepository.findHistoryByVehicleIdBetween(
                        vehicleId,
                        effectiveFrom,
                        effectiveTo,
                        PageRequest.of(0, effectiveLimit)
                )
                .stream()
                .map(VehicleLocationResponse::from)
                .toList();
    }

    private TrackingDevice resolveAndValidateDevice(String deviceIdentifier, Vehicle vehicle) {
        if (deviceIdentifier == null || deviceIdentifier.isBlank()) {
            return null;
        }
        String normalized = TrackingDevice.normalizeIdentifier(deviceIdentifier);
        TrackingDevice device = trackingDeviceRepository.findByDeviceIdentifierIgnoreCaseWithVehicle(normalized)
                .orElseThrow(() -> new TrackingDeviceNotFoundException(
                        "Tracking device not found with identifier: " + normalized
                ));

        if (device.getStatus() != TrackingDeviceStatus.ACTIVE) {
            throw new LocationConflictException(
                    "Tracking device '" + normalized + "' is not ACTIVE"
            );
        }
        if (device.getVehicle() == null || !device.getVehicle().getId().equals(vehicle.getId())) {
            throw new LocationConflictException(
                    "Tracking device '" + normalized + "' is not attached to vehicle '"
                            + vehicle.getRegistrationNumber() + "'"
            );
        }
        return device;
    }

    private void validateCoordinatesAndMetrics(IngestLocationRequest request) {
        if (request.latitude() == null
                || !Double.isFinite(request.latitude())
                || request.latitude() < -90.0
                || request.latitude() > 90.0) {
            throw new LocationValidationException("latitude", "Latitude must be a finite number between -90 and 90");
        }
        if (request.longitude() == null
                || !Double.isFinite(request.longitude())
                || request.longitude() < -180.0
                || request.longitude() > 180.0) {
            throw new LocationValidationException("longitude", "Longitude must be a finite number between -180 and 180");
        }
        if (request.speedKmh() != null
                && (!Double.isFinite(request.speedKmh()) || request.speedKmh() < 0.0)) {
            throw new LocationValidationException("speedKmh", "Speed must be a finite non-negative number");
        }
        if (request.headingDeg() != null
                && (!Double.isFinite(request.headingDeg()) || request.headingDeg() < 0.0 || request.headingDeg() > 360.0)) {
            throw new LocationValidationException("headingDeg", "Heading must be a finite number between 0 and 360");
        }
        if (request.accuracyMeters() != null
                && (!Double.isFinite(request.accuracyMeters()) || request.accuracyMeters() < 0.0)) {
            throw new LocationValidationException("accuracyMeters", "Accuracy must be a finite non-negative number");
        }
    }

    private void validateRecordedAt(Instant recordedAt) {
        if (recordedAt == null) {
            throw new LocationValidationException("recordedAt", "Recorded timestamp is required");
        }
        Instant maxAllowed = Instant.now().plus(MAX_FUTURE_SKEW);
        if (recordedAt.isAfter(maxAllowed)) {
            throw new LocationValidationException(
                    "recordedAt",
                    "Recorded timestamp must not be more than 5 minutes in the future"
            );
        }
    }

    private int normalizeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_HISTORY_LIMIT;
        }
        if (limit < 1 || limit > MAX_HISTORY_LIMIT) {
            throw new LocationValidationException(
                    "limit",
                    "Limit must be between 1 and " + MAX_HISTORY_LIMIT
            );
        }
        return limit;
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role::equals);
    }

    private Long extractUserId(Authentication authentication) {
        if (authentication == null
                || !(authentication.getPrincipal() instanceof DatabaseUserDetailsService.FleetUserPrincipal principal)) {
            throw new AccessDeniedException("Authentication required");
        }
        return principal.getId();
    }
}
