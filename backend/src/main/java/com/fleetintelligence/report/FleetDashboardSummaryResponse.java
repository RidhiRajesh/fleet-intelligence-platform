package com.fleetintelligence.report;

import com.fleetintelligence.vehicle.VehicleStatus;

public record FleetDashboardSummaryResponse(
        long totalVehicles,
        long activeVehicles,
        long maintenanceVehicles,
        long inactiveVehicles,
        long totalDrivers,
        long activeDrivers,
        long activeAssignments,
        long activeTrips,
        long recentGpsVehicles,
        long totalLocationsLast24h,
        long recentGeofenceEvents24h,
        long unreadAlerts
) {
    public record AssignedVehicleSummary(String registrationNumber, VehicleStatus status) {
    }
}
