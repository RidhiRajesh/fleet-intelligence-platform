package com.fleetintelligence.tracking;

import jakarta.validation.constraints.NotNull;

public record TrackingDeviceStatusRequest(
        @NotNull(message = "Status is required")
        TrackingDeviceStatus status
) {
}
