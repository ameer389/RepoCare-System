package com.repocare.backend.sensor.medtronic.dto;

import java.time.Instant;
import java.util.List;

/**
 * Medtronic glucose read/sync responses for the Medtronic Devices page. Every value is a stored CareLink reading or a
 * statistic computed from stored readings only — nothing is interpolated, smoothed or filled. No tokens, CareLink
 * username or account identifiers.
 */
public final class MedtronicGlucoseResponses {

    private MedtronicGlucoseResponses() {
    }

    /**
     * @param direction CareLink's reported trend for exactly this reading ({@code TripleUp} … {@code TripleDown}), or
     *                  {@code null} when CareLink reported none — never inferred
     */
    public record GlucoseReadingResponse(Instant recordedAt, double value, String unit, String direction) {
    }

    /**
     * @param reading    the newest stored reading in the last 7 days, or {@code null}
     * @param stale      {@code true} when the newest reading is older than 15 minutes (or there is none)
     * @param ageMinutes whole minutes since {@code reading.recordedAt}, or {@code null}
     */
    public record LatestGlucoseResponse(
            String source,
            GlucoseReadingResponse reading,
            boolean stale,
            Long ageMinutes,
            Instant lastSyncAt
    ) {
    }

    /**
     * @param period   {@code 3h}, {@code 6h}, {@code 12h} or {@code 24h}
     * @param readings ascending by {@code recordedAt}; {@code direction} only on the reading CareLink reported it for
     */
    public record GlucoseHistoryResponse(
            String source,
            String period,
            Instant from,
            Instant to,
            String unit,
            List<GlucoseReadingResponse> readings,
            GlucoseStatistics statistics
    ) {
    }

    /**
     * Computed over the stored readings in the window. Percentages are of readings (not time) and are {@code null}
     * when there are no readings.
     *
     * @param coveragePercent readings present vs. the 5-minute CGM cadence for the window, capped at 100
     */
    public record GlucoseStatistics(
            int count,
            Double min,
            Double max,
            Double average,
            Double standardDeviation,
            Double belowRangePercent,
            Double inRangePercent,
            Double aboveRangePercent,
            int rangeLowMgDl,
            int rangeHighMgDl,
            Double coveragePercent,
            GlucoseReadingResponse first,
            GlucoseReadingResponse last
    ) {
    }

    /**
     * @param result {@code SUCCESS} (new or corrected readings stored), {@code NO_NEW_DATA} (all already stored),
     *               {@code NO_DATA} (CareLink returned no usable reading) or {@code UPSTREAM_STALE} (CareLink's data is
     *               older than 20 minutes — nothing new is shown as fresh)
     * @param staleSkipped readings whose stored value came from a fetch that started after this one; the newer
     *                     stored value was kept
     */
    public record MedtronicSyncResponse(
            String result,
            int received,
            int accepted,
            int rejected,
            int added,
            int updated,
            int unchanged,
            int staleSkipped,
            Instant newestReadingAt,
            Instant syncedAt
    ) {
    }
}
