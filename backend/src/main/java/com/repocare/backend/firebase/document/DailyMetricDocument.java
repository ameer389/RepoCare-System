package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

/**
 * One metric value set for one user, source, and civil day ({@code healthDailyMetrics}).
 * {@code date} is the provider's civil date (the user's local day).
 */
public record DailyMetricDocument(
        String documentId,
        String uid,
        String source,
        String metric,
        LocalDate date,
        String utcOffset,
        String origin,
        Double value,
        String unit,
        Map<String, Double> values,
        Map<String, String> labels,
        boolean isFinal,
        Instant syncedAt,
        int schemaVersion
) {

    public static final int SCHEMA_VERSION = 1;

    public DailyMetricDocument {
        values = values == null ? Map.of() : Map.copyOf(values);
        labels = labels == null ? Map.of() : Map.copyOf(labels);
    }
}
