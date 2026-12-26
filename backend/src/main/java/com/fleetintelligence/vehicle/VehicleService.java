package com.fleetintelligence.vehicle;

import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.auth.DatabaseUserDetailsService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class VehicleService {

    private final VehicleRepository vehicleRepository;
    private final AssignmentRepository assignmentRepository;
    private final List<VehicleReferenceCheck> referenceChecks;

    public VehicleService(
            VehicleRepository vehicleRepository,
            AssignmentRepository assignmentRepository,
            List<VehicleReferenceCheck> referenceChecks
    ) {
        this.vehicleRepository = vehicleRepository;
        this.assignmentRepository = assignmentRepository;
        this.referenceChecks = referenceChecks;
    }

    @Transactional(readOnly = true)
    public List<VehicleResponse> listVehicles(Authentication authentication) {
        if (hasOnlyDriverAccess(authentication)) {
            Long currentUserId = extractUserId(authentication);
            return assignmentRepository.findActiveByDriverUserId(currentUserId)
                    .map(assignment -> List.of(VehicleResponse.from(assignment.getVehicle())))
                    .orElseGet(List::of);
        }
        return vehicleRepository.findAllByOrderByCreatedAtDescIdDesc()
                .stream()
                .map(VehicleResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public VehicleResponse getVehicle(Long id, Authentication authentication) {
        if (hasOnlyDriverAccess(authentication)) {
            Long currentUserId = extractUserId(authentication);
            Vehicle assignedVehicle = assignmentRepository.findActiveByDriverUserId(currentUserId)
                    .map(Assignment::getVehicle)
                    .orElse(null);
            if (assignedVehicle == null || !assignedVehicle.getId().equals(id)) {
                throw new AccessDeniedException("Drivers may only access their assigned vehicle");
            }
            return VehicleResponse.from(assignedVehicle);
        }
        Vehicle vehicle = vehicleRepository.findById(id)
                .orElseThrow(() -> new VehicleNotFoundException(id));
        return VehicleResponse.from(vehicle);
    }

    @Transactional
    public VehicleResponse createVehicle(VehicleRequest request) {
        String normalizedRegistration = Vehicle.normalizeRegistrationNumber(request.registrationNumber());
        if (vehicleRepository.existsByRegistrationNumberIgnoreCase(normalizedRegistration)) {
            throw new VehicleConflictException(
                    "A vehicle with registration number '" + normalizedRegistration + "' already exists"
            );
        }

        Vehicle vehicle = new Vehicle(
                normalizedRegistration,
                request.make(),
                request.model(),
                request.manufacturingYear(),
                request.vehicleType(),
                request.capacity(),
                request.status()
        );

        try {
            Vehicle saved = vehicleRepository.saveAndFlush(vehicle);
            return VehicleResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new VehicleConflictException(
                    "A vehicle with registration number '" + normalizedRegistration + "' already exists"
            );
        }
    }

    @Transactional
    public VehicleResponse updateVehicle(Long id, VehicleRequest request) {
        Vehicle vehicle = vehicleRepository.findById(id)
                .orElseThrow(() -> new VehicleNotFoundException(id));

        String normalizedRegistration = Vehicle.normalizeRegistrationNumber(request.registrationNumber());
        if (vehicleRepository.existsByRegistrationNumberIgnoreCaseAndIdNot(normalizedRegistration, id)) {
            throw new VehicleConflictException(
                    "A vehicle with registration number '" + normalizedRegistration + "' already exists"
            );
        }

        vehicle.update(
                normalizedRegistration,
                request.make(),
                request.model(),
                request.manufacturingYear(),
                request.vehicleType(),
                request.capacity(),
                request.status()
        );

        try {
            Vehicle saved = vehicleRepository.saveAndFlush(vehicle);
            return VehicleResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new VehicleConflictException(
                    "A vehicle with registration number '" + normalizedRegistration + "' already exists"
            );
        }
    }

    @Transactional
    public void deleteVehicle(Long id) {
        Vehicle vehicle = vehicleRepository.findById(id)
                .orElseThrow(() -> new VehicleNotFoundException(id));

        boolean referenced = referenceChecks.stream().anyMatch(check -> check.isVehicleReferenced(id));
        if (referenced) {
            throw new VehicleConflictException(
                    "Vehicle '" + vehicle.getRegistrationNumber()
                            + "' is referenced by existing operational records and cannot be deleted"
            );
        }

        try {
            vehicleRepository.delete(vehicle);
            vehicleRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new VehicleConflictException(
                    "Vehicle '" + vehicle.getRegistrationNumber()
                            + "' is referenced by existing operational records and cannot be deleted"
            );
        }
    }

    private boolean hasOnlyDriverAccess(Authentication authentication) {
        if (authentication == null) {
            return true;
        }
        boolean isManagerOrViewer = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority -> "ROLE_MANAGER".equals(authority) || "ROLE_VIEWER".equals(authority));
        return !isManagerOrViewer;
    }

    private Long extractUserId(Authentication authentication) {
        if (authentication == null
                || !(authentication.getPrincipal() instanceof DatabaseUserDetailsService.FleetUserPrincipal principal)) {
            throw new AccessDeniedException("Authentication required");
        }
        return principal.getId();
    }
}
