package com.fleetintelligence.location;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
public class LocationController {

    private final LocationIngestionService locationService;

    public LocationController(LocationIngestionService locationService) {
        this.locationService = locationService;
    }

    @PostMapping("/api/locations/ingest")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<VehicleLocationResponse> ingest(@Valid @RequestBody IngestLocationRequest request) {
        VehicleLocationResponse saved = locationService.ingest(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/api/locations/latest")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<List<VehicleLocationResponse>> getLatestLocations(Authentication authentication) {
        return ResponseEntity.ok(locationService.getLatestLocations(authentication));
    }

    @GetMapping("/api/vehicles/{id}/locations")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<List<VehicleLocationResponse>> getVehicleLocations(
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) Integer limit,
            Authentication authentication
    ) {
        return ResponseEntity.ok(locationService.getVehicleHistory(id, from, to, limit, authentication));
    }
}
