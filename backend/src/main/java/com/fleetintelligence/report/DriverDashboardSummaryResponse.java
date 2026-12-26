package com.fleetintelligence.report;

public record DriverDashboardSummaryResponse(
        FleetDashboardSummaryResponse.AssignedVehicleSummary assignedVehicle,
        int activeAssignmentCount,
        long activeTrips,
        long completedTrips,
        double totalDistanceKm,
        long unreadAlerts
) {
}
