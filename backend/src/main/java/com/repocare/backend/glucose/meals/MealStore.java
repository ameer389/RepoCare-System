package com.repocare.backend.glucose.meals;

import com.repocare.backend.glucose.meals.MealModels.EventDecision;
import com.repocare.backend.glucose.meals.MealModels.EventDecisionKind;
import com.repocare.backend.glucose.meals.MealModels.Meal;
import com.repocare.backend.glucose.meals.MealModels.MealLog;
import com.repocare.backend.glucose.meals.MealModels.MealPreferences;
import com.repocare.backend.glucose.meals.MealModels.SourceEventRef;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * Persistence of the meal library, meal logs, source-event decisions and preferences of one user at a time. Every
 * method is scoped by the authenticated uid; documents of another user are never returned or changed. Methods that
 * guard a uniqueness rule (one name per active meal, one log per source event, one log per request id) are atomic.
 */
public interface MealStore {

    /** Upper bound of library entries per user. */
    int MAX_MEALS = 300;

    /** Result of an idempotent create: {@code replayed} when the same request had already been applied. */
    record Created<T>(T value, boolean replayed) {
    }

    /** Another active meal of the user has the same normalized name. */
    class NameTakenException extends RuntimeException {
        private final String existingMealId;

        public NameTakenException(String existingMealId) {
            super("A meal with this name exists.");
            this.existingMealId = existingMealId;
        }

        public String existingMealId() {
            return existingMealId;
        }
    }

    /** The source event already has a decision (another log, or "not a meal"); nothing was written. */
    class EventDecidedException extends RuntimeException {
        private final EventDecision decision;

        public EventDecidedException(EventDecision decision) {
            super("This event already has a decision.");
            this.decision = decision;
        }

        public EventDecision decision() {
            return decision;
        }
    }

    /** The requested change conflicts with the stored state (for example a log that already has a source event). */
    class StateConflictException extends RuntimeException {
        public StateConflictException() {
            super("The request conflicts with the stored state.");
        }
    }

    /** The user already has {@link #MAX_MEALS} meals. */
    class LimitException extends RuntimeException {
        public LimitException() {
            super("Limit reached.");
        }
    }

    List<Meal> meals(String uid);

    Optional<Meal> meal(String uid, String mealId);

    /** Creates a meal, unless an active meal with the same normalized name exists ({@link NameTakenException}). */
    Meal createMeal(String uid, String mealId, String name, Instant now);

    /** Renames and/or archives; renaming onto another active meal's name throws {@link NameTakenException}. */
    Optional<Meal> updateMeal(String uid, String mealId, String name, Boolean archived, Instant now);

    /**
     * Creates a log. When {@code log.logId()} already exists for this user, nothing changes and the stored log is
     * returned as replayed (a retried request). With a source event, the event's decision is written in the same
     * atomic step; if the event already has a decision, {@link EventDecidedException} (or, for the same request, a
     * replay).
     */
    Created<MealLog> createLog(String uid, MealLog log, Instant now);

    Optional<MealLog> log(String uid, String logId);

    /** Logs with {@code from <= eatenAt < to}, newest first, at most {@code limit}. */
    List<MealLog> logs(String uid, Instant from, Instant to, int limit);

    /** Logs of one meal with {@code eatenAt >= from}, newest first, at most {@code limit}. */
    List<MealLog> logsOfMeal(String uid, String mealId, Instant from, int limit);

    /** Applies {@code change} to a stored log atomically; empty when it does not exist. */
    Optional<MealLog> updateLog(String uid, String logId, UnaryOperator<MealLog> change);

    /**
     * Deletes a log and, atomically, the LOGGED decision of its source event, so that the event may be confirmed
     * again. Returns {@code false} when there was no such log.
     */
    boolean deleteLog(String uid, String logId);

    /** Decisions of the given events (keys from {@link #eventKey}); one batched read. */
    Map<String, EventDecision> decisions(String uid, Collection<String> eventKeys);

    /**
     * Records NOT_A_MEAL or SKIPPED for an event that has no decision yet; returns the decision now stored (the earlier
     * one when the event was already decided).
     */
    EventDecision decide(String uid, SourceEventRef event, EventDecisionKind decision, Instant now);

    /**
     * Links an existing log that has no source event to an undecided event, atomically. Throws
     * {@link EventDecidedException} when the event is decided (unless already linked to this log: replay), and
     * {@link StateConflictException} when the log already has another source event. Empty when the log is missing.
     */
    Optional<MealLog> linkEvent(String uid, String logId, SourceEventRef event, Instant now);

    MealPreferences preferences(String uid);

    MealPreferences savePreferences(String uid, boolean promptsEnabled, Instant now);

    /** Stable key of one source event: provider, connection and record key. */
    static String eventKey(SourceEventRef event) {
        return eventKey(event.provider().name(), event.connectionId(), event.recordKey());
    }

    static String eventKey(String provider, String connectionId, String recordKey) {
        return provider + "_" + connectionId + "_" + recordKey;
    }
}
