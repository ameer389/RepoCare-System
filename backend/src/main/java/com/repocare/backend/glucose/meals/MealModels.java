package com.repocare.backend.glucose.meals;

import com.repocare.backend.glucose.model.GlucoseProvider;
import java.text.Normalizer;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Stored meal-intelligence state (docs/GLUCOSE_INTELLIGENCE_PHASE6.md §4). Only what the user said and decided is
 * stored; glucose, carbohydrate and insulin values stay in the canonical records and are read on demand.
 */
public final class MealModels {

    private MealModels() {
    }

    /** A reusable, user-owned meal name ("Chicken Shawarma"). Renaming keeps the id, so occurrences follow. */
    public record Meal(String mealId, String name, String normalizedName, boolean archived, Instant createdAt,
            Instant updatedAt) {

        public Meal {
            Objects.requireNonNull(mealId, "mealId");
            Objects.requireNonNull(name, "name");
        }
    }

    /** Where a meal log came from. */
    public enum LogOrigin { MANUAL, SUGGESTION }

    /** Who supplied a carbohydrate amount: copied from a recorded source event, or typed by the user. */
    public enum CarbsOrigin { RECORDED, USER_ENTERED }

    /**
     * The canonical source event a log was confirmed from (or explicitly linked to). The recorded amount and time are
     * kept as evidence of what was confirmed; the canonical record stays the source of truth.
     */
    public record SourceEventRef(GlucoseProvider provider, String connectionId, String recordKey, Instant eventAt,
            Double recordedCarbsGrams) {

        public SourceEventRef {
            Objects.requireNonNull(provider, "provider");
            Objects.requireNonNull(connectionId, "connectionId");
            Objects.requireNonNull(recordKey, "recordKey");
            Objects.requireNonNull(eventAt, "eventAt");
        }
    }

    /** The user's retrospective answer about a meal's observation window. Self-reported; never proof of cause. */
    public enum ContextAnswer {
        /** The user ate something else in the window. */
        ADDITIONAL_FOOD,
        /** The user reports no additional food and no other factor. */
        NO_ADDITIONAL_FOOD,
        /** Something else happened (activity, insulin, illness, device...). */
        OTHER_FACTOR,
        NOT_SURE
    }

    public enum ContextFactor { ACTIVITY, ADDITIONAL_INSULIN, ILLNESS_STRESS, PUMP_SENSOR_ISSUE, OTHER }

    /**
     * @param foodAt            approximate time of the additional food, or {@code null} when the user did not know
     * @param viaQuestion       {@code true} when answered from the automatic follow-up question
     */
    public record MealContext(ContextAnswer answer, Instant foodAt, String description, List<ContextFactor> factors,
            String note, boolean viaQuestion, Instant answeredAt) {

        public MealContext {
            Objects.requireNonNull(answer, "answer");
            factors = factors == null ? List.of() : List.copyOf(factors);
        }
    }

    /** The durable outcome of the one automatic follow-up question of a log. */
    public enum FollowUpState { ANSWERED, SKIPPED }

    /**
     * One occurrence of a meal. {@code eatenAt} is the user-confirmed time; a source event's own time is kept apart
     * in {@code sourceEvent}.
     */
    public record MealLog(String logId, String mealId, Instant eatenAt, Double carbsGrams, CarbsOrigin carbsOrigin,
            String note, LogOrigin origin, SourceEventRef sourceEvent, MealContext context, FollowUpState followUp,
            Instant followUpAt, Instant createdAt, Instant updatedAt) {

        public MealLog {
            Objects.requireNonNull(logId, "logId");
            Objects.requireNonNull(mealId, "mealId");
            Objects.requireNonNull(eatenAt, "eatenAt");
            Objects.requireNonNull(origin, "origin");
            Objects.requireNonNull(createdAt, "createdAt");
            if ((carbsGrams == null) != (carbsOrigin == null)) {
                throw new IllegalArgumentException("carbsOrigin is set exactly when carbsGrams is.");
            }
        }

        public MealLog withMeal(String mealId, Instant eatenAt, Double carbsGrams, CarbsOrigin carbsOrigin,
                String note, Instant now) {
            return new MealLog(logId, mealId, eatenAt, carbsGrams, carbsOrigin, note, origin, sourceEvent, context,
                    followUp, followUpAt, createdAt, now);
        }

        public MealLog withSourceEvent(SourceEventRef event, Instant now) {
            return new MealLog(logId, mealId, eatenAt, carbsGrams, carbsOrigin, note, origin, event, context,
                    followUp, followUpAt, createdAt, now);
        }

        public MealLog withContext(MealContext context, Instant now) {
            FollowUpState state = context != null && context.viaQuestion() ? FollowUpState.ANSWERED : followUp;
            Instant at = context != null && context.viaQuestion() ? now : followUpAt;
            return new MealLog(logId, mealId, eatenAt, carbsGrams, carbsOrigin, note, origin, sourceEvent, context,
                    state, at, createdAt, now);
        }

        public MealLog withFollowUpSkipped(Instant now) {
            return new MealLog(logId, mealId, eatenAt, carbsGrams, carbsOrigin, note, origin, sourceEvent, context,
                    FollowUpState.SKIPPED, now, createdAt, now);
        }
    }

    /** The user's decision about one suggested source event. */
    public enum EventDecisionKind {
        /** Confirmed as (or linked to) a meal log. */
        LOGGED,
        /** The user said it is not a meal (for example a low treatment). The event itself is untouched. */
        NOT_A_MEAL,
        /** Dismissed without an answer. */
        SKIPPED
    }

    /**
     * The durable decision about one source event: never suggested again, and at most one meal log per event.
     *
     * @param logId the log of a {@link EventDecisionKind#LOGGED} decision
     */
    public record EventDecision(GlucoseProvider provider, String connectionId, String recordKey, Instant eventAt,
            EventDecisionKind decision, String logId, Instant decidedAt) {
    }

    public record MealPreferences(boolean promptsEnabled, Instant updatedAt) {
        public static final MealPreferences DEFAULT = new MealPreferences(true, null);
    }

    public static final int MAX_NAME_CHARS = 60;
    public static final int MAX_NOTE_CHARS = 200;
    public static final int MAX_DESCRIPTION_CHARS = 120;

    /**
     * Search and duplicate key: Unicode NFKC, case-folded, Arabic diacritics and tatweel removed, inner whitespace
     * collapsed. Only identical keys count as the same name; similar names are never treated as the same food.
     */
    public static String normalizeName(String name) {
        String text = Normalizer.normalize(name, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        text = text.replaceAll("[\\u064B-\\u065F\\u0670\\u0640]", "");
        return text.trim().replaceAll("\\s+", " ");
    }
}
