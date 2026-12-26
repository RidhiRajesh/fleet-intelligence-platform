package com.fleetintelligence.tracking;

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
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Locale;

@Entity
@Table(name = "tracking_devices")
public class TrackingDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_identifier", nullable = false, unique = true, length = 100)
    private String deviceIdentifier;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vehicle_id", unique = true)
    private Vehicle vehicle;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TrackingDeviceStatus status = TrackingDeviceStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TrackingDevice() {
        // Required by JPA
    }

    public TrackingDevice(String deviceIdentifier, Vehicle vehicle, TrackingDeviceStatus status) {
        this.deviceIdentifier = normalizeIdentifier(deviceIdentifier);
        this.vehicle = vehicle;
        this.status = status != null ? status : TrackingDeviceStatus.ACTIVE;
    }

    public static String normalizeIdentifier(String value) {
        if (value == null) {
            return null;
        }
        return value.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    public void attachVehicle(Vehicle vehicle) {
        this.vehicle = vehicle;
    }

    public void setStatus(TrackingDeviceStatus status) {
        this.status = status;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.deviceIdentifier = normalizeIdentifier(this.deviceIdentifier);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.deviceIdentifier = normalizeIdentifier(this.deviceIdentifier);
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getDeviceIdentifier() {
        return deviceIdentifier;
    }

    public Vehicle getVehicle() {
        return vehicle;
    }

    public TrackingDeviceStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
