package com.fleetintelligence.vehicle;

/**
 * Extension hook for future modules (e.g. driver assignments, trips, telemetry)
 * to block destructive deletion when a vehicle is referenced by historical or active records.
 */
public interface VehicleReferenceCheck {

    boolean isVehicleReferenced(Long vehicleId);
}
