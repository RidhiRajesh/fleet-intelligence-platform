package com.fleetintelligence.tracking;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateTrackingDeviceRequest(
        @NotBlank(message = "Device identifier is required")
        @Size(max = 100, message = "Device identifier must not exceed 100 characters")
        String deviceIdentifier,

        Long vehicleId,

        @NotNull(message = "Status is required")
        TrackingDeviceStatus status
) {
}
