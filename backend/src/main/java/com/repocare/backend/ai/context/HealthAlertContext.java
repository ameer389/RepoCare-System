package com.repocare.backend.ai.context;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One owned health alert. {@code reasonCode} selects the localized chat wording; {@code reportDate} is the linked
 * report's date when the alert comes from an owned medical report, otherwise null.
 */
public record HealthAlertContext(
        String alertId,
        String title,
        String message,
        String severity,
        String sourceType,
        String sourceId,
        String status,
        Instant createdAt,
        String reasonCode,
        LocalDate reportDate
) {
    /** Callers without a reason code or linked report date; both stay null. */
    public HealthAlertContext(String alertId, String title, String message, String severity, String sourceType,
            String sourceId, String status, Instant createdAt) {
        this(alertId, title, message, severity, sourceType, sourceId, status, createdAt, null, null);
    }
}
