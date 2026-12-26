package com.fleetintelligence.tracking;

import com.fleetintelligence.vehicle.VehicleReferenceCheck;
import org.springframework.stereotype.Component;

/**
 * Prevents deletion of any vehicle that has a tracking device attached.
 */
@Component
public class VehicleTrackingDeviceReferenceCheck implements VehicleReferenceCheck {

    private final TrackingDeviceRepository trackingDeviceRepository;

    public VehicleTrackingDeviceReferenceCheck(TrackingDeviceRepository trackingDeviceRepository) {
        this.trackingDeviceRepository = trackingDeviceRepository;
    }

    @Override
    public boolean isVehicleReferenced(Long vehicleId) {
        return trackingDeviceRepository.existsByVehicleId(vehicleId);
    }
}
