package com.fleetintelligence.alert;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface AlertReadRepository extends JpaRepository<AlertRead, Long> {

    @Query("""
            SELECT r.alert.id FROM AlertRead r
            WHERE r.user.id = :userId
              AND r.alert.id IN :alertIds
            """)
    List<Long> findReadAlertIdsByUserIdAndAlertIdIn(
            @Param("userId") Long userId,
            @Param("alertIds") Collection<Long> alertIds
    );

    boolean existsByAlertIdAndUserId(Long alertId, Long userId);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO alert_reads (alert_id, user_id, read_at)
            VALUES (:alertId, :userId, CURRENT_TIMESTAMP)
            ON CONFLICT (alert_id, user_id) DO NOTHING
            """, nativeQuery = true)
    int markReadIfAbsent(@Param("alertId") Long alertId, @Param("userId") Long userId);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO alert_reads (alert_id, user_id, read_at)
            SELECT a.id, :userId, CURRENT_TIMESTAMP
            FROM alerts a
            JOIN vehicle_driver_assignments asn ON asn.id = a.assignment_id
            JOIN drivers d ON d.id = asn.driver_id
            WHERE (:driverUserId IS NULL OR d.user_id = :driverUserId)
            ON CONFLICT (alert_id, user_id) DO NOTHING
            """, nativeQuery = true)
    int markAllVisibleRead(
            @Param("userId") Long userId,
            @Param("driverUserId") Long driverUserId
    );
}
