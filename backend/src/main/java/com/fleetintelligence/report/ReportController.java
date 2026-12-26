package com.fleetintelligence.report;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/reports")
@PreAuthorize("hasAnyRole('MANAGER', 'VIEWER')")
public class ReportController {

    private static final MediaType CSV_MEDIA_TYPE = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/trips")
    public ResponseEntity<TripReportResponse> getTripReport(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Long vehicleId,
            @RequestParam(required = false) Long driverId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(reportService.getTripReport(from, to, vehicleId, driverId, authentication));
    }

    @GetMapping("/trips/export")
    public ResponseEntity<byte[]> exportTripReport(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Long vehicleId,
            @RequestParam(required = false) Long driverId,
            Authentication authentication
    ) {
        TripReportResponse report = reportService.getTripReport(from, to, vehicleId, driverId, authentication);
        return csvResponse("trip-report.csv", reportService.exportTripsCsv(report));
    }

    @GetMapping("/utilization")
    public ResponseEntity<UtilizationReportResponse> getUtilizationReport(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Long vehicleId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(reportService.getUtilizationReport(from, to, vehicleId, authentication));
    }

    @GetMapping("/utilization/export")
    public ResponseEntity<byte[]> exportUtilizationReport(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Long vehicleId,
            Authentication authentication
    ) {
        UtilizationReportResponse report = reportService.getUtilizationReport(from, to, vehicleId, authentication);
        return csvResponse("vehicle-utilization-report.csv", reportService.exportUtilizationCsv(report));
    }

    @GetMapping("/geofences")
    public ResponseEntity<GeofenceReportResponse> getGeofenceReport(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Long geofenceId
    ) {
        return ResponseEntity.ok(reportService.getGeofenceReport(from, to, geofenceId));
    }

    @GetMapping("/geofences/export")
    public ResponseEntity<byte[]> exportGeofenceReport(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Long geofenceId
    ) {
        GeofenceReportResponse report = reportService.getGeofenceReport(from, to, geofenceId);
        return csvResponse("geofence-report.csv", reportService.exportGeofencesCsv(report));
    }

    private ResponseEntity<byte[]> csvResponse(String filename, String csvContent) {
        byte[] bytes = csvContent.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(CSV_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(bytes);
    }
}
