package com.fleetintelligence.location;

import com.fleetintelligence.vehicle.VehicleReferenceCheck;
import org.springframework.stereotype.Component;

/**
 * Prevents deletion of any vehicle that has recorded GPS location history.
 */
@Component
public class VehicleLocationReferenceCheck implements VehicleReferenceCheck {

    private final VehicleLocationRepository locationRepository;

    public VehicleLocationReferenceCheck(VehicleLocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    @Override
    public boolean isVehicleReferenced(Long vehicleId) {
        return locationRepository.existsByVehicleId(vehicleId);
    }
}
