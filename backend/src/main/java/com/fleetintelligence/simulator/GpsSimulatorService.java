package com.fleetintelligence.simulator;

import com.fleetintelligence.assignment.Assignment;
import com.fleetintelligence.assignment.AssignmentRepository;
import com.fleetintelligence.assignment.AssignmentStatus;
import com.fleetintelligence.location.IngestLocationRequest;
import com.fleetintelligence.location.LocationConflictException;
import com.fleetintelligence.location.LocationIngestionService;
import com.fleetintelligence.location.LocationSource;
import com.fleetintelligence.vehicle.Vehicle;
import com.fleetintelligence.vehicle.VehicleStatus;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Development-only GPS simulator generating smooth, deterministic coordinates
 * for ACTIVE vehicles with ACTIVE assignments via LocationIngestionService.
 */
@Service
public class GpsSimulatorService {

    private static final Logger log = LoggerFactory.getLogger(GpsSimulatorService.class);

    private final GpsSimulatorProperties properties;
    private final AssignmentRepository assignmentRepository;
    private final LocationIngestionService locationIngestionService;

    private final ConcurrentHashMap<Long, VehicleMotionState> vehicleStates = new ConcurrentHashMap<>();
    private final AtomicLong ticksCompleted = new AtomicLong(0);
    private final AtomicReference<Instant> lastTickAt = new AtomicReference<>(null);

    private final Object lifecycleLock = new Object();
    private ScheduledExecutorService scheduler;
    private ScheduledFuture<?> scheduledTask;
    private volatile boolean running = false;

    public GpsSimulatorService(
            GpsSimulatorProperties properties,
            AssignmentRepository assignmentRepository,
            LocationIngestionService locationIngestionService
    ) {
        this.properties = properties;
        this.assignmentRepository = assignmentRepository;
        this.locationIngestionService = locationIngestionService;
    }

    public SimulatorStatusResponse start() {
        if (!properties.enabled()) {
            throw new SimulatorDisabledException(
                    "GPS simulator is disabled. Set GPS_SIMULATOR_ENABLED=true to enable it."
            );
        }

        synchronized (lifecycleLock) {
            if (running && scheduledTask != null && !scheduledTask.isCancelled() && !scheduledTask.isDone()) {
                log.debug("GPS simulator start requested while already running; keeping existing task.");
                return getStatus();
            }

            if (scheduler == null || scheduler.isShutdown()) {
                scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
                    Thread thread = new Thread(runnable, "gps-simulator");
                    thread.setDaemon(true);
                    return thread;
                });
            }

            running = true;
            scheduledTask = scheduler.scheduleAtFixedRate(
                    this::runTickSafely,
                    0L,
                    properties.intervalMs(),
                    TimeUnit.MILLISECONDS
            );
            log.info("GPS simulator started (intervalMs={}).", properties.intervalMs());
            return getStatus();
        }
    }

    public SimulatorStatusResponse stop() {
        synchronized (lifecycleLock) {
            running = false;
            if (scheduledTask != null) {
                scheduledTask.cancel(false);
                scheduledTask = null;
            }
            log.info("GPS simulator stopped.");
            return getStatus();
        }
    }

    public SimulatorStatusResponse getStatus() {
        return new SimulatorStatusResponse(
                properties.enabled(),
                running,
                properties.intervalMs(),
                properties.baseLatitude(),
                properties.baseLongitude(),
                ticksCompleted.get(),
                lastTickAt.get(),
                vehicleStates.size()
        );
    }

    @PreDestroy
    public void shutdown() {
        synchronized (lifecycleLock) {
            running = false;
            if (scheduledTask != null) {
                scheduledTask.cancel(false);
                scheduledTask = null;
            }
            if (scheduler != null && !scheduler.isShutdown()) {
                scheduler.shutdown();
                try {
                    if (!scheduler.awaitTermination(2, TimeUnit.SECONDS)) {
                        scheduler.shutdownNow();
                    }
                } catch (InterruptedException ex) {
                    scheduler.shutdownNow();
                    Thread.currentThread().interrupt();
                }
            }
            log.info("GPS simulator shut down cleanly.");
        }
    }

    private void runTickSafely() {
        if (!running) {
            return;
        }
        try {
            executeTick();
        } catch (Exception ex) {
            log.warn("GPS simulator tick encountered an error: {}", ex.getMessage());
        }
    }

    void executeTick() {
        List<Assignment> activeAssignments =
                assignmentRepository.findAllByStatusWithDetails(AssignmentStatus.ACTIVE);

        Set<Long> eligibleVehicleIds = activeAssignments.stream()
                .map(Assignment::getVehicle)
                .filter(vehicle -> vehicle.getStatus() == VehicleStatus.ACTIVE)
                .map(Vehicle::getId)
                .collect(Collectors.toSet());

        vehicleStates.keySet().retainAll(eligibleVehicleIds);

        for (Assignment assignment : activeAssignments) {
            if (!running) {
                break;
            }
            Vehicle vehicle = assignment.getVehicle();
            if (vehicle.getStatus() != VehicleStatus.ACTIVE) {
                continue;
            }

            try {
                VehicleMotionState nextState = vehicleStates.compute(
                        vehicle.getId(),
                        (id, existing) -> existing == null
                                ? VehicleMotionState.initial(id, properties.baseLatitude(), properties.baseLongitude())
                                : existing.advance()
                );

                IngestLocationRequest request = new IngestLocationRequest(
                        vehicle.getId(),
                        null,
                        nextState.latitude(),
                        nextState.longitude(),
                        nextState.speedKmh(),
                        nextState.headingDeg(),
                        nextState.accuracyMeters(),
                        Instant.now(),
                        LocationSource.SIMULATOR
                );

                locationIngestionService.ingest(request);
            } catch (LocationConflictException ex) {
                // Expected if the assignment ended or vehicle status changed concurrently mid-tick.
                log.debug("Skipped simulated update for vehicle {}: {}", vehicle.getId(), ex.getMessage());
                vehicleStates.remove(vehicle.getId());
            } catch (Exception ex) {
                log.warn("Failed to ingest simulated location for vehicle {}: {}",
                        vehicle.getId(), ex.getMessage());
            }
        }

        lastTickAt.set(Instant.now());
        ticksCompleted.incrementAndGet();
    }

    private record VehicleMotionState(
            long vehicleId,
            int step,
            double latitude,
            double longitude,
            double speedKmh,
            double headingDeg,
            double accuracyMeters
    ) {
        private static final double STEP_DEGREES = 0.0008;

        private static VehicleMotionState initial(long vehicleId, double baseLat, double baseLng) {
            double latOffset = ((vehicleId % 7) - 3) * 0.0045;
            double lngOffset = (((vehicleId / 7) % 7) - 3) * 0.0045;
            double heading = (vehicleId * 47.0) % 360.0;
            double lat = clamp(baseLat + latOffset, -89.5, 89.5);
            double lng = wrapLongitude(baseLng + lngOffset);
            double speed = 32.0 + (vehicleId % 5) * 4.5;
            double accuracy = 3.5 + (vehicleId % 4) * 0.8;
            return new VehicleMotionState(vehicleId, 0, lat, lng, speed, heading, accuracy);
        }

        private VehicleMotionState advance() {
            int nextStep = step + 1;
            double nextHeading = (headingDeg + 12.0 + (vehicleId % 3) * 3.0) % 360.0;
            double radians = Math.toRadians(nextHeading);
            double nextLat = clamp(latitude + Math.cos(radians) * STEP_DEGREES, -89.5, 89.5);
            double nextLng = wrapLongitude(longitude + Math.sin(radians) * STEP_DEGREES);
            double nextSpeed = 30.0 + ((nextStep * 5 + vehicleId * 3) % 31);
            double nextAccuracy = 3.0 + ((nextStep + vehicleId) % 5) * 0.7;
            return new VehicleMotionState(vehicleId, nextStep, nextLat, nextLng, nextSpeed, nextHeading, nextAccuracy);
        }

        private static double clamp(double value, double min, double max) {
            return Math.max(min, Math.min(max, value));
        }

        private static double wrapLongitude(double value) {
            double wrapped = ((value + 180.0) % 360.0 + 360.0) % 360.0 - 180.0;
            return wrapped;
        }
    }
}
