package com.fleetintelligence.assignment;

import jakarta.validation.constraints.NotNull;

public record CreateAssignmentRequest(
        @NotNull(message = "Driver ID is required")
        Long driverId,

        @NotNull(message = "Vehicle ID is required")
        Long vehicleId
) {
}
