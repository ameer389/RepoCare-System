package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record HealthSummaryDocument(
        String firestoreDocumentId,
        String uid,
        Integer healthScore,
        String overallStatus,
        String latestSummary,
        String latestReportId,
        LocalDate latestReportDate,
        List<BiomarkerHighlightDocument> latestBiomarkers,
        List<HealthAlertSummaryDocument> activeAlerts,
        List<ConnectedDeviceSummaryDocument> connectedDevices,
        Instant lastSensorSync,
        Instant lastUpdated
) {
}
