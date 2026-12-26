package com.fleetintelligence.geofence;

public class GeofenceValidationException extends RuntimeException {
    private final String field;

    public GeofenceValidationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
