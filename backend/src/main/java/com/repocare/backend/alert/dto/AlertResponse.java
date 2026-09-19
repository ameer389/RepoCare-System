package com.repocare.backend.alert.dto;

import java.time.Instant;

public record AlertResponse(
        String alertId,
        String reasonCode,
        String title,
        String message,
        String severity,
        String sourceType,
        String sourceId,
        String status,
        Instant createdAt,
        Instant readAt,
        Instant dismissedAt,
        Instant updatedAt
) {
}
