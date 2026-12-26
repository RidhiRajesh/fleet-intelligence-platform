package com.fleetintelligence.geofence;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record GeofenceRequest(
        @NotBlank(message = "Geofence name is required")
        @Size(max = 120, message = "Geofence name must be at most 120 characters")
        String name,

        @Size(max = 500, message = "Description must be at most 500 characters")
        String description,

        @NotNull(message = "Center latitude is required")
        Double centerLatitude,

        @NotNull(message = "Center longitude is required")
        Double centerLongitude,

        @NotNull(message = "Radius in metres is required")
        Double radiusMeters
) {
}
