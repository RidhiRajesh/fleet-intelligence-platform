package com.fleetintelligence.location;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record IngestLocationRequest(
        @NotNull(message = "Vehicle ID is required")
        Long vehicleId,

        @Size(max = 100, message = "Device identifier must not exceed 100 characters")
        String deviceIdentifier,

        @NotNull(message = "Latitude is required")
        @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
        @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
        Double latitude,

        @NotNull(message = "Longitude is required")
        @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
        @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
        Double longitude,

        @DecimalMin(value = "0.0", message = "Speed must be non-negative")
        Double speedKmh,

        @DecimalMin(value = "0.0", message = "Heading must be between 0 and 360")
        @DecimalMax(value = "360.0", message = "Heading must be between 0 and 360")
        Double headingDeg,

        @DecimalMin(value = "0.0", message = "Accuracy must be non-negative")
        Double accuracyMeters,

        @NotNull(message = "Recorded timestamp is required")
        Instant recordedAt,

        LocationSource source
) {
}
