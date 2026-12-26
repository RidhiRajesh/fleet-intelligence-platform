package com.fleetintelligence.trip;

import com.fleetintelligence.location.LocationSource;
import com.fleetintelligence.location.VehicleLocation;

import java.time.Instant;

public record TripPointResponse(
        Long id,
        double latitude,
        double longitude,
        Double speedKmh,
        Double headingDeg,
        Double accuracyMeters,
        Instant recordedAt,
        LocationSource source
) {
    public static TripPointResponse from(VehicleLocation location) {
        return new TripPointResponse(
                location.getId(),
                location.getLatitude(),
                location.getLongitude(),
                location.getSpeedKmh(),
                location.getHeadingDeg(),
                location.getAccuracyMeters(),
                location.getRecordedAt(),
                location.getSource()
        );
    }
}
