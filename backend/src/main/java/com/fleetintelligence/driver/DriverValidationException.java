package com.fleetintelligence.driver;

public class DriverValidationException extends RuntimeException {

    private final String field;

    public DriverValidationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
