package com.repocare.backend.glucose.analytics;

import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Deltas;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Metrics;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Patterns;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Period;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Sufficiency;
import java.time.Instant;
import java.util.List;

/**
 * Response of {@code GET /api/v1/glucose/analytics/compare} (shared/api-contracts/glucose.md). Two equal-length periods
 * of ONE logical CGM source, computed with the same methodology as {@code GET /api/v1/glucose/analytics}. Differences are always A minus B. Every number is unrounded; nullable values are {@code null}
 * when they cannot be computed honestly, never zero.
 */
public final class GlucoseComparisonDtos {

    private GlucoseComparisonDtos() {
    }

    /**
     * @param mode    {@code AUTOMATIC} (A = the newest period, B = the equal period immediately before it) or
     *                {@code CUSTOM} (two independent start dates)
     * @param status  {@code COMPARED} (both periods representative, no limitation), {@code COMPARED_WITH_LIMITATIONS}
     *                (see {@code notes}) or {@code NO_COMMON_SOURCE} (no single source has readings in both periods)
     * @param deltas  A minus B, or {@code null} without a common source
     * @param notes   deterministic, typed observations and limitations for a localized factual summary
     * @param patternChanges recurring time-of-day patterns found in at least one period, with each period's evidence
     */
    public record PeriodComparisonResponse(
            String methodologyVersion,
            Instant computedAt,
            String mode,
            int days,
            String timeZone,
            String status,
            ComparisonSource source,
            List<SourceCandidate> candidates,
            PeriodResult a,
            PeriodResult b,
            Deltas deltas,
            List<ComparisonNote> notes,
            List<PatternChange> patternChanges,
            NoteRules rules
    ) {
    }

    /**
     * The one logical source both periods use: provider AND source (connection) id. Never spliced or combined.
     *
     * @param mode   requested selection: {@code AUTO}, {@code NIGHTSCOUT} or {@code CARELINK_CSV}
     * @param requestedSourceId the explicitly requested source id, or {@code null}
     * @param kind   {@code SYNC} or {@code IMPORT} (imported history is never live)
     * @param reason {@code SINGLE_COMMON_SOURCE}, {@code BEST_COMMON_SOURCE} (several sources had data in both periods;
     *               the one with the highest coverage in its weaker period was chosen), {@code REQUESTED},
     *               {@code NO_COMMON_SOURCE} or {@code REQUESTED_SOURCE_INCOMPLETE} (the requested source lacks
     *               readings in a period; no other source is used instead)
     */
    public record ComparisonSource(String mode, String requestedSourceId, String provider, String sourceId,
            String kind, String reason) {
    }

    /**
     * A stored source considered for the comparison, with what it holds in each period.
     *
     * @param common   it has countable CGM readings in both periods
     * @param selected it is the source of the comparison
     * @param coverageA sample coverage of period A, percent of its observable time ({@code null} without readings)
     */
    public record SourceCandidate(String provider, String sourceId, String kind, int readingsA, int readingsB,
            Double coverageA, Double coverageB, boolean common, boolean selected) {
    }

    /**
     * One of the two periods.
     *
     * @param label  {@code A} (selected) or {@code B} (reference)
     * @param period requested dates, half-open instants and the observable end; {@code anchor} is
     *               {@code LATEST_DATA}, {@code TODAY}, {@code PRECEDING} (automatic B) or {@code EXPLICIT}
     * @param requestedCoveragePercent filled cadence slots over the WHOLE requested period (unobserved time counts as
     *               missing), beside {@code metrics.coverage.percent} which covers only the observable part
     * @param sufficiency/metrics/patterns {@code null} without a common source
     */
    public record PeriodResult(String label, Period period, Sufficiency sufficiency, Metrics metrics,
            DayCounts dayCounts, Double requestedCoveragePercent, Patterns patterns, int meterReadings) {
    }

    /**
     * Local calendar days of the period.
     *
     * @param withReadings    days with at least one CGM reading of the source
     * @param withoutReadings observable days without any reading
     * @param notObserved     days after the observable end (today's future hours, or after an import ends)
     * @param partial         days whose observation ends during the day
     */
    public record DayCounts(int requested, int withReadings, int withoutReadings, int notObserved, int partial) {
    }

    /**
     * One deterministic statement. {@code a}/{@code b} are the two periods' values and {@code difference} is A minus
     * B, in the unit of the code (percent / percentage points, days).
     *
     * <p>Change codes: {@code TIR_ROSE}, {@code TIR_FELL}, {@code TIR_SIMILAR}, {@code TBR_ROSE}, {@code TBR_FELL},
     * {@code VERY_LOW_ROSE}. Limitation codes ({@code period} names the affected period, or {@code null} for both):
     * {@code NOT_REPRESENTATIVE}, {@code LOW_COVERAGE}, {@code FEWER_DAYS_OBSERVED}, {@code COVERAGE_DIFFERS},
     * {@code PARTIAL_PERIOD}, {@code IRREGULAR_CADENCE}.
     */
    public record ComparisonNote(String code, String period, Double a, Double b, Double difference) {
    }

    /** A recurring pattern ({@link PatternDetector} rules) in one time block, found in at least one period. */
    public record PatternChange(String kind, double thresholdMgDl, int blockStartHour, int blockEndHour,
            PatternEvidence a, PatternEvidence b) {
    }

    /**
     * @param status {@code DETECTED}, {@code NOT_DETECTED} (the block had enough eligible days and no recurring
     *               pattern) or {@code INSUFFICIENT_EVIDENCE} (too few eligible days to say)
     * @param affectedDays/affectedShare only when {@code DETECTED}
     */
    public record PatternEvidence(String status, int eligibleDays, Integer affectedDays, Double affectedShare) {
    }

    /**
     * The wording thresholds of the notes (product heuristics; numbers are always shown in full beside them).
     *
     * @param similarTirPp          |ΔTIR| below this is described as similar
     * @param lowsChangePp          a below-range change is mentioned from this many percentage points (one display
     *                              decimal), so that even a small rise in lows is never hidden
     * @param coverageDifferencePp  coverage differing by at least this much is a limitation
     * @param observedDaysDifference observed spans differing by at least this many days are a limitation
     */
    public record NoteRules(double similarTirPp, double lowsChangePp, double coverageDifferencePp,
            double observedDaysDifference, double lowCoveragePercent) {
    }
}
