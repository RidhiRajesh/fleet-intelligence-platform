package com.fleetintelligence.alert;

import com.fleetintelligence.vehicle.VehicleReferenceCheck;
import org.springframework.stereotype.Component;

@Component
public class VehicleAlertReferenceCheck implements VehicleReferenceCheck {

    private final AlertRepository alertRepository;

    public VehicleAlertReferenceCheck(AlertRepository alertRepository) {
        this.alertRepository = alertRepository;
    }

    @Override
    public boolean isVehicleReferenced(Long vehicleId) {
        return alertRepository.existsByVehicleId(vehicleId);
    }
}
