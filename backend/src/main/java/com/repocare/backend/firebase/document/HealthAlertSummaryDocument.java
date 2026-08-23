package com.repocare.backend.firebase.document;

public record HealthAlertSummaryDocument(
        String alertId,
        String title,
        String message,
        String severity,
        String sourceType,
        String sourceId
) {
}
