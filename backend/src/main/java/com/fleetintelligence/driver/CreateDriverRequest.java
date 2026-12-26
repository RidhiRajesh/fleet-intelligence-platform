package com.fleetintelligence.driver;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateDriverRequest(
        @NotBlank(message = "Full name is required")
        @Size(max = 120, message = "Full name must not exceed 120 characters")
        String fullName,

        @NotBlank(message = "Phone number is required")
        @Size(max = 30, message = "Phone number must not exceed 30 characters")
        String phoneNumber,

        @NotBlank(message = "License number is required")
        @Size(max = 50, message = "License number must not exceed 50 characters")
        String licenseNumber,

        @NotNull(message = "License expiry date is required")
        LocalDate licenseExpiryDate,

        @NotNull(message = "Status is required")
        DriverStatus status,

        @NotBlank(message = "Account email is required")
        @Email(message = "Account email must be a valid email address")
        @Size(max = 255, message = "Account email must not exceed 255 characters")
        String email,

        @NotBlank(message = "Initial password is required")
        String password
) {
    @Override
    public String toString() {
        return "CreateDriverRequest{fullName='" + fullName + "', email='" + email + "', password='[PROTECTED]'}";
    }
}
