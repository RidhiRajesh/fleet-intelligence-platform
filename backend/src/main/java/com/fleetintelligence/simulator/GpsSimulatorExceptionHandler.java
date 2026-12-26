package com.fleetintelligence.simulator;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice(assignableTypes = GpsSimulatorController.class)
public class GpsSimulatorExceptionHandler {

    @ExceptionHandler(SimulatorDisabledException.class)
    public ResponseEntity<Map<String, String>> handleDisabled(SimulatorDisabledException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", ex.getMessage()));
    }
}
