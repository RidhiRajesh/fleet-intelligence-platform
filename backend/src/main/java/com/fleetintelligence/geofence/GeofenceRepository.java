package com.fleetintelligence.geofence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GeofenceRepository extends JpaRepository<Geofence, Long> {

    List<Geofence> findAllByOrderByNameAscIdAsc();

    List<Geofence> findAllByStatusOrderByIdAsc(GeofenceStatus status);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
