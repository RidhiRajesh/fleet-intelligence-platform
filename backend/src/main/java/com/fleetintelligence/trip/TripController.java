package com.fleetintelligence.trip;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
public class TripController {

    private final TripDetectionService tripDetectionService;

    public TripController(TripDetectionService tripDetectionService) {
        this.tripDetectionService = tripDetectionService;
    }

    @GetMapping("/api/trips")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<List<TripResponse>> listTrips(
            @RequestParam(required = false) Long vehicleId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            Authentication authentication
    ) {
        return ResponseEntity.ok(tripDetectionService.listTrips(vehicleId, from, to, authentication));
    }

    @GetMapping("/api/vehicles/{id}/trips")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<List<TripResponse>> listVehicleTrips(
            @PathVariable Long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            Authentication authentication
    ) {
        return ResponseEntity.ok(tripDetectionService.listTripsForVehicle(id, from, to, authentication));
    }

    @GetMapping("/api/trips/{tripId}")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<TripDetailResponse> getTripDetail(
            @PathVariable String tripId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(tripDetectionService.getTripDetail(tripId, authentication));
    }
}
