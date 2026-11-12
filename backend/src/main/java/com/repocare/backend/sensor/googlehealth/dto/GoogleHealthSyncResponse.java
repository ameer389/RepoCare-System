package com.repocare.backend.sensor.googlehealth.dto;

import java.time.Instant;
import java.util.List;

/**
 * Outcome of one synchronization.
 *
 * @param result         {@code SUCCESS}, {@code PARTIAL} (time or request budget reached, or some metrics failed; the
 *                       next sync continues from per-metric checkpoints), or {@code SKIPPED_RECENT} (app-open sync
 *                       within the minimum interval)
 * @param pendingMetrics metrics that will continue on the next sync
 * @param failedMetrics  metrics that failed in this run (see {@code GET /status} for availability)
 * @param storedRecords  documents written in this run (buckets, daily values, sessions)
 */
public record GoogleHealthSyncResponse(
        String result,
        Instant lastSyncAt,
        List<String> syncedMetrics,
        List<String> pendingMetrics,
        List<String> failedMetrics,
        long storedRecords
) {
}
