package com.fleetintelligence.geofence;

import java.time.Instant;

public record GeofenceResponse(
        Long id,
        String name,
        String description,
        GeofenceType geofenceType,
        double centerLatitude,
        double centerLongitude,
        double radiusMeters,
        GeofenceStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static GeofenceResponse from(Geofence geofence) {
        return new GeofenceResponse(
                geofence.getId(),
                geofence.getName(),
                geofence.getDescription(),
                geofence.getGeofenceType(),
                geofence.getCenterLatitude(),
                geofence.getCenterLongitude(),
                geofence.getRadiusMeters(),
                geofence.getStatus(),
                geofence.getCreatedAt(),
                geofence.getUpdatedAt()
        );
    }
}
