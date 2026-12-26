package com.fleetintelligence.geofence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface GeofenceVehicleStateRepository extends JpaRepository<GeofenceVehicleState, Long> {

    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO geofence_vehicle_state (
                geofence_id, vehicle_id, inside, last_recorded_at, last_location_id, updated_at
            )
            VALUES (
                :geofenceId, :vehicleId, :inside, :lastRecordedAt, :lastLocationId, CURRENT_TIMESTAMP
            )
            ON CONFLICT (geofence_id, vehicle_id) DO NOTHING
            """, nativeQuery = true)
    int insertBaselineIfAbsent(
            @Param("geofenceId") Long geofenceId,
            @Param("vehicleId") Long vehicleId,
            @Param("inside") boolean inside,
            @Param("lastRecordedAt") Instant lastRecordedAt,
            @Param("lastLocationId") Long lastLocationId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM GeofenceVehicleState s
            WHERE s.geofence.id = :geofenceId
              AND s.vehicle.id = :vehicleId
            """)
    Optional<GeofenceVehicleState> findByGeofenceIdAndVehicleIdForUpdate(
            @Param("geofenceId") Long geofenceId,
            @Param("vehicleId") Long vehicleId
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM GeofenceVehicleState s WHERE s.geofence.id = :geofenceId")
    void deleteAllByGeofenceId(@Param("geofenceId") Long geofenceId);

    boolean existsByVehicleId(Long vehicleId);
}
