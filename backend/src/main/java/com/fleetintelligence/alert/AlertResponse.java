package com.fleetintelligence.alert;

import java.time.Instant;

public record AlertResponse(
        Long id,
        AlertType alertType,
        AlertSeverity severity,
        String message,
        Long vehicleId,
        String vehicleRegistrationNumber,
        Long assignmentId,
        Long locationId,
        Long geofenceId,
        String geofenceName,
        Long geofenceEventId,
        double latitude,
        double longitude,
        Instant recordedAt,
        Instant createdAt,
        boolean read
) {
    public static AlertResponse from(Alert alert, boolean read) {
        return new AlertResponse(
                alert.getId(),
                alert.getAlertType(),
                alert.getSeverity(),
                alert.getMessage(),
                alert.getVehicle().getId(),
                alert.getVehicle().getRegistrationNumber(),
                alert.getAssignment().getId(),
                alert.getLocation().getId(),
                alert.getGeofence().getId(),
                alert.getGeofence().getName(),
                alert.getGeofenceEvent().getId(),
                alert.getLocation().getLatitude(),
                alert.getLocation().getLongitude(),
                alert.getRecordedAt(),
                alert.getCreatedAt(),
                read
        );
    }
}
