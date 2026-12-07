package com.repocare.backend.glucose.meals;

import java.time.Duration;

/**
 * Thresholds of the meal response analysis (shared/api-contracts/glucose-meals.md). Every value here is a documented,
 * conservative PRODUCT HEURISTIC, not a clinical standard. The glucose thresholds of sustained excursions reuse the
 * analytics rules of {@code PatternDetector} (below 70 / above 250 mg/dL for at least 15 minutes, no bridging of gaps).
 *
 * @param window              fixed observation window after the confirmed meal time (all meals)
 * @param priorWindow         look-back for earlier intake that may still affect this meal
 * @param baselineTolerance   pre-meal glucose: the closest reading at or before the meal within this time
 * @param milestoneTolerance  +1h..+4h: the nearest reading within this time of the target
 * @param trendOffset         short pre-meal trend: baseline minus the reading this long before it (same tolerance)
 * @param minCoveragePercent  a completed segment counts as measured when at least this share of slots hold a reading
 * @param sameMealRadius      an unlinked carbohydrate event this close to the meal time may be this meal's own entry
 * @param approximateMargin   an additional-food time the user marked approximate is moved earlier by this much
 * @param mealBolusRadius     a recorded meal bolus this close to the meal time is shown as meal-linked evidence
 * @param carbTolerance       comparison group: recorded carbohydrates within this many grams of the reference
 * @param comparisonHistory   comparison and recurrence only look back this far
 * @param comparisonMax       at most this many occurrences of a meal are analysed for a comparison
 * @param curvesMax           at most this many curves are returned for a comparison
 * @param minComparable       fewer comparable observations than this: no aggregate
 * @param recurrenceMinEligible  recurrence needs at least this many eligible occurrences
 * @param recurrenceMinAffected  ... with a sustained excursion in at least this many of them
 * @param recurrenceMinShare     ... and in at least this share of them
 * @param suggestionLookback  only carbohydrate events this recent are suggested
 * @param suggestionsShown    at most this many suggestions are returned at once
 * @param linkCandidateRadius a manual log this close to a suggested event is offered for linking (if unique)
 * @param recentLogging       a follow-up question is only asked when the log was created within this time of the meal
 * @param questionExpiry      a follow-up question expires this long after its observation segment ends
 * @param minQuestionSegment  a segment shorter than this (before a next meal) is not evaluated for a question
 */
public record MealPolicy(
        Duration window,
        Duration priorWindow,
        Duration baselineTolerance,
        Duration milestoneTolerance,
        Duration trendOffset,
        double minCoveragePercent,
        Duration sameMealRadius,
        Duration approximateMargin,
        Duration mealBolusRadius,
        double carbTolerance,
        Duration comparisonHistory,
        int comparisonMax,
        int curvesMax,
        int minComparable,
        int recurrenceMinEligible,
        int recurrenceMinAffected,
        double recurrenceMinShare,
        Duration suggestionLookback,
        int suggestionsShown,
        Duration linkCandidateRadius,
        Duration recentLogging,
        Duration questionExpiry,
        Duration minQuestionSegment
) {

    public static final String METHODOLOGY_VERSION = "meal-response-2";

    public static final MealPolicy DEFAULT = new MealPolicy(Duration.ofHours(4), Duration.ofHours(4),
            Duration.ofMinutes(15), Duration.ofMinutes(10), Duration.ofMinutes(30), 70.0, Duration.ofMinutes(30),
            Duration.ofMinutes(30), Duration.ofMinutes(30), 10.0, Duration.ofDays(180), 12, 3, 2, 3, 3, 0.6,
            Duration.ofHours(24), 3, Duration.ofMinutes(90), Duration.ofHours(6), Duration.ofHours(24),
            Duration.ofHours(1));
}
