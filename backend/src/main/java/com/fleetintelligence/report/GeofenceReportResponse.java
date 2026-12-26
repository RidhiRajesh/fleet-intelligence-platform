package com.fleetintelligence.report;

import com.fleetintelligence.geofence.GeofenceStatus;

import java.time.Instant;
import java.util.List;

public record GeofenceReportResponse(
        Instant from,
        Instant to,
        long totalEnter,
        long totalExit,
        List<Row> rows
) {
    public record Row(
            Long geofenceId,
            String geofenceName,
            GeofenceStatus status,
            long enterCount,
            long exitCount,
            long totalEvents,
            Instant lastEventAt
    ) {
    }
}
