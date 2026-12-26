package com.fleetintelligence.geofence;

public class GeofenceNotFoundException extends RuntimeException {
    public GeofenceNotFoundException(Long id) {
        super("Geofence not found with id: " + id);
    }
}
