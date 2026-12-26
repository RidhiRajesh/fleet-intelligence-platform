package com.fleetintelligence.vehicle;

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
import java.util.Locale;

@Entity
@Table(name = "vehicles")
public class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "registration_number", nullable = false, unique = true, length = 50)
    private String registrationNumber;

    @Column(name = "make", nullable = false, length = 100)
    private String make;

    @Column(name = "model", nullable = false, length = 100)
    private String model;

    @Column(name = "manufacturing_year")
    private Integer manufacturingYear;

    @Column(name = "vehicle_type", nullable = false, length = 60)
    private String vehicleType;

    @Column(name = "capacity", length = 60)
    private String capacity;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private VehicleStatus status = VehicleStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Vehicle() {
        // Required by JPA
    }

    public Vehicle(
            String registrationNumber,
            String make,
            String model,
            Integer manufacturingYear,
            String vehicleType,
            String capacity,
            VehicleStatus status
    ) {
        applyFields(registrationNumber, make, model, manufacturingYear, vehicleType, capacity, status);
    }

    public void update(
            String registrationNumber,
            String make,
            String model,
            Integer manufacturingYear,
            String vehicleType,
            String capacity,
            VehicleStatus status
    ) {
        applyFields(registrationNumber, make, model, manufacturingYear, vehicleType, capacity, status);
    }

    private void applyFields(
            String registrationNumber,
            String make,
            String model,
            Integer manufacturingYear,
            String vehicleType,
            String capacity,
            VehicleStatus status
    ) {
        this.registrationNumber = normalizeRegistrationNumber(registrationNumber);
        this.make = trimRequired(make);
        this.model = trimRequired(model);
        this.manufacturingYear = manufacturingYear;
        this.vehicleType = trimRequired(vehicleType);
        this.capacity = trimToNull(capacity);
        this.status = status;
    }

    public static String normalizeRegistrationNumber(String value) {
        if (value == null) {
            return null;
        }
        return value.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    private static String trimRequired(String value) {
        return value == null ? null : value.trim();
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
        this.registrationNumber = normalizeRegistrationNumber(this.registrationNumber);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.registrationNumber = normalizeRegistrationNumber(this.registrationNumber);
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getRegistrationNumber() {
        return registrationNumber;
    }

    public String getMake() {
        return make;
    }

    public String getModel() {
        return model;
    }

    public Integer getManufacturingYear() {
        return manufacturingYear;
    }

    public String getVehicleType() {
        return vehicleType;
    }

    public String getCapacity() {
        return capacity;
    }

    public VehicleStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
