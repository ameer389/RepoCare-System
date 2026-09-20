package com.repocare.backend.alert;

public record HealthAlertCreationRequest(
        String uid,
        String reasonCode,
        String title,
        String message,
        String severity,
        String sourceType,
        String sourceId
) {
}
