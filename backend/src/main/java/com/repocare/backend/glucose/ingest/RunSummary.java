package com.repocare.backend.glucose.ingest;

import java.time.Instant;
import java.util.Map;

/**
 * Counts of one ingestion run, saved as the collection's {@code lastRun}. Holds no health values and no source ids.
 *
 * @param coverageFrom earliest record time stored or confirmed by this run, or {@code null}
 * @param coverageTo   latest record time stored or confirmed by this run, or {@code null}
 * @param error        a short failure category (never a raw exception message), or {@code null}
 */
public record RunSummary(
        Instant at,
        IngestionStatus status,
        int received,
        int accepted,
        int updated,
        int duplicate,
        int stale,
        int conflicting,
        int rejected,
        int failed,
        int failedBuckets,
        Map<String, Integer> rejectionReasons,
        Instant coverageFrom,
        Instant coverageTo,
        String error
) {

    public RunSummary {
        rejectionReasons = rejectionReasons == null ? Map.of() : Map.copyOf(rejectionReasons);
    }
}
