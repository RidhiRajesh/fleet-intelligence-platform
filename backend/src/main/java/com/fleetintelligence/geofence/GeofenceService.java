package com.fleetintelligence.geofence;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class GeofenceService {

    private static final int DEFAULT_EVENT_LIMIT = 100;
    private static final int MAX_EVENT_LIMIT = 500;

    private final GeofenceRepository geofenceRepository;
    private final GeofenceVehicleStateRepository stateRepository;
    private final GeofenceEventRepository eventRepository;

    public GeofenceService(
            GeofenceRepository geofenceRepository,
            GeofenceVehicleStateRepository stateRepository,
            GeofenceEventRepository eventRepository
    ) {
        this.geofenceRepository = geofenceRepository;
        this.stateRepository = stateRepository;
        this.eventRepository = eventRepository;
    }

    @Transactional(readOnly = true)
    public List<GeofenceResponse> listAll() {
        return geofenceRepository.findAllByOrderByNameAscIdAsc()
                .stream()
                .map(GeofenceResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public GeofenceResponse getById(Long id) {
        Geofence geofence = geofenceRepository.findById(id)
                .orElseThrow(() -> new GeofenceNotFoundException(id));
        return GeofenceResponse.from(geofence);
    }

    @Transactional
    public GeofenceResponse create(GeofenceRequest request) {
        String normalizedName = validateAndNormalizeName(request.name());
        validateGeometry(request.centerLatitude(), request.centerLongitude(), request.radiusMeters());

        if (geofenceRepository.existsByNameIgnoreCase(normalizedName)) {
            throw new GeofenceConflictException("A geofence named '" + normalizedName + "' already exists");
        }

        Geofence geofence = new Geofence(
                normalizedName,
                request.description(),
                request.centerLatitude(),
                request.centerLongitude(),
                request.radiusMeters(),
                GeofenceStatus.ACTIVE
        );

        try {
            Geofence saved = geofenceRepository.saveAndFlush(geofence);
            return GeofenceResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new GeofenceConflictException("A geofence named '" + normalizedName + "' already exists");
        }
    }

    @Transactional
    public GeofenceResponse update(Long id, GeofenceRequest request) {
        String normalizedName = validateAndNormalizeName(request.name());
        validateGeometry(request.centerLatitude(), request.centerLongitude(), request.radiusMeters());

        Geofence geofence = geofenceRepository.findById(id)
                .orElseThrow(() -> new GeofenceNotFoundException(id));

        if (geofenceRepository.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
            throw new GeofenceConflictException("A geofence named '" + normalizedName + "' already exists");
        }

        boolean geometryChanged = geofence.update(
                normalizedName,
                request.description(),
                request.centerLatitude(),
                request.centerLongitude(),
                request.radiusMeters()
        );

        try {
            Geofence saved = geofenceRepository.saveAndFlush(geofence);
            if (geometryChanged) {
                // Next GPS reading will establish a fresh inside/outside baseline silently.
                stateRepository.deleteAllByGeofenceId(saved.getId());
            }
            return GeofenceResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new GeofenceConflictException("A geofence named '" + normalizedName + "' already exists");
        }
    }

    @Transactional
    public GeofenceResponse updateStatus(Long id, GeofenceStatus status) {
        if (status == null) {
            throw new GeofenceValidationException("status", "Status is required");
        }
        Geofence geofence = geofenceRepository.findById(id)
                .orElseThrow(() -> new GeofenceNotFoundException(id));
        geofence.setStatus(status);
        Geofence saved = geofenceRepository.saveAndFlush(geofence);
        return GeofenceResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<GeofenceEventResponse> listEvents(
            Long geofenceId,
            Long vehicleId,
            GeofenceEventType eventType,
            Integer limit
    ) {
        int effectiveLimit = normalizeLimit(limit);
        return eventRepository.findRecentWithDetails(
                        geofenceId,
                        vehicleId,
                        eventType,
                        PageRequest.of(0, effectiveLimit)
                )
                .stream()
                .map(GeofenceEventResponse::from)
                .toList();
    }

    private String validateAndNormalizeName(String rawName) {
        String normalized = Geofence.normalizeName(rawName);
        if (normalized == null || normalized.isEmpty()) {
            throw new GeofenceValidationException("name", "Geofence name is required");
        }
        if (normalized.length() > 120) {
            throw new GeofenceValidationException("name", "Geofence name must be at most 120 characters");
        }
        return normalized;
    }

    private void validateGeometry(Double lat, Double lng, Double radiusMeters) {
        if (lat == null || !Double.isFinite(lat) || lat < -90.0 || lat > 90.0) {
            throw new GeofenceValidationException(
                    "centerLatitude",
                    "Center latitude must be a finite number between -90 and 90"
            );
        }
        if (lng == null || !Double.isFinite(lng) || lng < -180.0 || lng > 180.0) {
            throw new GeofenceValidationException(
                    "centerLongitude",
                    "Center longitude must be a finite number between -180 and 180"
            );
        }
        if (radiusMeters == null
                || !Double.isFinite(radiusMeters)
                || radiusMeters < GeofenceGeometry.MIN_RADIUS_METERS
                || radiusMeters > GeofenceGeometry.MAX_RADIUS_METERS) {
            throw new GeofenceValidationException(
                    "radiusMeters",
                    "Radius must be a finite number between 10 and 100000 metres"
            );
        }
    }

    private int normalizeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_EVENT_LIMIT;
        }
        if (limit < 1 || limit > MAX_EVENT_LIMIT) {
            throw new GeofenceValidationException(
                    "limit",
                    "Limit must be between 1 and " + MAX_EVENT_LIMIT
            );
        }
        return limit;
    }
}
