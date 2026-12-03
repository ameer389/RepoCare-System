package com.repocare.backend.glucose.analytics;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Response of {@code GET /api/v1/glucose/analytics} (shared/api-contracts/glucose.md, docs/GLUCOSE_INTELLIGENCE_PHASE5.md).
 * Every number is unrounded; clients round for display. Glucose is in mg/dL, percentages are 0–100, and
 * percentage-point differences are plain differences of percentages. Nullable fields are {@code null} when the value
 * cannot be computed honestly (no data, too little data), never zero.
 */
public final class GlucoseAnalyticsDtos {

    private GlucoseAnalyticsDtos() {
    }

    public record AnalyticsResponse(
            String methodologyVersion,
            Instant computedAt,
            Period period,
            SourceSelection source,
            Sufficiency sufficiency,
            Metrics metrics,
            List<Day> days,
            List<Hour> hours,
            Patterns patterns,
            Comparison comparison,
            TreatmentContext treatments,
            MeterContext meter,
            Methodology methodology
    ) {
    }

    /**
     * What was requested and what could be observed.
     *
     * @param startDate   first local date (inclusive)
     * @param endDate     last local date (inclusive)
     * @param from        start of {@code startDate} in {@code timeZone} (inclusive)
     * @param to          start of the day after {@code endDate} (exclusive): {@code [from, to)}
     * @param measureEnd  end of the observable part: the earliest of {@code to}, now and the selected source's
     *                    observed-through time. Coverage never counts time after it.
     * @param partial     {@code measureEnd} is before {@code to}
     * @param anchor      {@code LATEST_DATA} (default window ends on the selected data's last day),
     *                    {@code TODAY} (no data) or {@code EXPLICIT} (dates given)
     */
    public record Period(LocalDate startDate, LocalDate endDate, int days, String timeZone, Instant from,
            Instant to, Instant measureEnd, boolean partial, String anchor) {
    }

    /**
     * Which stored source the CGM metrics use. CGM from different sources is never added together: one source is
     * selected (explicitly, or in {@code AUTO} mode the one with the most countable readings in the period).
     *
     * @param kind      {@code SYNC} or {@code IMPORT}; imported history is never live
     * @param live      {@code true} only for a sync source whose last success is recent
     * @param excluded  other sources that have CGM readings in the period but were not used
     * @param reason    {@code SINGLE_SOURCE}, {@code REQUESTED}, {@code MULTIPLE_SOURCES_NOT_COMBINED} or
     *                  {@code NO_SOURCE}
     */
    public record SourceSelection(String mode, String provider, String sourceId, String kind, boolean live,
            Instant coverageTo, Instant lastSuccessAt, List<ExcludedSource> excluded, String reason) {
    }

    /**
     * A source with CGM readings in the period that was not used. Its readings are never added to the metrics, but what
     * it holds is stated, so that choosing one source does not hide data.
     *
     * @param readingsInSelectedGaps   its readings that fall inside gaps of the selected source (also before the
     *                                 selected source's first reading)
     * @param readingsAfterSelectedEnd its readings after the selected source's observable end ({@code measureEnd})
     */
    public record ExcludedSource(String provider, String sourceId, int cgmReadings, Instant firstReadingAt,
            Instant lastReadingAt, int readingsInSelectedGaps, int readingsAfterSelectedEnd) {
    }

    /**
     * @param status  {@code NO_DATA}, {@code DESCRIPTIVE} (numbers describe these readings only) or
     *                {@code REPRESENTATIVE} (at least {@code requiredDays} days and {@code requiredCoveragePercent}
     *                coverage, the 2019 consensus minimum)
     * @param reasons why the period is not representative: {@code NO_READINGS}, {@code PERIOD_TOO_SHORT},
     *                {@code LOW_COVERAGE}, {@code IRREGULAR_CADENCE}
     * @param observedDays length of {@code [from, measureEnd)} in days
     */
    public record Sufficiency(String status, List<String> reasons, double observedDays, double coveragePercent,
            int requiredDays, double requiredCoveragePercent) {
    }

    /**
     * CGM metrics of the selected source over {@code [from, measureEnd)}.
     *
     * @param firstReadingAt first reading in the period (observed span start), or {@code null}
     * @param lastReadingAt  last reading in the period (observed span end), or {@code null}
     * @param gmiPercent     Glucose Management Indicator; {@code null} unless the period is representative. It is an
     *                       estimate from mean glucose, NOT a laboratory HbA1c.
     * @param gmiSuppressedReason why {@code gmiPercent} is {@code null}, otherwise {@code null}
     * @param tirPercent     sample-based share of readings 70–180 mg/dL inclusive
     * @param tirTimePercent the same, time-weighted
     */
    public record Metrics(int readings, Instant firstReadingAt, Instant lastReadingAt, Double meanMgDl,
            Double sdMgDl, Double cvPercent, Double gmiPercent, String gmiSuppressedReason, Double minMgDl,
            Double maxMgDl, Double tirPercent, Double tbrPercent, Double tarPercent, Double tirTimePercent,
            Double tbrTimePercent, Double tarTimePercent, List<Range> ranges, Cadence cadence, Coverage coverage) {
    }

    /**
     * One of five disjoint ranges: {@code VERY_LOW} &lt;54, {@code LOW} 54–&lt;70, {@code IN_RANGE} 70–180,
     * {@code HIGH} &gt;180–250, {@code VERY_HIGH} &gt;250 mg/dL. A {@code null} bound is unbounded.
     */
    public record Range(String band, Double lowerMgDl, boolean lowerInclusive, Double upperMgDl,
            boolean upperInclusive, int readings, double samplePercent, double minutes, double timePercent) {
    }

    /** @param regular at least 90% of non-gap intervals are within 30 s of the median interval */
    public record Cadence(long seconds, boolean measured, boolean regular) {
    }

    /**
     * @param expectedSlots cadence slots in {@code [from, measureEnd)}: the coverage denominator
     * @param filledSlots   slots holding at least one reading
     * @param gaps          longest gaps first, at most 50; {@code gapCount} is the full number
     */
    public record Coverage(int expectedSlots, int filledSlots, double percent, double gapMinutes, int gapCount,
            List<Gap> gaps) {
    }

    public record Gap(Instant from, Instant to, double minutes) {
    }

    /**
     * One local calendar day (23 or 25 hours on daylight-saving changes).
     *
     * @param status {@code COMPLETE}, {@code PARTIAL} (observation ends during the day) or {@code NOT_OBSERVED}
     */
    public record Day(LocalDate date, Instant from, Instant to, String status, int readings, Double meanMgDl,
            Double sdMgDl, Double cvPercent, Double minMgDl, Double maxMgDl, double tirPercent, double tbrPercent,
            double tarPercent, double veryLowPercent, double veryHighPercent, double coveragePercent) {
    }

    /** Readings whose local clock hour is {@code hour}, over the whole period. Percentiles by linear interpolation. */
    public record Hour(int hour, int readings, Double meanMgDl, Double p25MgDl, Double medianMgDl, Double p75MgDl,
            double tirPercent, double tbrPercent, double tarPercent) {
    }

    /**
     * Historical, rule-based recurrence; never a prediction.
     *
     * @param status {@code DETECTED}, {@code NONE_DETECTED} (every block had enough eligible days) or
     *               {@code INSUFFICIENT_EVIDENCE}
     */
    public record Patterns(String status, int blocks, int blocksWithEvidence, int lowEpisodes, int highEpisodes,
            PatternRules rules, List<PatternFinding> findings) {
    }

    public record PatternRules(double lowBelowMgDl, double highAboveMgDl, double minEpisodeMinutes,
            double mergeWithinMinutes, int blockHours, double blockMinCoveragePercent, int minEligibleDays,
            int minAffectedDays, double minAffectedShare) {
    }

    /**
     * @param kind            {@code LOW} (readings below {@code thresholdMgDl}) or {@code HIGH} (above it)
     * @param blockStartHour  local hour the block starts (inclusive)
     * @param blockEndHour    local hour the block ends (exclusive)
     * @param eligibleDays    days whose block coverage met the rule
     * @param affectedDays    eligible days with an episode starting in the block
     * @param affectedShare   {@code affectedDays / eligibleDays}, 0–1
     */
    public record PatternFinding(String kind, double thresholdMgDl, int blockStartHour, int blockEndHour,
            int eligibleDays, int affectedDays, double affectedShare, int episodes, double medianEpisodeMinutes,
            List<LocalDate> affectedDates, List<LocalDateTime> episodeOnsets) {
    }

    /**
     * The equal-length period immediately before, from the same source.
     *
     * @param status {@code COMPARED}, {@code COMPARED_WITH_LIMITATIONS} (either period not representative) or
     *               {@code NO_PRIOR_DATA}
     */
    public record Comparison(String status, LocalDate previousStartDate, LocalDate previousEndDate,
            PeriodSummary current, PeriodSummary previous, Deltas deltas) {
    }

    public record PeriodSummary(int readings, double coveragePercent, String sufficiency, Double meanMgDl,
            Double sdMgDl, Double cvPercent, Double gmiPercent, Double tirPercent, Double tbrPercent,
            Double tarPercent, Double veryLowPercent, Double veryHighPercent) {
    }

    /**
     * Current minus previous. {@code meanMgDl}/{@code sdMgDl} are absolute mg/dL differences; {@code *Pp} fields are
     * percentage points. {@code gmiPp} only when both periods are representative.
     */
    public record Deltas(Double meanMgDl, Double sdMgDl, Double cvPp, Double gmiPp, Double tirPp, Double tbrPp,
            Double tarPp, Double veryLowPp, Double veryHighPp) {
    }

    /**
     * Insulin and carbohydrates as CONTEXT only, per source, over {@code [from, to)}. Basal and daily totals are not
     * available, so {@code insulinComplete} is always {@code false}: bolus units are never a total daily dose.
     *
     * @param combined {@code null} when more than one source has treatments ({@code combinedUnavailableReason})
     */
    public record TreatmentContext(boolean insulinComplete, List<SourceTreatments> sources,
            TreatmentTotals combined, String combinedUnavailableReason) {
    }

    public record SourceTreatments(String provider, String sourceId, TreatmentTotals totals) {
    }

    /**
     * @param deliveredBoluses        countable boluses with a delivered amount
     * @param otherInsulinRecords     countable insulin records that are not delivered boluses (programmed, unspecified,
     *                                non-bolus); never added to {@code deliveredBolusUnits}
     * @param excludedRecords         stored records not counted (duplicates, conflicts, deleted, superseded)
     */
    public record TreatmentTotals(int deliveredBoluses, double deliveredBolusUnits, int carbEntries,
            double carbGrams, int otherInsulinRecords, int excludedRecords) {
    }

    /** Fingerstick readings are counted apart and never enter CGM metrics. */
    public record MeterContext(int readings) {
    }

    /**
     * @param statistics  {@code SAMPLE_COUNT}: mean, SD, CV, GMI weight each reading once
     * @param ranges      {@code SAMPLE_COUNT}, with time-weighted values beside them
     * @param coverage    {@code CADENCE_SLOTS}
     */
    public record Methodology(String statistics, String ranges, String coverage, String gapRule,
            List<String> references) {
    }
}
