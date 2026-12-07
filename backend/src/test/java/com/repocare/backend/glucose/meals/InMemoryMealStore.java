package com.repocare.backend.glucose.meals;

import com.repocare.backend.glucose.meals.MealModels.EventDecision;
import com.repocare.backend.glucose.meals.MealModels.EventDecisionKind;
import com.repocare.backend.glucose.meals.MealModels.Meal;
import com.repocare.backend.glucose.meals.MealModels.MealLog;
import com.repocare.backend.glucose.meals.MealModels.MealPreferences;
import com.repocare.backend.glucose.meals.MealModels.SourceEventRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * In-memory {@link MealStore} with the same rules as the Firestore store: every method is atomic (synchronized) and
 * scoped by uid. Used by unit tests; the emulator IT covers the Firestore implementation.
 */
public class InMemoryMealStore implements MealStore {

    private final Map<String, Meal> meals = new HashMap<>();
    private final Map<String, MealLog> logs = new HashMap<>();
    private final Map<String, EventDecision> events = new HashMap<>();
    private final Map<String, MealPreferences> preferences = new HashMap<>();

    private static String key(String uid, String id) {
        return uid + "/" + id;
    }

    private List<Meal> mealsOf(String uid) {
        return meals.entrySet().stream().filter(e -> e.getKey().startsWith(uid + "/")).map(Map.Entry::getValue)
                .toList();
    }

    @Override
    public synchronized List<Meal> meals(String uid) {
        List<Meal> list = new ArrayList<>(mealsOf(uid));
        list.sort(Comparator.comparing(Meal::normalizedName).thenComparing(Meal::mealId));
        return list;
    }

    @Override
    public synchronized Optional<Meal> meal(String uid, String mealId) {
        return Optional.ofNullable(meals.get(key(uid, mealId)));
    }

    @Override
    public synchronized Meal createMeal(String uid, String mealId, String name, Instant now) {
        String normalized = MealModels.normalizeName(name);
        for (Meal meal : mealsOf(uid)) {
            if (!meal.archived() && meal.normalizedName().equals(normalized)) {
                throw new NameTakenException(meal.mealId());
            }
        }
        if (mealsOf(uid).size() >= MAX_MEALS) {
            throw new LimitException();
        }
        Meal meal = new Meal(mealId, name, normalized, false, now, now);
        meals.put(key(uid, mealId), meal);
        return meal;
    }

    @Override
    public synchronized Optional<Meal> updateMeal(String uid, String mealId, String name, Boolean archived,
            Instant now) {
        Meal current = meals.get(key(uid, mealId));
        if (current == null) {
            return Optional.empty();
        }
        String newName = name == null ? current.name() : name;
        boolean newArchived = archived == null ? current.archived() : archived;
        String normalized = MealModels.normalizeName(newName);
        if (!newArchived) {
            for (Meal other : mealsOf(uid)) {
                if (!other.mealId().equals(mealId) && !other.archived() && other.normalizedName().equals(normalized)) {
                    throw new NameTakenException(other.mealId());
                }
            }
        }
        Meal updated = new Meal(mealId, newName, normalized, newArchived, current.createdAt(), now);
        meals.put(key(uid, mealId), updated);
        return Optional.of(updated);
    }

    @Override
    public synchronized Created<MealLog> createLog(String uid, MealLog log, Instant now) {
        MealLog existing = logs.get(key(uid, log.logId()));
        if (existing != null) {
            return new Created<>(existing, true);
        }
        if (log.sourceEvent() != null) {
            EventDecision decision = events.get(key(uid, MealStore.eventKey(log.sourceEvent())));
            if (decision != null) {
                throw new EventDecidedException(decision);
            }
            events.put(key(uid, MealStore.eventKey(log.sourceEvent())), decision(log.sourceEvent(),
                    EventDecisionKind.LOGGED, log.logId(), now));
        }
        logs.put(key(uid, log.logId()), log);
        return new Created<>(log, false);
    }

    @Override
    public synchronized Optional<MealLog> log(String uid, String logId) {
        return Optional.ofNullable(logs.get(key(uid, logId)));
    }

    @Override
    public synchronized List<MealLog> logs(String uid, Instant from, Instant to, int limit) {
        return logs.entrySet().stream().filter(e -> e.getKey().startsWith(uid + "/")).map(Map.Entry::getValue)
                .filter(l -> !l.eatenAt().isBefore(from) && l.eatenAt().isBefore(to))
                .sorted(Comparator.comparing(MealLog::eatenAt).reversed()).limit(limit).toList();
    }

    @Override
    public synchronized List<MealLog> logsOfMeal(String uid, String mealId, Instant from, int limit) {
        return logs.entrySet().stream().filter(e -> e.getKey().startsWith(uid + "/")).map(Map.Entry::getValue)
                .filter(l -> l.mealId().equals(mealId) && !l.eatenAt().isBefore(from))
                .sorted(Comparator.comparing(MealLog::eatenAt).reversed()).limit(limit).toList();
    }

    @Override
    public synchronized Optional<MealLog> updateLog(String uid, String logId, UnaryOperator<MealLog> change) {
        MealLog current = logs.get(key(uid, logId));
        if (current == null) {
            return Optional.empty();
        }
        MealLog updated = change.apply(current);
        logs.put(key(uid, logId), updated);
        return Optional.of(updated);
    }

    @Override
    public synchronized boolean deleteLog(String uid, String logId) {
        MealLog current = logs.remove(key(uid, logId));
        if (current == null) {
            return false;
        }
        if (current.sourceEvent() != null) {
            String eventKey = key(uid, MealStore.eventKey(current.sourceEvent()));
            EventDecision decision = events.get(eventKey);
            if (decision != null && decision.decision() == EventDecisionKind.LOGGED
                    && logId.equals(decision.logId())) {
                events.remove(eventKey);
            }
        }
        return true;
    }

    @Override
    public synchronized Map<String, EventDecision> decisions(String uid, Collection<String> eventKeys) {
        Map<String, EventDecision> result = new HashMap<>();
        for (String eventKey : eventKeys) {
            EventDecision decision = events.get(key(uid, eventKey));
            if (decision != null) {
                result.put(eventKey, decision);
            }
        }
        return result;
    }

    @Override
    public synchronized EventDecision decide(String uid, SourceEventRef event, EventDecisionKind kind, Instant now) {
        return events.computeIfAbsent(key(uid, MealStore.eventKey(event)), k -> decision(event, kind, null, now));
    }

    @Override
    public synchronized Optional<MealLog> linkEvent(String uid, String logId, SourceEventRef event, Instant now) {
        MealLog log = logs.get(key(uid, logId));
        if (log == null) {
            return Optional.empty();
        }
        EventDecision decision = events.get(key(uid, MealStore.eventKey(event)));
        if (decision != null) {
            if (decision.decision() == EventDecisionKind.LOGGED && logId.equals(decision.logId())) {
                return Optional.of(log);
            }
            throw new EventDecidedException(decision);
        }
        if (log.sourceEvent() != null) {
            throw new StateConflictException();
        }
        MealLog linked = log.withSourceEvent(event, now);
        logs.put(key(uid, logId), linked);
        events.put(key(uid, MealStore.eventKey(event)), decision(event, EventDecisionKind.LOGGED, logId, now));
        return Optional.of(linked);
    }

    @Override
    public synchronized MealPreferences preferences(String uid) {
        return preferences.getOrDefault(uid, MealPreferences.DEFAULT);
    }

    @Override
    public synchronized MealPreferences savePreferences(String uid, boolean promptsEnabled, Instant now) {
        MealPreferences saved = new MealPreferences(promptsEnabled, now);
        preferences.put(uid, saved);
        return saved;
    }

    public synchronized int eventDecisionCount(String uid) {
        return (int) events.keySet().stream().filter(k -> k.startsWith(uid + "/")).count();
    }

    private static EventDecision decision(SourceEventRef event, EventDecisionKind kind, String logId, Instant now) {
        return new EventDecision(event.provider(), event.connectionId(), event.recordKey(), event.eventAt(), kind,
                logId, now);
    }
}
