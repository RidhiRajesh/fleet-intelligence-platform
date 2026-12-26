package com.fleetintelligence.driver;

import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRole;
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
import java.time.LocalDate;
import java.util.Locale;

@Entity
@Table(name = "drivers")
public class Driver {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true, updatable = false)
    private User user;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Column(name = "phone_number", nullable = false, length = 30)
    private String phoneNumber;

    @Column(name = "license_number", nullable = false, unique = true, length = 50)
    private String licenseNumber;

    @Column(name = "license_expiry_date", nullable = false)
    private LocalDate licenseExpiryDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private DriverStatus status = DriverStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Driver() {
        // Required by JPA
    }

    public Driver(
            User user,
            String fullName,
            String phoneNumber,
            String licenseNumber,
            LocalDate licenseExpiryDate,
            DriverStatus status
    ) {
        if (user == null || user.getRole() != UserRole.DRIVER) {
            throw new IllegalArgumentException("Driver profile must be linked to a DRIVER-role user account");
        }
        this.user = user;
        applyProfileFields(fullName, phoneNumber, licenseNumber, licenseExpiryDate, status);
    }

    public void updateProfile(
            String fullName,
            String phoneNumber,
            String licenseNumber,
            LocalDate licenseExpiryDate,
            DriverStatus status
    ) {
        applyProfileFields(fullName, phoneNumber, licenseNumber, licenseExpiryDate, status);
    }

    public void setStatus(DriverStatus status) {
        this.status = status;
    }

    private void applyProfileFields(
            String fullName,
            String phoneNumber,
            String licenseNumber,
            LocalDate licenseExpiryDate,
            DriverStatus status
    ) {
        this.fullName = trim(fullName);
        this.phoneNumber = trim(phoneNumber);
        this.licenseNumber = normalizeLicenseNumber(licenseNumber);
        this.licenseExpiryDate = licenseExpiryDate;
        this.status = status;
    }

    public static String normalizeLicenseNumber(String value) {
        if (value == null) {
            return null;
        }
        return value.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.licenseNumber = normalizeLicenseNumber(this.licenseNumber);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.licenseNumber = normalizeLicenseNumber(this.licenseNumber);
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public String getLicenseNumber() {
        return licenseNumber;
    }

    public LocalDate getLicenseExpiryDate() {
        return licenseExpiryDate;
    }

    public DriverStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
