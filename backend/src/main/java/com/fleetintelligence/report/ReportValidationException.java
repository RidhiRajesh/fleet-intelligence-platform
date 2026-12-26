package com.fleetintelligence.report;

public class ReportValidationException extends RuntimeException {
    private final String field;

    public ReportValidationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
