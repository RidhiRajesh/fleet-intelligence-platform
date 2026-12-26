package com.fleetintelligence.geofence;

import com.fleetintelligence.alert.AlertService;
import com.fleetintelligence.location.VehicleLocation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Evaluates active circular geofences for each newly ingested GPS location
 * inside the caller's database transaction.
 *
 * Rules:
 * - First reading for a (geofence, vehicle) pair establishes baseline silently (no event).
 * - Outside -> Inside generates ENTER; Inside -> Outside generates EXIT.
 * - Repeated readings on the same side generate no duplicate events.
 * - Out-of-order older readings (recordedAt <= lastRecordedAt with equal or earlier id)
 *   do not modify the latest state or generate events.
 * - Inactive geofences are skipped and generate no events.
 */
@Service
public class GeofenceEventEvaluator {

    private final GeofenceRepository geofenceRepository;
    private final GeofenceVehicleStateRepository stateRepository;
    private final GeofenceEventRepository eventRepository;
    private final AlertService alertService;

    public GeofenceEventEvaluator(
            GeofenceRepository geofenceRepository,
            GeofenceVehicleStateRepository stateRepository,
            GeofenceEventRepository eventRepository,
            AlertService alertService
    ) {
        this.geofenceRepository = geofenceRepository;
        this.stateRepository = stateRepository;
        this.eventRepository = eventRepository;
        this.alertService = alertService;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void evaluate(VehicleLocation location) {
        List<Geofence> activeGeofences = geofenceRepository.findAllByStatusOrderByIdAsc(GeofenceStatus.ACTIVE);
        if (activeGeofences.isEmpty()) {
            return;
        }

        Long vehicleId = location.getVehicle().getId();

        for (Geofence geofence : activeGeofences) {
            boolean nowInside = GeofenceGeometry.containsPoint(
                    geofence.getCenterLatitude(),
                    geofence.getCenterLongitude(),
                    geofence.getRadiusMeters(),
                    location.getLatitude(),
                    location.getLongitude()
            );

            Optional<GeofenceVehicleState> existingOpt =
                    stateRepository.findByGeofenceIdAndVehicleIdForUpdate(geofence.getId(), vehicleId);

            if (existingOpt.isEmpty()) {
                int inserted = stateRepository.insertBaselineIfAbsent(
                        geofence.getId(),
                        vehicleId,
                        nowInside,
                        location.getRecordedAt(),
                        location.getId()
                );
                if (inserted > 0) {
                    // First reading for this (geofence, vehicle) pair established baseline silently.
                    continue;
                }
                // Another concurrent transaction inserted the baseline first; lock and re-read it.
                existingOpt = stateRepository.findByGeofenceIdAndVehicleIdForUpdate(geofence.getId(), vehicleId);
                if (existingOpt.isEmpty()) {
                    // State was removed concurrently (e.g. geometry reset); skip without emitting a spurious event.
                    continue;
                }
            }

            GeofenceVehicleState state = existingOpt.get();
            if (isStaleReading(location, state)) {
                continue;
            }

            boolean wasInside = state.isInside();
            state.updateState(nowInside, location);
            stateRepository.save(state);

            if (!wasInside && nowInside) {
                GeofenceEvent savedEvent = eventRepository.saveAndFlush(new GeofenceEvent(
                        geofence,
                        location.getVehicle(),
                        location.getAssignment(),
                        location,
                        GeofenceEventType.ENTER
                ));
                alertService.createFromGeofenceEvent(savedEvent);
            } else if (wasInside && !nowInside) {
                GeofenceEvent savedEvent = eventRepository.saveAndFlush(new GeofenceEvent(
                        geofence,
                        location.getVehicle(),
                        location.getAssignment(),
                        location,
                        GeofenceEventType.EXIT
                ));
                alertService.createFromGeofenceEvent(savedEvent);
            }
        }
    }

    private boolean isStaleReading(VehicleLocation location, GeofenceVehicleState state) {
        int cmp = location.getRecordedAt().compareTo(state.getLastRecordedAt());
        if (cmp < 0) {
            return true;
        }
        return cmp == 0 && location.getId() <= state.getLastLocation().getId();
    }
}
