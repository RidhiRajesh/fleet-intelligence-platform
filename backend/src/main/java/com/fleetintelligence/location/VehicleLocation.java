package com.fleetintelligence.location;

import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.tracking.TrackingDevice;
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
 * Append-only GPS location history record.
 * Captures the exact vehicle, optional tracking device, and active assignment at ingestion time.
 */
@Entity
@Table(name = "vehicle_locations")
public class VehicleLocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false, updatable = false)
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id", updatable = false)
    private TrackingDevice device;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assignment_id", nullable = false, updatable = false)
    private Assignment assignment;

    @Column(name = "latitude", nullable = false, updatable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false, updatable = false)
    private double longitude;

    @Column(name = "speed_kmh", updatable = false)
    private Double speedKmh;

    @Column(name = "heading_deg", updatable = false)
    private Double headingDeg;

    @Column(name = "accuracy_meters", updatable = false)
    private Double accuracyMeters;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "ingested_at", nullable = false, updatable = false)
    private Instant ingestedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, updatable = false, length = 20)
    private LocationSource source;

    protected VehicleLocation() {
        // Required by JPA
    }

    public VehicleLocation(
            Vehicle vehicle,
            TrackingDevice device,
            Assignment assignment,
            double latitude,
            double longitude,
            Double speedKmh,
            Double headingDeg,
            Double accuracyMeters,
            Instant recordedAt,
            LocationSource source
    ) {
        this.vehicle = vehicle;
        this.device = device;
        this.assignment = assignment;
        this.latitude = latitude;
        this.longitude = longitude;
        this.speedKmh = speedKmh;
        this.headingDeg = headingDeg;
        this.accuracyMeters = accuracyMeters;
        this.recordedAt = recordedAt;
        this.source = source;
    }

    @PrePersist
    void onCreate() {
        if (this.ingestedAt == null) {
            this.ingestedAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Vehicle getVehicle() {
        return vehicle;
    }

    public TrackingDevice getDevice() {
        return device;
    }

    public Assignment getAssignment() {
        return assignment;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public Double getSpeedKmh() {
        return speedKmh;
    }

    public Double getHeadingDeg() {
        return headingDeg;
    }

    public Double getAccuracyMeters() {
        return accuracyMeters;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public Instant getIngestedAt() {
        return ingestedAt;
    }

    public LocationSource getSource() {
        return source;
    }
}
