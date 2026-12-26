package com.fleetintelligence.alert;

import com.fleetintelligence.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * Per-user read receipt for an alert.
 */
@Entity
@Table(name = "alert_reads")
public class AlertRead {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "alert_id", nullable = false, updatable = false)
    private Alert alert;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "read_at", nullable = false, updatable = false)
    private Instant readAt;

    protected AlertRead() {
        // Required by JPA
    }

    public AlertRead(Alert alert, User user) {
        this.alert = alert;
        this.user = user;
    }

    @PrePersist
    void onCreate() {
        if (this.readAt == null) {
            this.readAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Alert getAlert() {
        return alert;
    }

    public User getUser() {
        return user;
    }

    public Instant getReadAt() {
        return readAt;
    }
}
