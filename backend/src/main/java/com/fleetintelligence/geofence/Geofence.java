package com.fleetintelligence.geofence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "geofences")
public class Geofence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "geofence_type", nullable = false, length = 20)
    private GeofenceType geofenceType = GeofenceType.CIRCLE;

    @Column(name = "center_latitude", nullable = false)
    private double centerLatitude;

    @Column(name = "center_longitude", nullable = false)
    private double centerLongitude;

    @Column(name = "radius_meters", nullable = false)
    private double radiusMeters;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private GeofenceStatus status = GeofenceStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Geofence() {
        // Required by JPA
    }

    public Geofence(
            String name,
            String description,
            double centerLatitude,
            double centerLongitude,
            double radiusMeters,
            GeofenceStatus status
    ) {
        this.name = normalizeName(name);
        this.description = trimToNull(description);
        this.geofenceType = GeofenceType.CIRCLE;
        this.centerLatitude = centerLatitude;
        this.centerLongitude = centerLongitude;
        this.radiusMeters = radiusMeters;
        this.status = status != null ? status : GeofenceStatus.ACTIVE;
    }

    public boolean update(
            String name,
            String description,
            double centerLatitude,
            double centerLongitude,
            double radiusMeters
    ) {
        boolean geometryChanged = Double.compare(this.centerLatitude, centerLatitude) != 0
                || Double.compare(this.centerLongitude, centerLongitude) != 0
                || Double.compare(this.radiusMeters, radiusMeters) != 0;

        this.name = normalizeName(name);
        this.description = trimToNull(description);
        this.centerLatitude = centerLatitude;
        this.centerLongitude = centerLongitude;
        this.radiusMeters = radiusMeters;
        return geometryChanged;
    }

    public void setStatus(GeofenceStatus status) {
        this.status = status;
    }

    public static String normalizeName(String value) {
        if (value == null) {
            return null;
        }
        return value.trim().replaceAll("\\s+", " ");
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.name = normalizeName(this.name);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.name = normalizeName(this.name);
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public GeofenceType getGeofenceType() {
        return geofenceType;
    }

    public double getCenterLatitude() {
        return centerLatitude;
    }

    public double getCenterLongitude() {
        return centerLongitude;
    }

    public double getRadiusMeters() {
        return radiusMeters;
    }

    public GeofenceStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
