package com.fleetintelligence.assignment;

import com.fleetintelligence.vehicle.VehicleReferenceCheck;
import org.springframework.stereotype.Component;

/**
 * Prevents deletion of any vehicle that has active or historical driver assignments.
 */
@Component
public class VehicleAssignmentReferenceCheck implements VehicleReferenceCheck {

    private final AssignmentRepository assignmentRepository;

    public VehicleAssignmentReferenceCheck(AssignmentRepository assignmentRepository) {
        this.assignmentRepository = assignmentRepository;
    }

    @Override
    public boolean isVehicleReferenced(Long vehicleId) {
        return assignmentRepository.existsByVehicleId(vehicleId);
    }
}
