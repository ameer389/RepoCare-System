package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * A sleep or exercise session ({@code healthSessions}).
 */
public record HealthSessionDocument(
        String documentId,
        String uid,
        String source,
        String sessionType,
        String externalId,
        String origin,
        Instant startTime,
        Instant endTime,
        String utcOffset,
        Double durationMinutes,
        Instant providerUpdatedAt,
        Map<String, Double> summary,
        Map<String, String> labels,
        List<Stage> stages,
        DataProvenance provenance,
        Instant syncedAt,
        int schemaVersion
) {

    public static final int SCHEMA_VERSION = 1;
    public static final String TYPE_SLEEP = "SLEEP";
    public static final String TYPE_EXERCISE = "EXERCISE";

    public HealthSessionDocument {
        summary = summary == null ? Map.of() : Map.copyOf(summary);
        labels = labels == null ? Map.of() : Map.copyOf(labels);
        stages = stages == null ? List.of() : List.copyOf(stages);
    }

    public record Stage(String stage, long startOffsetSeconds, long durationSeconds) {
    }
}
