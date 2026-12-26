package com.fleetintelligence.tracking;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/tracking-devices")
public class TrackingDeviceController {

    private final TrackingDeviceService trackingDeviceService;

    public TrackingDeviceController(TrackingDeviceService trackingDeviceService) {
        this.trackingDeviceService = trackingDeviceService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER')")
    public ResponseEntity<List<TrackingDeviceResponse>> listDevices() {
        return ResponseEntity.ok(trackingDeviceService.listDevices());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER')")
    public ResponseEntity<TrackingDeviceResponse> getDevice(@PathVariable Long id) {
        return ResponseEntity.ok(trackingDeviceService.getDevice(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<TrackingDeviceResponse> createDevice(
            @Valid @RequestBody CreateTrackingDeviceRequest request
    ) {
        TrackingDeviceResponse created = trackingDeviceService.createDevice(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PatchMapping("/{id}/vehicle")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<TrackingDeviceResponse> attachVehicle(
            @PathVariable Long id,
            @RequestBody(required = false) AttachVehicleRequest request
    ) {
        return ResponseEntity.ok(trackingDeviceService.attachVehicle(id, request));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<TrackingDeviceResponse> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody TrackingDeviceStatusRequest request
    ) {
        return ResponseEntity.ok(trackingDeviceService.updateStatus(id, request));
    }
}
