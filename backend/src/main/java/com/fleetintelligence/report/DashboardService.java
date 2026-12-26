package com.fleetintelligence.report;

import com.fleetintelligence.alert.AlertService;
import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.assignment.AssignmentStatus;
import com.fleetintelligence.auth.DatabaseUserDetailsService;
import com.fleetintelligence.driver.DriverRepository;
import com.fleetintelligence.driver.DriverStatus;
import com.fleetintelligence.geofence.GeofenceEventRepository;
import com.fleetintelligence.location.VehicleLocationRepository;
import com.fleetintelligence.trip.TripDetectionService;
import com.fleetintelligence.trip.TripResponse;
import com.fleetintelligence.trip.TripStatus;
import com.fleetintelligence.vehicle.VehicleRepository;
import com.fleetintelligence.vehicle.VehicleStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class DashboardService {

    private final VehicleRepository vehicleRepository;
    private final DriverRepository driverRepository;
    private final AssignmentRepository assignmentRepository;
    private final VehicleLocationRepository locationRepository;
    private final GeofenceEventRepository geofenceEventRepository;
    private final TripDetectionService tripDetectionService;
    private final AlertService alertService;

    public DashboardService(
            VehicleRepository vehicleRepository,
            DriverRepository driverRepository,
            AssignmentRepository assignmentRepository,
            VehicleLocationRepository locationRepository,
            GeofenceEventRepository geofenceEventRepository,
            TripDetectionService tripDetectionService,
            AlertService alertService
    ) {
        this.vehicleRepository = vehicleRepository;
        this.driverRepository = driverRepository;
        this.assignmentRepository = assignmentRepository;
        this.locationRepository = locationRepository;
        this.geofenceEventRepository = geofenceEventRepository;
        this.tripDetectionService = tripDetectionService;
        this.alertService = alertService;
    }

    @Transactional(readOnly = true)
    public Object getSummary(Authentication authentication) {
        if (isFleetWideRole(authentication)) {
            return buildFleetSummary(authentication);
        }
        return buildDriverSummary(authentication);
    }

    private FleetDashboardSummaryResponse buildFleetSummary(Authentication authentication) {
        long activeVehicles = vehicleRepository.countByStatus(VehicleStatus.ACTIVE);
        long maintenanceVehicles = vehicleRepository.countByStatus(VehicleStatus.MAINTENANCE);
        long inactiveVehicles = vehicleRepository.countByStatus(VehicleStatus.INACTIVE);
        long totalVehicles = activeVehicles + maintenanceVehicles + inactiveVehicles;

        long totalDrivers = driverRepository.count();
        long activeDrivers = driverRepository.countByStatus(DriverStatus.ACTIVE);
        long activeAssignments = assignmentRepository.countByStatus(AssignmentStatus.ACTIVE);

        List<TripResponse> allTrips = tripDetectionService.listTrips(null, null, null, authentication);
        long activeTrips = allTrips.stream()
                .filter(trip -> trip.status() == TripStatus.IN_PROGRESS)
                .count();

        Instant now = Instant.now();
        Instant freshSince = now.minus(TripDetectionService.GAP_THRESHOLD);
        Instant last24h = now.minus(Duration.ofHours(24));

        long recentGpsVehicles = locationRepository.countDistinctVehiclesSince(freshSince);
        long totalLocationsLast24h = locationRepository.countByRecordedAtGreaterThanEqual(last24h);
        long recentGeofenceEvents24h = geofenceEventRepository.countByRecordedAtGreaterThanEqual(last24h);
        long unreadAlerts = alertService.getUnreadCount(authentication).unreadCount();

        return new FleetDashboardSummaryResponse(
                totalVehicles,
                activeVehicles,
                maintenanceVehicles,
                inactiveVehicles,
                totalDrivers,
                activeDrivers,
                activeAssignments,
                activeTrips,
                recentGpsVehicles,
                totalLocationsLast24h,
                recentGeofenceEvents24h,
                unreadAlerts
        );
    }

    private DriverDashboardSummaryResponse buildDriverSummary(Authentication authentication) {
        Long currentUserId = extractUserId(authentication);
        Optional<Assignment> activeAssignmentOpt = assignmentRepository.findActiveByDriverUserId(currentUserId);

        FleetDashboardSummaryResponse.AssignedVehicleSummary assignedVehicle = activeAssignmentOpt
                .map(a -> new FleetDashboardSummaryResponse.AssignedVehicleSummary(
                        a.getVehicle().getRegistrationNumber(),
                        a.getVehicle().getStatus()
                ))
                .orElse(null);

        int activeAssignmentCount = activeAssignmentOpt.isPresent() ? 1 : 0;

        List<TripResponse> ownTrips = tripDetectionService.listTrips(null, null, null, authentication);
        long activeTrips = ownTrips.stream()
                .filter(trip -> trip.status() == TripStatus.IN_PROGRESS)
                .count();
        long completedTrips = ownTrips.stream()
                .filter(trip -> trip.status() == TripStatus.COMPLETED)
                .count();
        double totalDistanceKm = roundDistance(ownTrips.stream()
                .mapToDouble(TripResponse::distanceKm)
                .sum());

        long unreadAlerts = alertService.getUnreadCount(authentication).unreadCount();

        return new DriverDashboardSummaryResponse(
                assignedVehicle,
                activeAssignmentCount,
                activeTrips,
                completedTrips,
                totalDistanceKm,
                unreadAlerts
        );
    }

    private double roundDistance(double km) {
        return Math.round(km * 1000.0) / 1000.0;
    }

    private boolean isFleetWideRole(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> "ROLE_MANAGER".equals(role) || "ROLE_VIEWER".equals(role));
    }

    private Long extractUserId(Authentication authentication) {
        if (authentication == null
                || !(authentication.getPrincipal() instanceof DatabaseUserDetailsService.FleetUserPrincipal principal)) {
            throw new AccessDeniedException("Authentication required");
        }
        return principal.getId();
    }
}
