package com.fleetintelligence.geofence;

import com.fleetintelligence.assignment.Assignment;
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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Append-only geofence ENTER / EXIT event history record.
 */
@Entity
@Table(name = "geofence_events")
public class GeofenceEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "geofence_id", nullable = false, updatable = false)
    private Geofence geofence;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false, updatable = false)
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assignment_id", nullable = false, updatable = false)
    private Assignment assignment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id", nullable = false, updatable = false)
    private VehicleLocation location;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false, length = 10)
    private GeofenceEventType eventType;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected GeofenceEvent() {
        // Required by JPA
    }

    public GeofenceEvent(
            Geofence geofence,
            Vehicle vehicle,
            Assignment assignment,
            VehicleLocation location,
            GeofenceEventType eventType
    ) {
        this.geofence = geofence;
        this.vehicle = vehicle;
        this.assignment = assignment;
        this.location = location;
        this.eventType = eventType;
        this.recordedAt = location.getRecordedAt();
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

    public Geofence getGeofence() {
        return geofence;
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

    public GeofenceEventType getEventType() {
        return eventType;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
