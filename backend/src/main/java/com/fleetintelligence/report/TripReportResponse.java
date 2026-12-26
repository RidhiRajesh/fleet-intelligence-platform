package com.fleetintelligence.report;

import com.fleetintelligence.trip.TripResponse;

import java.time.Instant;
import java.util.List;

public record TripReportResponse(
        Instant from,
        Instant to,
        Summary summary,
        List<TripResponse> rows
) {
    public record Summary(
            long tripCount,
            double totalDistanceKm,
            long totalDurationSeconds,
            long inProgressCount,
            long completedCount
    ) {
    }
}
