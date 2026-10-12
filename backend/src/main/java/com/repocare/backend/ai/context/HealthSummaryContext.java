package com.repocare.backend.ai.context;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record HealthSummaryContext(
        Integer healthScore,
        List<ScoreBasisItemContext> scoreBasis,
        String overallStatus,
        List<AttentionItemContext> attentionItems,
        String latestSummary,
        String latestReportId,
        LocalDate latestReportDate,
        List<BiomarkerHighlightContext> latestBiomarkers,
        List<HealthAlertContext> activeAlerts,
        List<DeviceSummaryContext> connectedDevices,
        Instant lastSensorSync,
        Instant lastUpdated
) {
    /** Convenience for callers without score basis or attention items; both stay empty. */
    public HealthSummaryContext(Integer healthScore, String overallStatus, String latestSummary,
            String latestReportId, LocalDate latestReportDate, List<BiomarkerHighlightContext> latestBiomarkers,
            List<HealthAlertContext> activeAlerts, List<DeviceSummaryContext> connectedDevices,
            Instant lastSensorSync, Instant lastUpdated) {
        this(healthScore, List.of(), overallStatus, List.of(), latestSummary, latestReportId, latestReportDate,
                latestBiomarkers, activeAlerts, connectedDevices, lastSensorSync, lastUpdated);
    }
}
