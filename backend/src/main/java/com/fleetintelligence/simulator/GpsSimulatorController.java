package com.fleetintelligence.simulator;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/simulator")
public class GpsSimulatorController {

    private final GpsSimulatorService simulatorService;

    public GpsSimulatorController(GpsSimulatorService simulatorService) {
        this.simulatorService = simulatorService;
    }

    @PostMapping("/start")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<SimulatorStatusResponse> start() {
        return ResponseEntity.ok(simulatorService.start());
    }

    @PostMapping("/stop")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<SimulatorStatusResponse> stop() {
        return ResponseEntity.ok(simulatorService.stop());
    }

    @GetMapping("/status")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<SimulatorStatusResponse> status() {
        return ResponseEntity.ok(simulatorService.getStatus());
    }
}
