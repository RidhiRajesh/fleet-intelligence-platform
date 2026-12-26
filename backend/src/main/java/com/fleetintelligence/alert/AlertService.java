package com.fleetintelligence.alert;

import com.fleetintelligence.auth.DatabaseUserDetailsService;
import com.fleetintelligence.geofence.GeofenceEvent;
import com.fleetintelligence.geofence.GeofenceEventType;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class AlertService {

    private static final int DEFAULT_LIMIT = 100;
    private static final int MAX_LIMIT = 500;

    private final AlertRepository alertRepository;
    private final AlertReadRepository alertReadRepository;

    public AlertService(AlertRepository alertRepository, AlertReadRepository alertReadRepository) {
        this.alertRepository = alertRepository;
        this.alertReadRepository = alertReadRepository;
    }

    /**
     * Creates a persistent alert inside the caller's active transaction when a geofence event is recorded.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Alert createFromGeofenceEvent(GeofenceEvent event) {
        AlertType alertType = event.getEventType() == GeofenceEventType.ENTER
                ? AlertType.GEOFENCE_ENTER
                : AlertType.GEOFENCE_EXIT;
        AlertSeverity severity = event.getEventType() == GeofenceEventType.ENTER
                ? AlertSeverity.INFO
                : AlertSeverity.WARNING;

        String vehicleReg = event.getVehicle().getRegistrationNumber();
        String geofenceName = event.getGeofence().getName();
        String verb = event.getEventType() == GeofenceEventType.ENTER ? "entered" : "exited";
        String message = "Vehicle " + vehicleReg + " " + verb + " geofence '" + geofenceName + "'";

        Alert alert = new Alert(alertType, severity, message, event);
        return alertRepository.saveAndFlush(alert);
    }

    @Transactional(readOnly = true)
    public List<AlertResponse> listAlerts(
            AlertType alertType,
            AlertSeverity severity,
            Long vehicleId,
            Boolean unreadOnly,
            Integer limit,
            Authentication authentication
    ) {
        Long currentUserId = extractUserId(authentication);
        Long driverScopeUserId = isFleetWideViewer(authentication) ? null : currentUserId;
        int effectiveLimit = normalizeLimit(limit);
        boolean filterUnreadOnly = Boolean.TRUE.equals(unreadOnly);

        List<Alert> alerts = alertRepository.findFilteredWithDetails(
                currentUserId,
                driverScopeUserId,
                alertType,
                severity,
                vehicleId,
                filterUnreadOnly,
                PageRequest.of(0, effectiveLimit)
        );

        if (alerts.isEmpty()) {
            return List.of();
        }

        List<Long> alertIds = alerts.stream().map(Alert::getId).toList();
        Set<Long> readIds = new HashSet<>(alertReadRepository.findReadAlertIdsByUserIdAndAlertIdIn(currentUserId, alertIds));

        return alerts.stream()
                .map(alert -> AlertResponse.from(alert, readIds.contains(alert.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse getUnreadCount(Authentication authentication) {
        Long currentUserId = extractUserId(authentication);
        Long driverScopeUserId = isFleetWideViewer(authentication) ? null : currentUserId;
        long count = alertRepository.countUnreadForUser(currentUserId, driverScopeUserId);
        return new UnreadCountResponse(count);
    }

    @Transactional(readOnly = true)
    public AlertResponse getAlertById(Long id, Authentication authentication) {
        Long currentUserId = extractUserId(authentication);
        Alert alert = loadAndAuthorizeAlert(id, currentUserId, authentication);
        boolean read = alertReadRepository.existsByAlertIdAndUserId(id, currentUserId);
        return AlertResponse.from(alert, read);
    }

    @Transactional
    public AlertResponse markAsRead(Long id, Authentication authentication) {
        Long currentUserId = extractUserId(authentication);
        Alert alert = loadAndAuthorizeAlert(id, currentUserId, authentication);
        alertReadRepository.markReadIfAbsent(alert.getId(), currentUserId);
        return AlertResponse.from(alert, true);
    }

    @Transactional
    public UnreadCountResponse markAllAsRead(Authentication authentication) {
        Long currentUserId = extractUserId(authentication);
        Long driverScopeUserId = isFleetWideViewer(authentication) ? null : currentUserId;
        alertReadRepository.markAllVisibleRead(currentUserId, driverScopeUserId);
        return new UnreadCountResponse(0L);
    }

    private Alert loadAndAuthorizeAlert(Long id, Long currentUserId, Authentication authentication) {
        Alert alert = alertRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new AlertNotFoundException(id));

        if (!isFleetWideViewer(authentication)) {
            Long ownerUserId = alert.getAssignment().getDriver().getUser().getId();
            if (!currentUserId.equals(ownerUserId)) {
                throw new AccessDeniedException("Drivers may only access alerts for their own assignments");
            }
        }
        return alert;
    }

    private int normalizeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new AlertValidationException("limit", "Limit must be between 1 and " + MAX_LIMIT);
        }
        return limit;
    }

    private boolean isFleetWideViewer(Authentication authentication) {
        return hasRole(authentication, "ROLE_MANAGER") || hasRole(authentication, "ROLE_VIEWER");
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role::equals);
    }

    private Long extractUserId(Authentication authentication) {
        if (authentication == null
                || !(authentication.getPrincipal() instanceof DatabaseUserDetailsService.FleetUserPrincipal principal)) {
            throw new AccessDeniedException("Authentication required");
        }
        return principal.getId();
    }
}
