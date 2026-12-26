package com.fleetintelligence.location;

public class LocationValidationException extends RuntimeException {

    private final String field;

    public LocationValidationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
