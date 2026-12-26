package com.fleetintelligence.tracking;

import java.time.Instant;

public record TrackingDeviceResponse(
        Long id,
        String deviceIdentifier,
        Long vehicleId,
        String vehicleRegistrationNumber,
        TrackingDeviceStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static TrackingDeviceResponse from(TrackingDevice device) {
        return new TrackingDeviceResponse(
                device.getId(),
                device.getDeviceIdentifier(),
                device.getVehicle() != null ? device.getVehicle().getId() : null,
                device.getVehicle() != null ? device.getVehicle().getRegistrationNumber() : null,
                device.getStatus(),
                device.getCreatedAt(),
                device.getUpdatedAt()
        );
    }
}
