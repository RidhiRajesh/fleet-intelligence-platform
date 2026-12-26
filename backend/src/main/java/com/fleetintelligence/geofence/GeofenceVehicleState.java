package com.fleetintelligence.geofence;

import com.fleetintelligence.location.VehicleLocation;
import com.fleetintelligence.vehicle.Vehicle;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "geofence_vehicle_state")
public class GeofenceVehicleState {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "geofence_id", nullable = false, updatable = false)
    private Geofence geofence;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false, updatable = false)
    private Vehicle vehicle;

    @Column(name = "inside", nullable = false)
    private boolean inside;

    @Column(name = "last_recorded_at", nullable = false)
    private Instant lastRecordedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "last_location_id", nullable = false)
    private VehicleLocation lastLocation;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GeofenceVehicleState() {
        // Required by JPA
    }

    public GeofenceVehicleState(Geofence geofence, Vehicle vehicle, boolean inside, VehicleLocation location) {
        this.geofence = geofence;
        this.vehicle = vehicle;
        this.inside = inside;
        this.lastRecordedAt = location.getRecordedAt();
        this.lastLocation = location;
    }

    public void updateState(boolean inside, VehicleLocation location) {
        this.inside = inside;
        this.lastRecordedAt = location.getRecordedAt();
        this.lastLocation = location;
    }

    @PrePersist
    void onCreate() {
        this.updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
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

    public boolean isInside() {
        return inside;
    }

    public Instant getLastRecordedAt() {
        return lastRecordedAt;
    }

    public VehicleLocation getLastLocation() {
        return lastLocation;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
