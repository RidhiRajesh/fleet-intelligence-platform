package com.fleetintelligence.geofence;

import jakarta.validation.constraints.NotNull;

public record GeofenceStatusRequest(
        @NotNull(message = "Status is required")
        GeofenceStatus status
) {
}
