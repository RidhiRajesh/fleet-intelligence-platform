package com.fleetintelligence.geofence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface GeofenceEventRepository extends JpaRepository<GeofenceEvent, Long> {

    @Query("""
            SELECT e FROM GeofenceEvent e
            JOIN FETCH e.geofence g
            JOIN FETCH e.vehicle v
            JOIN FETCH e.assignment a
            JOIN FETCH e.location l
            WHERE (:geofenceId IS NULL OR g.id = :geofenceId)
              AND (:vehicleId IS NULL OR v.id = :vehicleId)
              AND (:eventType IS NULL OR e.eventType = :eventType)
            ORDER BY e.recordedAt DESC, e.id DESC
            """)
    List<GeofenceEvent> findRecentWithDetails(
            @Param("geofenceId") Long geofenceId,
            @Param("vehicleId") Long vehicleId,
            @Param("eventType") GeofenceEventType eventType,
            Pageable pageable
    );

    boolean existsByVehicleId(Long vehicleId);

    boolean existsByGeofenceId(Long geofenceId);

    long countByRecordedAtGreaterThanEqual(Instant since);

    @Query("""
            SELECT e.geofence.id,
                   SUM(CASE WHEN e.eventType = 'ENTER' THEN 1 ELSE 0 END),
                   SUM(CASE WHEN e.eventType = 'EXIT' THEN 1 ELSE 0 END),
                   MAX(e.recordedAt)
            FROM GeofenceEvent e
            WHERE e.recordedAt >= :from
              AND e.recordedAt <= :to
              AND (:geofenceId IS NULL OR e.geofence.id = :geofenceId)
            GROUP BY e.geofence.id
            """)
    List<Object[]> aggregateByGeofenceBetween(
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("geofenceId") Long geofenceId
    );
}
