package com.repocare.backend.glucose.meals;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Requests and responses of {@code /api/v1/glucose/meals/**} (shared/api-contracts/glucose-meals.md). Also the typed,
 * read-only seam other backend features may consume later: every observation carries its source, interval, data
 * quality and context flags. Values are unrounded; glucose in mg/dL; times are UTC instants. A value that is not known
 * is {@code null}, never zero.
 */
public final class MealDtos {

    private MealDtos() {
    }

    // ------------------------------------------------------------------ requests

    public record CreateMealRequest(String name) {
    }

    public record UpdateMealRequest(String name, Boolean archived) {
    }

    /**
     * @param requestId       client-generated id (8-40 letters, digits or hyphens); repeating it never creates a second
     *                        log and returns the stored one
     * @param suggestionToken a suggestion's token when confirming a recorded carbohydrate event, else {@code null}
     */
    public record CreateLogRequest(String requestId, String mealId, Instant eatenAt, Double carbsGrams, String note,
            String suggestionToken) {
    }

    /** Only the given fields change; {@code clearCarbs} / {@code clearNote} remove a value. */
    public record UpdateLogRequest(String mealId, Instant eatenAt, Double carbsGrams, Boolean clearCarbs, String note,
            Boolean clearNote) {
    }

    /**
     * @param answer      ADDITIONAL_FOOD, NO_ADDITIONAL_FOOD, OTHER_FACTOR or NOT_SURE
     * @param foodAt      approximate time of additional food, or {@code null} (unknown)
     * @param viaQuestion {@code true} when answering the automatic question
     */
    public record ContextRequest(String answer, Instant foodAt, String description, List<String> factors,
            String note, Boolean viaQuestion) {
    }

    /** {@code decision}: NOT_A_MEAL or SKIPPED. */
    public record DecisionRequest(String decision) {
    }

    public record LinkRequest(String logId) {
    }

    public record PreferencesRequest(Boolean promptsEnabled) {
    }

    // ------------------------------------------------------------------ library and logs

    public record MealView(String mealId, String name, boolean archived, Instant createdAt) {
    }

    public record MealsResponse(List<MealView> meals) {
    }

    /**
     * @param sourceEventAt   the recorded event's own time, kept apart from {@code eatenAt}
     * @param carbsOrigin     RECORDED (copied from a recorded event) or USER_ENTERED; {@code null} when unknown
     */
    public record LogView(String logId, String mealId, String mealName, boolean mealArchived, Instant eatenAt,
            Double carbsGrams, String carbsOrigin, String note, String origin, String sourceProvider,
            Instant sourceEventAt, Double recordedCarbsGrams, ContextView context, String followUp,
            Instant createdAt) {
    }

    public record LogsResponse(Instant from, Instant to, List<LogView> logs, boolean truncated) {
    }

    /** @param replayed the same request id had already created this log */
    public record CreatedLogResponse(LogView log, boolean replayed) {
    }

    public record ContextView(String answer, Instant foodAt, String description, List<String> factors, String note,
            boolean viaQuestion, Instant answeredAt) {
    }

    // ------------------------------------------------------------------ prompts

    /**
     * A recent recorded carbohydrate event that may be a meal. The amount is recorded carbohydrate, not verified
     * nutrition.
     *
     * @param token           opaque reference for confirming, linking or dismissing
     * @param linkCandidate   a unique manual log near the event that it may belong to, or {@code null}
     */
    public record SuggestionView(String token, String provider, Instant eventAt, double carbsGrams,
            LogView linkCandidate) {
    }

    /**
     * One retrospective question about a recent logged meal with a sustained excursion.
     *
     * @param kind HIGH (above 250 mg/dL for at least 15 min) or LOW (below 70 mg/dL for at least 15 min)
     */
    public record QuestionView(String logId, String mealName, Instant eatenAt, String kind, Instant from, Instant to,
            Instant expiresAt) {
    }

    public record PromptsResponse(boolean promptsEnabled, List<SuggestionView> suggestions, QuestionView question) {
    }

    public record PreferencesResponse(boolean promptsEnabled) {
    }

    // ------------------------------------------------------------------ response

    public record PointView(Instant at, double mgDl, double offsetMinutes) {
    }

    /**
     * @param status    PENDING, AVAILABLE or MISSING (no reading within the tolerance)
     * @param exclusion why it is not in the primary comparable group, or {@code null} when comparable
     */
    public record MilestoneView(int hour, Instant target, String status, PointView sample, Double deltaMgDl,
            String exclusion) {
    }

    public record SegmentView(Instant from, Instant to, double minutes, int readings, PointView peak,
            Double peakDeltaMgDl, PointView low, Double lowDeltaMgDl, double coveragePercent, int gapCount,
            double gapMinutes, boolean sustainedHigh, boolean sustainedLow) {
    }

    public record ExcludedSourceView(String provider, String sourceId, int readings) {
    }

    /**
     * Recorded insulin of one source near the meal: context only, never a total or a dose evaluation.
     *
     * @param mealLinkedBoluses delivered boluses recorded as meal boluses within 30 min of the meal, or recorded on the
     *                          confirmed carbohydrate event itself
     * @param otherBoluses      other delivered boluses in the window (for example automatic corrections)
     */
    public record InsulinView(String provider, String sourceId, int mealLinkedBoluses, double mealLinkedUnits,
            int otherBoluses, double otherUnits) {
    }

    /**
     * @param measurement   AWAITING_DATA, PARTIAL, AVAILABLE or INSUFFICIENT
     * @param context       NO_KNOWN_OVERLAP, KNOWN_OVERLAP, UNKNOWN_CONTEXT or USER_REPORTED_FACTORS
     * @param full          observations over the whole observed part of the 4-hour window
     * @param usable        the observed part before the next intake, when one lies inside the window
     * @param insulinComplete always {@code false}: basal and unrecorded insulin are not known
     */
    public record ResponseView(String methodologyVersion, LogView log, String provider, String sourceId,
            List<ExcludedSourceView> excludedSources, Instant windowEnd, Instant observedThrough, String measurement,
            List<String> measurementReasons, PointView baseline, Double preTrendMgDl, List<MilestoneView> milestones,
            SegmentView full, SegmentView usable, Instant nextIntakeAt, String nextIntakeKind, boolean priorIntake,
            boolean unknownTimeIntake, String context, boolean userReportedNoAdditionalFood,
            boolean userReportedFactors, String sourceEvidence, List<InsulinView> insulin, boolean insulinComplete,
            List<PointView> curve, QuestionView question) {
    }

    // ------------------------------------------------------------------ comparison

    public record OccurrenceView(String logId, Instant eatenAt, Double carbsGrams, String provider,
            String measurement, String context, boolean userReportedNoAdditionalFood, PointView baseline,
            List<MilestoneView> milestones, SegmentView full, boolean sustainedHigh, boolean sustainedLow,
            boolean eligibleForRecurrence) {
    }

    /**
     * @param n                      comparable observations at this hour
     * @param noAdditionalFoodReported of those, how many the user explicitly reported "no additional food" for
     * @param excluded               excluded observations by reason
     */
    public record HourStats(int hour, int n, int noAdditionalFoodReported, Double meanMgDl, Double meanDeltaMgDl,
            Double minMgDl, Double maxMgDl, Map<String, Integer> excluded) {
    }

    public record CurveView(String logId, Instant eatenAt, String context, List<PointView> points) {
    }

    /**
     * @param status       RECURRING, NOT_RECURRING or INSUFFICIENT_EVIDENCE (fewer than the minimum eligible occurrences)
     * @param affected     numerator: eligible occurrences with a sustained excursion of this kind
     * @param eligible     denominator: analysed occurrences with a complete window and every milestone comparable
     * @param horizonHours the observation horizon every eligible occurrence was observed over (the full window)
     * @param notEligible  analysed occurrences left out of the denominator, by reason: a milestone exclusion
     *                     (AFTER_NEXT_INTAKE, PRIOR_INTAKE, UNKNOWN_CONTEXT, REPORTED_FACTOR, LOW_COVERAGE, ...) or
     *                     MEASUREMENT_PARTIAL / MEASUREMENT_INSUFFICIENT / MEASUREMENT_AWAITING_DATA
     */
    public record RecurrenceView(String kind, String status, int affected, int eligible, double minShare,
            int minAffected, int minEligible, List<String> affectedLogIds, List<Instant> affectedDates,
            int noAdditionalFoodReported, int horizonHours, Map<String, Integer> notEligible) {
    }

    /**
     * @param carbGroup           SIMILAR_CARBS (reference ± tolerance, inclusive) or CARBS_NOT_RECORDED
     * @param outsideGroup        occurrences of this meal not in the group (different or unknown carbohydrate)
     * @param notAnalyzed         group members beyond the analysis cap (oldest)
     * @param status              COMPARED or INSUFFICIENT (no hour with at least the minimum comparable observations)
     */
    public record ComparisonResponse(String methodologyVersion, String mealId, String mealName,
            String referenceLogId, String carbGroup, Double referenceCarbsGrams, Double carbsFrom, Double carbsTo,
            Instant historyFrom, Instant historyTo, int groupSize, int analyzed, int notAnalyzed, int outsideGroup,
            String status, List<HourStats> hours, List<OccurrenceView> occurrences, List<CurveView> curves,
            List<RecurrenceView> recurrence) {
    }
}
