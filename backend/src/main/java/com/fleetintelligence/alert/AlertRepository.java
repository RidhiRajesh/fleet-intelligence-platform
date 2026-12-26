package com.fleetintelligence.alert;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AlertRepository extends JpaRepository<Alert, Long> {

    @Query("""
            SELECT a FROM Alert a
            JOIN FETCH a.vehicle v
            JOIN FETCH a.assignment asn
            JOIN FETCH asn.driver d
            JOIN FETCH a.geofence g
            JOIN FETCH a.location l
            WHERE a.id = :id
            """)
    Optional<Alert> findByIdWithDetails(@Param("id") Long id);

    @Query("""
            SELECT a FROM Alert a
            JOIN FETCH a.vehicle v
            JOIN FETCH a.assignment asn
            JOIN FETCH asn.driver d
            JOIN FETCH a.geofence g
            JOIN FETCH a.location l
            WHERE (:driverUserId IS NULL OR d.user.id = :driverUserId)
              AND (:alertType IS NULL OR a.alertType = :alertType)
              AND (:severity IS NULL OR a.severity = :severity)
              AND (:vehicleId IS NULL OR v.id = :vehicleId)
              AND (
                    :unreadOnly = false
                    OR NOT EXISTS (
                        SELECT 1 FROM AlertRead r
                        WHERE r.alert.id = a.id
                          AND r.user.id = :userId
                    )
              )
            ORDER BY a.recordedAt DESC, a.id DESC
            """)
    List<Alert> findFilteredWithDetails(
            @Param("userId") Long userId,
            @Param("driverUserId") Long driverUserId,
            @Param("alertType") AlertType alertType,
            @Param("severity") AlertSeverity severity,
            @Param("vehicleId") Long vehicleId,
            @Param("unreadOnly") boolean unreadOnly,
            Pageable pageable
    );

    @Query("""
            SELECT COUNT(a) FROM Alert a
            JOIN a.assignment asn
            JOIN asn.driver d
            WHERE (:driverUserId IS NULL OR d.user.id = :driverUserId)
              AND NOT EXISTS (
                  SELECT 1 FROM AlertRead r
                  WHERE r.alert.id = a.id
                    AND r.user.id = :userId
              )
            """)
    long countUnreadForUser(
            @Param("userId") Long userId,
            @Param("driverUserId") Long driverUserId
    );

    boolean existsByVehicleId(Long vehicleId);
}
