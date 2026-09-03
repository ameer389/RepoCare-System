package com.repocare.backend.ai.context;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record HealthSummaryContext(
        Integer healthScore,
        String overallStatus,
        String latestSummary,
        String latestReportId,
        LocalDate latestReportDate,
        List<BiomarkerHighlightContext> latestBiomarkers,
        List<HealthAlertContext> activeAlerts,
        List<DeviceSummaryContext> connectedDevices,
        Instant lastSensorSync,
        Instant lastUpdated
) {
}
