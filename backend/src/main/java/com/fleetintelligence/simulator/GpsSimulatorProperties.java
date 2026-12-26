package com.fleetintelligence.simulator;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.simulator")
public record GpsSimulatorProperties(
        boolean enabled,
        long intervalMs,
        double baseLatitude,
        double baseLongitude
) {
    public GpsSimulatorProperties {
        if (intervalMs <= 0) {
            intervalMs = 5000L;
        }
        if (!Double.isFinite(baseLatitude) || baseLatitude < -90.0 || baseLatitude > 90.0) {
            baseLatitude = 0.0;
        }
        if (!Double.isFinite(baseLongitude) || baseLongitude < -180.0 || baseLongitude > 180.0) {
            baseLongitude = 0.0;
        }
    }
}
