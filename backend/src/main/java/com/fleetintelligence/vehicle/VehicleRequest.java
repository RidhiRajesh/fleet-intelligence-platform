package com.fleetintelligence.vehicle;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record VehicleRequest(
        @NotBlank(message = "Registration number is required")
        @Size(max = 50, message = "Registration number must not exceed 50 characters")
        String registrationNumber,

        @NotBlank(message = "Make is required")
        @Size(max = 100, message = "Make must not exceed 100 characters")
        String make,

        @NotBlank(message = "Model is required")
        @Size(max = 100, message = "Model must not exceed 100 characters")
        String model,

        @Min(value = 1900, message = "Manufacturing year must be 1900 or later")
        @Max(value = 2100, message = "Manufacturing year must be 2100 or earlier")
        Integer manufacturingYear,

        @NotBlank(message = "Vehicle type is required")
        @Size(max = 60, message = "Vehicle type must not exceed 60 characters")
        String vehicleType,

        @Size(max = 60, message = "Capacity must not exceed 60 characters")
        String capacity,

        @NotNull(message = "Status is required")
        VehicleStatus status
) {
}
