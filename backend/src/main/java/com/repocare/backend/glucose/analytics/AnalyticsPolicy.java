package com.repocare.backend.glucose.analytics;

import java.time.Duration;

/**
 * Thresholds and product heuristics of the deterministic glucose analytics (docs/GLUCOSE_INTELLIGENCE_PHASE5.md).
 *
 * <p>The glucose ranges (54, 70, 180, 250 mg/dL) and the 14-day / 70% sufficiency recommendation follow the
 * International Consensus on Time in Range (Battelino et al., Diabetes Care 2019, doi:10.2337/dci19-0028). GMI uses
 * Bergenstal et al., Diabetes Care 2018 (doi:10.2337/dc18-1581). Everything else here (episode durations, time blocks,
 * recurrence thresholds) is a documented, conservative PRODUCT HEURISTIC, not a clinical definition.
 *
 * @param defaultCadence          sample interval assumed when it cannot be measured (fewer than two readings)
 * @param gapThreshold            an interval longer than this (and longer than three cadences) is a gap, never bridged
 * @param representativeDays      minimum observed days for representative conclusions (GMI, patterns' "none")
 * @param representativeCoverage  minimum sample coverage, percent, for representative conclusions
 * @param episodeMinDuration      a low/high excursion counts as an episode only when it lasts at least this long
 * @param episodeMergeGap         excursions separated by less than this (and no data gap) are one episode
 * @param highEpisodeMgDl         high episode: readings above this value
 * @param lowEpisodeMgDl          low episode: readings below this value
 * @param blockHours              time-of-day block length for recurrence (divides 24)
 * @param blockMinCoverage        a day is eligible for a block when the block's coverage on that day is at least this
 * @param minEligibleDays         fewer eligible days than this: the block has insufficient evidence
 * @param minAffectedDays         a recurring pattern needs episodes on at least this many distinct eligible days
 * @param minAffectedShare        ... and on at least this share of the block's eligible days
 */
public record AnalyticsPolicy(
        Duration defaultCadence,
        Duration gapThreshold,
        int representativeDays,
        double representativeCoverage,
        Duration episodeMinDuration,
        Duration episodeMergeGap,
        double highEpisodeMgDl,
        double lowEpisodeMgDl,
        int blockHours,
        double blockMinCoverage,
        int minEligibleDays,
        int minAffectedDays,
        double minAffectedShare
) {

    public static final String METHODOLOGY_VERSION = "glucose-analytics-1";

    public static final double VERY_LOW_BELOW = 54;
    public static final double LOW_BELOW = 70;
    public static final double IN_RANGE_MAX = 180;
    public static final double HIGH_MAX = 250;

    public static final AnalyticsPolicy DEFAULT = new AnalyticsPolicy(Duration.ofMinutes(5), Duration.ofMinutes(15),
            14, 70.0, Duration.ofMinutes(15), Duration.ofMinutes(15), HIGH_MAX, LOW_BELOW, 3, 70.0, 5, 3, 0.25);

    public AnalyticsPolicy {
        if (blockHours <= 0 || 24 % blockHours != 0) {
            throw new IllegalArgumentException("blockHours must divide 24.");
        }
    }
}
