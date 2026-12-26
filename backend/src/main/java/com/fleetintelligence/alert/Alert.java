package com.fleetintelligence.alert;

import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.geofence.Geofence;
import com.fleetintelligence.geofence.GeofenceEvent;
import com.fleetintelligence.location.VehicleLocation;
import com.fleetintelligence.vehicle.Vehicle;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Append-only operational alert record derived from a persisted geofence event.
 */
@Entity
@Table(name = "alerts")
public class Alert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "alert_type", nullable = false, updatable = false, length = 30)
    private AlertType alertType;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, updatable = false, length = 15)
    private AlertSeverity severity;

    @Column(name = "message", nullable = false, updatable = false, length = 300)
    private String message;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false, updatable = false)
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assignment_id", nullable = false, updatable = false)
    private Assignment assignment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id", nullable = false, updatable = false)
    private VehicleLocation location;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "geofence_id", nullable = false, updatable = false)
    private Geofence geofence;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "geofence_event_id", nullable = false, unique = true, updatable = false)
    private GeofenceEvent geofenceEvent;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Alert() {
        // Required by JPA
    }

    public Alert(
            AlertType alertType,
            AlertSeverity severity,
            String message,
            GeofenceEvent geofenceEvent
    ) {
        this.alertType = alertType;
        this.severity = severity;
        this.message = message;
        this.vehicle = geofenceEvent.getVehicle();
        this.assignment = geofenceEvent.getAssignment();
        this.location = geofenceEvent.getLocation();
        this.geofence = geofenceEvent.getGeofence();
        this.geofenceEvent = geofenceEvent;
        this.recordedAt = geofenceEvent.getRecordedAt();
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public AlertType getAlertType() {
        return alertType;
    }

    public AlertSeverity getSeverity() {
        return severity;
    }

    public String getMessage() {
        return message;
    }

    public Vehicle getVehicle() {
        return vehicle;
    }

    public Assignment getAssignment() {
        return assignment;
    }

    public VehicleLocation getLocation() {
        return location;
    }

    public Geofence getGeofence() {
        return geofence;
    }

    public GeofenceEvent getGeofenceEvent() {
        return geofenceEvent;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
