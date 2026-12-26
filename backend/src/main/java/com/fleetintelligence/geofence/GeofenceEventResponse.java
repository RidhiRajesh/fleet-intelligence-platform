package com.fleetintelligence.geofence;

import java.time.Instant;

public record GeofenceEventResponse(
        Long id,
        Long geofenceId,
        String geofenceName,
        Long vehicleId,
        String vehicleRegistrationNumber,
        Long assignmentId,
        Long locationId,
        GeofenceEventType eventType,
        double latitude,
        double longitude,
        Instant recordedAt,
        Instant createdAt
) {
    public static GeofenceEventResponse from(GeofenceEvent event) {
        return new GeofenceEventResponse(
                event.getId(),
                event.getGeofence().getId(),
                event.getGeofence().getName(),
                event.getVehicle().getId(),
                event.getVehicle().getRegistrationNumber(),
                event.getAssignment().getId(),
                event.getLocation().getId(),
                event.getEventType(),
                event.getLocation().getLatitude(),
                event.getLocation().getLongitude(),
                event.getRecordedAt(),
                event.getCreatedAt()
        );
    }
}
