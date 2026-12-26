package com.fleetintelligence.driver;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface DriverRepository extends JpaRepository<Driver, Long> {

    @Query("SELECT d FROM Driver d JOIN FETCH d.user ORDER BY d.createdAt DESC, d.id DESC")
    List<Driver> findAllWithUserOrderByCreatedAtDescIdDesc();

    @Query("SELECT d FROM Driver d JOIN FETCH d.user WHERE d.id = :id")
    Optional<Driver> findByIdWithUser(Long id);

    @Query("SELECT d FROM Driver d JOIN FETCH d.user WHERE d.user.id = :userId")
    Optional<Driver> findByUserIdWithUser(Long userId);

    boolean existsByLicenseNumberIgnoreCase(String licenseNumber);

    boolean existsByLicenseNumberIgnoreCaseAndIdNot(String licenseNumber, Long id);

    long countByStatus(DriverStatus status);
}
