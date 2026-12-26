package com.fleetintelligence.geofence;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class GeofenceController {

    private final GeofenceService geofenceService;

    public GeofenceController(GeofenceService geofenceService) {
        this.geofenceService = geofenceService;
    }

    @GetMapping("/api/geofences")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER')")
    public ResponseEntity<List<GeofenceResponse>> listGeofences() {
        return ResponseEntity.ok(geofenceService.listAll());
    }

    @GetMapping("/api/geofences/{id}")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER')")
    public ResponseEntity<GeofenceResponse> getGeofence(@PathVariable Long id) {
        return ResponseEntity.ok(geofenceService.getById(id));
    }

    @PostMapping("/api/geofences")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<GeofenceResponse> createGeofence(@Valid @RequestBody GeofenceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(geofenceService.create(request));
    }

    @PutMapping("/api/geofences/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<GeofenceResponse> updateGeofence(
            @PathVariable Long id,
            @Valid @RequestBody GeofenceRequest request
    ) {
        return ResponseEntity.ok(geofenceService.update(id, request));
    }

    @PatchMapping("/api/geofences/{id}/status")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<GeofenceResponse> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody GeofenceStatusRequest request
    ) {
        return ResponseEntity.ok(geofenceService.updateStatus(id, request.status()));
    }

    @GetMapping("/api/geofence-events")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER')")
    public ResponseEntity<List<GeofenceEventResponse>> listEvents(
            @RequestParam(required = false) Long geofenceId,
            @RequestParam(required = false) Long vehicleId,
            @RequestParam(required = false) GeofenceEventType eventType,
            @RequestParam(required = false) Integer limit
    ) {
        return ResponseEntity.ok(geofenceService.listEvents(geofenceId, vehicleId, eventType, limit));
    }
}
