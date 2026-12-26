package com.fleetintelligence.assignment;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AssignmentRepository extends JpaRepository<Assignment, Long> {

    @Query("""
            SELECT a FROM Assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            JOIN FETCH a.vehicle
            ORDER BY a.assignedAt DESC, a.id DESC
            """)
    List<Assignment> findAllWithDetails();

    @Query("""
            SELECT a FROM Assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            JOIN FETCH a.vehicle
            WHERE a.status = :status
            ORDER BY a.assignedAt DESC, a.id DESC
            """)
    List<Assignment> findAllByStatusWithDetails(AssignmentStatus status);

    @Query("""
            SELECT a FROM Assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            JOIN FETCH a.vehicle
            WHERE d.user.id = :userId
            ORDER BY a.assignedAt DESC, a.id DESC
            """)
    List<Assignment> findByDriverUserIdWithDetails(Long userId);

    @Query("""
            SELECT a FROM Assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            JOIN FETCH a.vehicle
            WHERE d.user.id = :userId AND a.status = :status
            ORDER BY a.assignedAt DESC, a.id DESC
            """)
    List<Assignment> findByDriverUserIdAndStatusWithDetails(Long userId, AssignmentStatus status);

    @Query("""
            SELECT a FROM Assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            JOIN FETCH a.vehicle
            WHERE a.id = :id
            """)
    Optional<Assignment> findByIdWithDetails(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a FROM Assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            JOIN FETCH a.vehicle
            WHERE a.id = :id
            """)
    Optional<Assignment> findByIdWithDetailsForUpdate(Long id);

    @Query("""
            SELECT a FROM Assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            JOIN FETCH a.vehicle
            WHERE d.user.id = :userId AND a.status = 'ACTIVE'
            """)
    Optional<Assignment> findActiveByDriverUserId(Long userId);

    @Query("""
            SELECT a FROM Assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            JOIN FETCH a.vehicle
            WHERE a.vehicle.id = :vehicleId AND a.status = 'ACTIVE'
            """)
    Optional<Assignment> findActiveByVehicleId(Long vehicleId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a FROM Assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            JOIN FETCH a.vehicle
            WHERE a.vehicle.id = :vehicleId AND a.status = 'ACTIVE'
            """)
    Optional<Assignment> findActiveByVehicleIdForUpdate(Long vehicleId);

    @Query("""
            SELECT a FROM Assignment a
            JOIN FETCH a.driver d
            JOIN FETCH d.user
            JOIN FETCH a.vehicle
            WHERE a.vehicle.id = :vehicleId
            ORDER BY a.assignedAt DESC, a.id DESC
            """)
    List<Assignment> findHistoryByVehicleId(Long vehicleId);

    boolean existsByDriverIdAndStatus(Long driverId, AssignmentStatus status);

    boolean existsByVehicleIdAndStatus(Long vehicleId, AssignmentStatus status);

    boolean existsByVehicleId(Long vehicleId);

    long countByStatus(AssignmentStatus status);
}
