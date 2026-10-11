package com.repocare.backend.healthsummary.status;

import java.util.List;

/** Overall Status with its attention evidence. {@code attentionItems} is non-empty if and only if ATTENTION. */
public record HealthStatus(OverallStatus overallStatus, List<AttentionItem> attentionItems) {

    public HealthStatus {
        attentionItems = List.copyOf(attentionItems);
        if ((overallStatus == OverallStatus.ATTENTION) == attentionItems.isEmpty()) {
            throw new IllegalArgumentException("attentionItems must be non-empty if and only if status is ATTENTION");
        }
    }
}
