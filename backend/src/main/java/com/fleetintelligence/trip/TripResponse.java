package com.fleetintelligence.trip;

import java.time.Instant;

public record TripResponse(
        String tripId,
        Long vehicleId,
        String vehicleRegistrationNumber,
        Long driverId,
        String driverName,
        Long assignmentId,
        Instant startTime,
        Instant endTime,
        long durationSeconds,
        double startLatitude,
        double startLongitude,
        double endLatitude,
        double endLongitude,
        double distanceKm,
        int pointCount,
        TripStatus status
) {
}
