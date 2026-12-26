package com.fleetintelligence.location;

import java.time.Instant;

public record VehicleLocationResponse(
        Long id,
        Long vehicleId,
        String vehicleRegistrationNumber,
        Long deviceId,
        String deviceIdentifier,
        Long assignmentId,
        double latitude,
        double longitude,
        Double speedKmh,
        Double headingDeg,
        Double accuracyMeters,
        Instant recordedAt,
        Instant ingestedAt,
        LocationSource source
) {
    public static VehicleLocationResponse from(VehicleLocation location) {
        return new VehicleLocationResponse(
                location.getId(),
                location.getVehicle().getId(),
                location.getVehicle().getRegistrationNumber(),
                location.getDevice() != null ? location.getDevice().getId() : null,
                location.getDevice() != null ? location.getDevice().getDeviceIdentifier() : null,
                location.getAssignment().getId(),
                location.getLatitude(),
                location.getLongitude(),
                location.getSpeedKmh(),
                location.getHeadingDeg(),
                location.getAccuracyMeters(),
                location.getRecordedAt(),
                location.getIngestedAt(),
                location.getSource()
        );
    }
}
