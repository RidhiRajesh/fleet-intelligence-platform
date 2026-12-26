package com.fleetintelligence.vehicle;

import java.time.Instant;

public record VehicleResponse(
        Long id,
        String registrationNumber,
        String make,
        String model,
        Integer manufacturingYear,
        String vehicleType,
        String capacity,
        VehicleStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static VehicleResponse from(Vehicle vehicle) {
        return new VehicleResponse(
                vehicle.getId(),
                vehicle.getRegistrationNumber(),
                vehicle.getMake(),
                vehicle.getModel(),
                vehicle.getManufacturingYear(),
                vehicle.getVehicleType(),
                vehicle.getCapacity(),
                vehicle.getStatus(),
                vehicle.getCreatedAt(),
                vehicle.getUpdatedAt()
        );
    }
}
