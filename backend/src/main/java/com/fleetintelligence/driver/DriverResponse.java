package com.fleetintelligence.driver;

import java.time.Instant;
import java.time.LocalDate;

public record DriverResponse(
        Long id,
        Long userId,
        String email,
        boolean accountEnabled,
        String fullName,
        String phoneNumber,
        String licenseNumber,
        LocalDate licenseExpiryDate,
        DriverStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static DriverResponse from(Driver driver) {
        return new DriverResponse(
                driver.getId(),
                driver.getUser().getId(),
                driver.getUser().getEmail(),
                driver.getUser().isEnabled(),
                driver.getFullName(),
                driver.getPhoneNumber(),
                driver.getLicenseNumber(),
                driver.getLicenseExpiryDate(),
                driver.getStatus(),
                driver.getCreatedAt(),
                driver.getUpdatedAt()
        );
    }
}
