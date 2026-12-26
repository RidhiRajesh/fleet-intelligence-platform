package com.fleetintelligence.tracking;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface TrackingDeviceRepository extends JpaRepository<TrackingDevice, Long> {

    @Query("SELECT d FROM TrackingDevice d LEFT JOIN FETCH d.vehicle ORDER BY d.createdAt DESC, d.id DESC")
    List<TrackingDevice> findAllWithVehicle();

    @Query("SELECT d FROM TrackingDevice d LEFT JOIN FETCH d.vehicle WHERE d.id = :id")
    Optional<TrackingDevice> findByIdWithVehicle(Long id);

    @Query("SELECT d FROM TrackingDevice d LEFT JOIN FETCH d.vehicle WHERE LOWER(d.deviceIdentifier) = LOWER(:identifier)")
    Optional<TrackingDevice> findByDeviceIdentifierIgnoreCaseWithVehicle(String identifier);

    boolean existsByDeviceIdentifierIgnoreCase(String deviceIdentifier);

    boolean existsByVehicleId(Long vehicleId);

    boolean existsByVehicleIdAndIdNot(Long vehicleId, Long id);
}
