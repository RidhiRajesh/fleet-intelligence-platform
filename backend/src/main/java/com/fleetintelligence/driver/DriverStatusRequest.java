package com.fleetintelligence.driver;

import jakarta.validation.constraints.NotNull;

public record DriverStatusRequest(
        @NotNull(message = "Status is required")
        DriverStatus status
) {
}
