package com.fleetintelligence.simulator;

import java.time.Instant;

public record SimulatorStatusResponse(
        boolean enabled,
        boolean running,
        long intervalMs,
        double baseLatitude,
        double baseLongitude,
        long ticksCompleted,
        Instant lastTickAt,
        int trackedVehicleCount
) {
}
