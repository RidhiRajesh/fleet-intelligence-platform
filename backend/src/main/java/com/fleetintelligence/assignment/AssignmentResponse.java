package com.fleetintelligence.assignment;

import com.fleetintelligence.driver.DriverStatus;
import com.fleetintelligence.vehicle.VehicleStatus;

import java.time.Instant;

public record AssignmentResponse(
        Long id,
        Long driverId,
        String driverName,
        String driverEmail,
        String driverLicenseNumber,
        DriverStatus driverStatus,
        Long vehicleId,
        String vehicleRegistrationNumber,
        String vehicleMake,
        String vehicleModel,
        String vehicleType,
        VehicleStatus vehicleStatus,
        Instant assignedAt,
        Instant endedAt,
        AssignmentStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static AssignmentResponse from(Assignment assignment) {
        return new AssignmentResponse(
                assignment.getId(),
                assignment.getDriver().getId(),
                assignment.getDriver().getFullName(),
                assignment.getDriver().getUser().getEmail(),
                assignment.getDriver().getLicenseNumber(),
                assignment.getDriver().getStatus(),
                assignment.getVehicle().getId(),
                assignment.getVehicle().getRegistrationNumber(),
                assignment.getVehicle().getMake(),
                assignment.getVehicle().getModel(),
                assignment.getVehicle().getVehicleType(),
                assignment.getVehicle().getStatus(),
                assignment.getAssignedAt(),
                assignment.getEndedAt(),
                assignment.getStatus(),
                assignment.getCreatedAt(),
                assignment.getUpdatedAt()
        );
    }
}
