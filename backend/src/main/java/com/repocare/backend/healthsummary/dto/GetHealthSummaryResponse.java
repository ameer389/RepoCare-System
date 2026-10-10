package com.repocare.backend.healthsummary.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record GetHealthSummaryResponse(
        Integer healthScore,
        List<ScoreBasisItemResponse> scoreBasis,
        String overallStatus,
        List<AttentionItemResponse> attentionItems,
        String latestSummary,
        String latestReportId,
        LocalDate latestReportDate,
        List<BiomarkerHighlightResponse> latestBiomarkers,
        List<HealthAlertSummaryResponse> activeAlerts,
        List<ConnectedDeviceSummaryResponse> connectedDevices,
        Instant lastSensorSync,
        Instant lastUpdated
) {
}
