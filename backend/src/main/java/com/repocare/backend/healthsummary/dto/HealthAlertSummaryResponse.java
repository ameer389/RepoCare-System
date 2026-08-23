package com.repocare.backend.healthsummary.dto;

public record HealthAlertSummaryResponse(
        String alertId,
        String title,
        String message,
        String severity,
        String sourceType,
        String sourceId
) {
}
