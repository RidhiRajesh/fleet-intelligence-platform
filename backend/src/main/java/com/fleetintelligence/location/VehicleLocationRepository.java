package com.fleetintelligence.location;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface VehicleLocationRepository extends JpaRepository<VehicleLocation, Long> {

    boolean existsByVehicleId(Long vehicleId);

    @Query(value = """
            SELECT DISTINCT ON (vehicle_id) id
            FROM vehicle_locations
            ORDER BY vehicle_id, recorded_at DESC, id DESC
            """, nativeQuery = true)
    List<Long> findLatestLocationIdsPerVehicle();

    @Query("""
            SELECT l FROM VehicleLocation l
            JOIN FETCH l.vehicle
            LEFT JOIN FETCH l.device
            JOIN FETCH l.assignment
            WHERE l.id IN :ids
            ORDER BY l.recordedAt DESC, l.id DESC
            """)
    List<VehicleLocation> findByIdsWithDetails(@Param("ids") Collection<Long> ids);

    @Query("""
            SELECT l FROM VehicleLocation l
            JOIN FETCH l.vehicle
            LEFT JOIN FETCH l.device
            JOIN FETCH l.assignment
            WHERE l.vehicle.id = :vehicleId
            ORDER BY l.recordedAt DESC, l.id DESC
            """)
    List<VehicleLocation> findLatestForVehicle(@Param("vehicleId") Long vehicleId, Pageable pageable);

    @Query("""
            SELECT l FROM VehicleLocation l
            JOIN FETCH l.vehicle
            LEFT JOIN FETCH l.device
            JOIN FETCH l.assignment
            WHERE l.vehicle.id = :vehicleId
              AND l.recordedAt >= :from
              AND l.recordedAt <= :to
            ORDER BY l.recordedAt DESC, l.id DESC
            """)
    List<VehicleLocation> findHistoryByVehicleIdBetween(
            @Param("vehicleId") Long vehicleId,
            @Param("from") Instant from,
            @Param("to") Instant to,
            Pageable pageable
    );

    @Query("""
            SELECT l FROM VehicleLocation l
            JOIN FETCH l.vehicle
            JOIN FETCH l.assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            ORDER BY a.id ASC, l.recordedAt ASC, l.id ASC
            """)
    List<VehicleLocation> findAllForTripDetection();

    @Query("""
            SELECT l FROM VehicleLocation l
            JOIN FETCH l.vehicle
            JOIN FETCH l.assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            WHERE l.vehicle.id = :vehicleId
            ORDER BY a.id ASC, l.recordedAt ASC, l.id ASC
            """)
    List<VehicleLocation> findByVehicleIdForTripDetection(@Param("vehicleId") Long vehicleId);

    @Query("""
            SELECT l FROM VehicleLocation l
            JOIN FETCH l.vehicle
            JOIN FETCH l.assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            WHERE d.user.id = :userId
            ORDER BY a.id ASC, l.recordedAt ASC, l.id ASC
            """)
    List<VehicleLocation> findByDriverUserIdForTripDetection(@Param("userId") Long userId);

    @Query("""
            SELECT l FROM VehicleLocation l
            JOIN FETCH l.vehicle
            JOIN FETCH l.assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            WHERE a.id = :assignmentId
            ORDER BY l.recordedAt ASC, l.id ASC
            """)
    List<VehicleLocation> findByAssignmentIdForTripDetection(@Param("assignmentId") Long assignmentId);

    @Query("SELECT COUNT(DISTINCT l.vehicle.id) FROM VehicleLocation l WHERE l.recordedAt >= :since")
    long countDistinctVehiclesSince(@Param("since") Instant since);

    long countByRecordedAtGreaterThanEqual(Instant since);

    @Query("""
            SELECT l.vehicle.id, COUNT(l), MAX(l.recordedAt)
            FROM VehicleLocation l
            WHERE l.recordedAt >= :from
              AND l.recordedAt <= :to
              AND (:vehicleId IS NULL OR l.vehicle.id = :vehicleId)
            GROUP BY l.vehicle.id
            """)
    List<Object[]> aggregateByVehicleBetween(
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("vehicleId") Long vehicleId
    );
}
