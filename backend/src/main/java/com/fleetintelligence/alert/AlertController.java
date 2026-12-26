package com.fleetintelligence.alert;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/alerts")
public class AlertController {

    private final AlertService alertService;

    public AlertController(AlertService alertService) {
        this.alertService = alertService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<List<AlertResponse>> listAlerts(
            @RequestParam(required = false) AlertType alertType,
            @RequestParam(required = false) AlertSeverity severity,
            @RequestParam(required = false) Long vehicleId,
            @RequestParam(required = false) Boolean unreadOnly,
            @RequestParam(required = false) Integer limit,
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                alertService.listAlerts(alertType, severity, vehicleId, unreadOnly, limit, authentication)
        );
    }

    @GetMapping("/unread-count")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<UnreadCountResponse> getUnreadCount(Authentication authentication) {
        return ResponseEntity.ok(alertService.getUnreadCount(authentication));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<AlertResponse> getAlert(@PathVariable Long id, Authentication authentication) {
        return ResponseEntity.ok(alertService.getAlertById(id, authentication));
    }

    @PatchMapping("/{id}/read")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<AlertResponse> markAsRead(@PathVariable Long id, Authentication authentication) {
        return ResponseEntity.ok(alertService.markAsRead(id, authentication));
    }

    @PostMapping("/mark-all-read")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<UnreadCountResponse> markAllAsRead(Authentication authentication) {
        return ResponseEntity.ok(alertService.markAllAsRead(authentication));
    }
}
