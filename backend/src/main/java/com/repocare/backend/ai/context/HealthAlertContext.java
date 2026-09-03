package com.repocare.backend.ai.context;

import java.time.Instant;

public record HealthAlertContext(
        String alertId,
        String title,
        String message,
        String severity,
        String sourceType,
        String sourceId,
        String status,
        Instant createdAt
) {
}
