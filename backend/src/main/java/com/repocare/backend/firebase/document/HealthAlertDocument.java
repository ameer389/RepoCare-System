package com.repocare.backend.firebase.document;

import java.time.Instant;

public record HealthAlertDocument(
        String firestoreDocumentId,
        String uid,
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
