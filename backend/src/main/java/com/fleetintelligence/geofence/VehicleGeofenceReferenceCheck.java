package com.fleetintelligence.geofence;

import com.fleetintelligence.vehicle.VehicleReferenceCheck;
import org.springframework.stereotype.Component;

@Component
public class VehicleGeofenceReferenceCheck implements VehicleReferenceCheck {

    private final GeofenceEventRepository eventRepository;
    private final GeofenceVehicleStateRepository stateRepository;

    public VehicleGeofenceReferenceCheck(
            GeofenceEventRepository eventRepository,
            GeofenceVehicleStateRepository stateRepository
    ) {
        this.eventRepository = eventRepository;
        this.stateRepository = stateRepository;
    }

    @Override
    public boolean isVehicleReferenced(Long vehicleId) {
        return eventRepository.existsByVehicleId(vehicleId)
                || stateRepository.existsByVehicleId(vehicleId);
    }
}
