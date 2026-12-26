package com.fleetintelligence.assignment;

import com.fleetintelligence.auth.DatabaseUserDetailsService;
import com.fleetintelligence.driver.Driver;
import com.fleetintelligence.driver.DriverRepository;
import com.fleetintelligence.driver.DriverStatus;
import com.fleetintelligence.user.UserRole;
import com.fleetintelligence.vehicle.Vehicle;
import com.fleetintelligence.vehicle.VehicleNotFoundException;
import com.fleetintelligence.vehicle.VehicleRepository;
import com.fleetintelligence.vehicle.VehicleStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class AssignmentService {

    private final AssignmentRepository assignmentRepository;
    private final DriverRepository driverRepository;
    private final VehicleRepository vehicleRepository;

    public AssignmentService(
            AssignmentRepository assignmentRepository,
            DriverRepository driverRepository,
            VehicleRepository vehicleRepository
    ) {
        this.assignmentRepository = assignmentRepository;
        this.driverRepository = driverRepository;
        this.vehicleRepository = vehicleRepository;
    }

    @Transactional(readOnly = true)
    public List<AssignmentResponse> listAssignments(AssignmentStatus status, Authentication authentication) {
        List<Assignment> assignments;
        if (hasRole(authentication, "ROLE_MANAGER") || hasRole(authentication, "ROLE_VIEWER")) {
            assignments = status != null
                    ? assignmentRepository.findAllByStatusWithDetails(status)
                    : assignmentRepository.findAllWithDetails();
        } else {
            Long currentUserId = extractUserId(authentication);
            assignments = status != null
                    ? assignmentRepository.findByDriverUserIdAndStatusWithDetails(currentUserId, status)
                    : assignmentRepository.findByDriverUserIdWithDetails(currentUserId);
        }
        return assignments.stream().map(AssignmentResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public AssignmentResponse getAssignment(Long id, Authentication authentication) {
        Assignment assignment = assignmentRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new AssignmentNotFoundException("Assignment not found with id: " + id));

        if (!hasRole(authentication, "ROLE_MANAGER") && !hasRole(authentication, "ROLE_VIEWER")) {
            Long currentUserId = extractUserId(authentication);
            if (!assignment.getDriver().getUser().getId().equals(currentUserId)) {
                throw new AccessDeniedException("Drivers may only view their own assignments");
            }
        }
        return AssignmentResponse.from(assignment);
    }

    @Transactional(readOnly = true)
    public Optional<AssignmentResponse> getCurrentDriverAssignment(Authentication authentication) {
        Long currentUserId = extractUserId(authentication);
        return assignmentRepository.findActiveByDriverUserId(currentUserId)
                .map(AssignmentResponse::from);
    }

    @Transactional(readOnly = true)
    public List<AssignmentResponse> getVehicleAssignmentHistory(Long vehicleId) {
        if (!vehicleRepository.existsById(vehicleId)) {
            throw new VehicleNotFoundException(vehicleId);
        }
        return assignmentRepository.findHistoryByVehicleId(vehicleId)
                .stream()
                .map(AssignmentResponse::from)
                .toList();
    }

    @Transactional
    public AssignmentResponse createAssignment(CreateAssignmentRequest request) {
        Driver driver = driverRepository.findByIdWithUser(request.driverId())
                .orElseThrow(() -> new AssignmentNotFoundException("Driver not found with id: " + request.driverId()));
        Vehicle vehicle = vehicleRepository.findById(request.vehicleId())
                .orElseThrow(() -> new AssignmentNotFoundException("Vehicle not found with id: " + request.vehicleId()));

        if (driver.getUser().getRole() != UserRole.DRIVER) {
            throw new AssignmentConflictException("Linked account must have the DRIVER role");
        }
        if (driver.getStatus() != DriverStatus.ACTIVE) {
            throw new AssignmentConflictException("Only ACTIVE drivers can be assigned to a vehicle");
        }
        if (vehicle.getStatus() != VehicleStatus.ACTIVE) {
            throw new AssignmentConflictException("Only ACTIVE vehicles can be assigned to a driver");
        }
        if (assignmentRepository.existsByDriverIdAndStatus(driver.getId(), AssignmentStatus.ACTIVE)) {
            throw new AssignmentConflictException(
                    "Driver '" + driver.getFullName() + "' already has an active vehicle assignment"
            );
        }
        if (assignmentRepository.existsByVehicleIdAndStatus(vehicle.getId(), AssignmentStatus.ACTIVE)) {
            throw new AssignmentConflictException(
                    "Vehicle '" + vehicle.getRegistrationNumber() + "' already has an active driver assignment"
            );
        }

        Assignment assignment = new Assignment(driver, vehicle, Instant.now());
        try {
            Assignment saved = assignmentRepository.saveAndFlush(assignment);
            return AssignmentResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new AssignmentConflictException(
                    "The selected driver or vehicle already has an active assignment"
            );
        }
    }

    @Transactional
    public AssignmentResponse endAssignment(Long id) {
        // Acquire row lock on the assignment to serialize with concurrent location ingestion.
        Assignment assignment = assignmentRepository.findByIdWithDetailsForUpdate(id)
                .orElseThrow(() -> new AssignmentNotFoundException("Assignment not found with id: " + id));

        if (assignment.getStatus() == AssignmentStatus.ENDED) {
            throw new AssignmentConflictException("Assignment is already ended");
        }

        assignment.end(Instant.now());
        Assignment saved = assignmentRepository.saveAndFlush(assignment);
        return AssignmentResponse.from(saved);
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role::equals);
    }

    private Long extractUserId(Authentication authentication) {
        if (authentication == null
                || !(authentication.getPrincipal() instanceof DatabaseUserDetailsService.FleetUserPrincipal principal)) {
            throw new AccessDeniedException("Authentication required");
        }
        return principal.getId();
    }
}
