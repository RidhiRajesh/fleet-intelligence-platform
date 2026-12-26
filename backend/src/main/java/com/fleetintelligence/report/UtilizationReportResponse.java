package com.fleetintelligence.report;

import com.fleetintelligence.vehicle.VehicleStatus;

import java.time.Instant;
import java.util.List;

public record UtilizationReportResponse(
        Instant from,
        Instant to,
        List<Row> rows
) {
    public record Row(
            Long vehicleId,
            String registrationNumber,
            VehicleStatus status,
            long tripCount,
            double totalDistanceKm,
            long totalDurationSeconds,
            long gpsPointCount,
            Instant lastRecordedAt
    ) {
    }
}
