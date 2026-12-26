package com.fleetintelligence.alert;

public class AlertValidationException extends RuntimeException {
    private final String field;

    public AlertValidationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
