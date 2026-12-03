package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreValues.await;
import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;

import com.google.cloud.firestore.DocumentReference;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.repocare.backend.glucose.meals.MealModels.CarbsOrigin;
import com.repocare.backend.glucose.meals.MealModels.ContextAnswer;
import com.repocare.backend.glucose.meals.MealModels.ContextFactor;
import com.repocare.backend.glucose.meals.MealModels.EventDecision;
import com.repocare.backend.glucose.meals.MealModels.EventDecisionKind;
import com.repocare.backend.glucose.meals.MealModels.FollowUpState;
import com.repocare.backend.glucose.meals.MealModels.LogOrigin;
import com.repocare.backend.glucose.meals.MealModels.Meal;
import com.repocare.backend.glucose.meals.MealModels.MealContext;
import com.repocare.backend.glucose.meals.MealModels.MealLog;
import com.repocare.backend.glucose.meals.MealModels.MealPreferences;
import com.repocare.backend.glucose.meals.MealModels.SourceEventRef;
import com.repocare.backend.glucose.meals.MealStore;
import com.repocare.backend.glucose.model.GlucoseProvider;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/**
 * Firestore storage of the meal feature (docs/GLUCOSE_INTELLIGENCE_PHASE6.md §4). Backend-only collections, one small
 * document per meal, log, decided event and user; no arrays that grow. Uniqueness rules run in transactions.
 */
@Repository
public class FirestoreMealStore implements MealStore {

    static final String MEALS = "glucoseMeals";
    static final String LOGS = "glucoseMealLogs";
    static final String EVENTS = "glucoseMealEvents";
    static final String PREFERENCES = "glucoseMealPreferences";

    private final Firestore firestore;
    private final Duration timeout;

    public FirestoreMealStore(Firestore firestore,
            @Value("${repocare.glucose.firestore-timeout:20s}") Duration timeout) {
        this.firestore = firestore;
        this.timeout = timeout;
    }

    // ------------------------------------------------------------------ meals

    @Override
    public List<Meal> meals(String uid) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        List<Meal> meals = new ArrayList<>();
        for (QueryDocumentSnapshot snapshot : await(mealsOf(uid).get(), timeout, "Failed to read meals.")
                .getDocuments()) {
            Meal meal = meal(snapshot, uid);
            if (meal != null) {
                meals.add(meal);
            }
        }
        meals.sort(Comparator.comparing(Meal::normalizedName).thenComparing(Meal::mealId));
        return meals;
    }

    @Override
    public Optional<Meal> meal(String uid, String mealId) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        DocumentSnapshot snapshot = await(mealRef(uid, mealId).get(), timeout, "Failed to read meal.");
        return Optional.ofNullable(meal(snapshot, uid));
    }

    @Override
    public Meal createMeal(String uid, String mealId, String name, Instant now) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        String normalized = com.repocare.backend.glucose.meals.MealModels.normalizeName(name);
        return transact(firestore.runTransaction(transaction -> {
            List<Meal> existing = new ArrayList<>();
            for (QueryDocumentSnapshot snapshot : transaction.get(mealsOf(uid)).get().getDocuments()) {
                Meal meal = meal(snapshot, uid);
                if (meal != null) {
                    existing.add(meal);
                }
            }
            for (Meal meal : existing) {
                if (!meal.archived() && meal.normalizedName().equals(normalized)) {
                    throw new NameTakenException(meal.mealId());
                }
            }
            if (existing.size() >= MAX_MEALS) {
                throw new LimitException();
            }
            Meal meal = new Meal(mealId, name, normalized, false, now, now);
            transaction.set(mealRef(uid, mealId), mealData(uid, meal));
            return meal;
        }), timeout, "Failed to create meal.");
    }

    @Override
    public Optional<Meal> updateMeal(String uid, String mealId, String name, Boolean archived, Instant now) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        return transact(firestore.runTransaction(transaction -> {
            Meal current = meal(transaction.get(mealRef(uid, mealId)).get(), uid);
            if (current == null) {
                return Optional.<Meal>empty();
            }
            String newName = name == null ? current.name() : name;
            boolean newArchived = archived == null ? current.archived() : archived;
            String normalized = com.repocare.backend.glucose.meals.MealModels.normalizeName(newName);
            if (!newArchived) {
                for (QueryDocumentSnapshot snapshot : transaction.get(mealsOf(uid)).get().getDocuments()) {
                    Meal other = meal(snapshot, uid);
                    if (other != null && !other.mealId().equals(mealId) && !other.archived()
                            && other.normalizedName().equals(normalized)) {
                        throw new NameTakenException(other.mealId());
                    }
                }
            }
            Meal updated = new Meal(mealId, newName, normalized, newArchived, current.createdAt(), now);
            transaction.set(mealRef(uid, mealId), mealData(uid, updated));
            return Optional.of(updated);
        }), timeout, "Failed to update meal.");
    }

    // ------------------------------------------------------------------ logs

    @Override
    public Created<MealLog> createLog(String uid, MealLog log, Instant now) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        DocumentReference logRef = logRef(uid, log.logId());
        return transact(firestore.runTransaction(transaction -> {
            DocumentSnapshot existing = transaction.get(logRef).get();
            DocumentReference eventRef = log.sourceEvent() == null ? null : eventRef(uid, log.sourceEvent());
            DocumentSnapshot event = eventRef == null ? null : transaction.get(eventRef).get();
            if (existing.exists()) {
                MealLog stored = log(existing, uid);
                if (stored == null) {
                    throw new StateConflictException();
                }
                return new Created<>(stored, true);
            }
            if (event != null && event.exists()) {
                EventDecision decision = decision(event, uid);
                throw new EventDecidedException(decision);
            }
            transaction.set(logRef, logData(uid, log));
            if (eventRef != null) {
                transaction.set(eventRef, eventData(uid, log.sourceEvent(), EventDecisionKind.LOGGED, log.logId(),
                        now));
            }
            return new Created<>(log, false);
        }), timeout, "Failed to create meal log.");
    }

    @Override
    public Optional<MealLog> log(String uid, String logId) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        return Optional.ofNullable(log(await(logRef(uid, logId).get(), timeout, "Failed to read meal log."), uid));
    }

    @Override
    public List<MealLog> logs(String uid, Instant from, Instant to, int limit) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        Query query = firestore.collection(LOGS).whereEqualTo("uid", uid)
                .whereGreaterThanOrEqualTo("eatenAt", timestamp(from)).whereLessThan("eatenAt", timestamp(to))
                .orderBy("eatenAt", Query.Direction.DESCENDING).limit(limit);
        return logs(query, uid);
    }

    @Override
    public List<MealLog> logsOfMeal(String uid, String mealId, Instant from, int limit) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        Query query = firestore.collection(LOGS).whereEqualTo("uid", uid).whereEqualTo("mealId", mealId)
                .whereGreaterThanOrEqualTo("eatenAt", timestamp(from))
                .orderBy("eatenAt", Query.Direction.DESCENDING).limit(limit);
        return logs(query, uid);
    }

    private List<MealLog> logs(Query query, String uid) {
        List<MealLog> logs = new ArrayList<>();
        for (QueryDocumentSnapshot snapshot : await(query.get(), timeout, "Failed to read meal logs.")
                .getDocuments()) {
            MealLog log = log(snapshot, uid);
            if (log != null) {
                logs.add(log);
            }
        }
        return logs;
    }

    @Override
    public Optional<MealLog> updateLog(String uid, String logId, UnaryOperator<MealLog> change) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        DocumentReference ref = logRef(uid, logId);
        return transact(firestore.runTransaction(transaction -> {
            MealLog current = log(transaction.get(ref).get(), uid);
            if (current == null) {
                return Optional.<MealLog>empty();
            }
            MealLog updated = change.apply(current);
            transaction.set(ref, logData(uid, updated));
            return Optional.of(updated);
        }), timeout, "Failed to update meal log.");
    }

    @Override
    public boolean deleteLog(String uid, String logId) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        DocumentReference ref = logRef(uid, logId);
        return transact(firestore.runTransaction(transaction -> {
            MealLog current = log(transaction.get(ref).get(), uid);
            if (current == null) {
                return false;
            }
            DocumentReference eventRef = current.sourceEvent() == null ? null : eventRef(uid, current.sourceEvent());
            EventDecision decision = eventRef == null ? null : decision(transaction.get(eventRef).get(), uid);
            if (decision != null && decision.decision() == EventDecisionKind.LOGGED
                    && logId.equals(decision.logId())) {
                transaction.delete(eventRef);
            }
            transaction.delete(ref);
            return true;
        }), timeout, "Failed to delete meal log.");
    }

    // ------------------------------------------------------------------ events

    @Override
    public Map<String, EventDecision> decisions(String uid, Collection<String> eventKeys) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        Map<String, EventDecision> result = new HashMap<>();
        if (eventKeys.isEmpty()) {
            return result;
        }
        Map<String, String> keyByDocument = new LinkedHashMap<>();
        List<DocumentReference> refs = new ArrayList<>();
        for (String key : eventKeys) {
            DocumentReference ref = eventRef(uid, key);
            keyByDocument.put(ref.getId(), key);
            refs.add(ref);
        }
        for (DocumentSnapshot snapshot : await(firestore.getAll(refs.toArray(DocumentReference[]::new)), timeout,
                "Failed to read meal event decisions.")) {
            EventDecision decision = decision(snapshot, uid);
            if (decision != null) {
                result.put(keyByDocument.get(snapshot.getId()), decision);
            }
        }
        return result;
    }

    @Override
    public EventDecision decide(String uid, SourceEventRef event, EventDecisionKind kind, Instant now) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        DocumentReference ref = eventRef(uid, event);
        return transact(firestore.runTransaction(transaction -> {
            EventDecision existing = decision(transaction.get(ref).get(), uid);
            if (existing != null) {
                return existing;
            }
            transaction.set(ref, eventData(uid, event, kind, null, now));
            return new EventDecision(event.provider(), event.connectionId(), event.recordKey(), event.eventAt(),
                    kind, null, now);
        }), timeout, "Failed to record meal event decision.");
    }

    @Override
    public Optional<MealLog> linkEvent(String uid, String logId, SourceEventRef event, Instant now) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        DocumentReference logRef = logRef(uid, logId);
        DocumentReference eventRef = eventRef(uid, event);
        return transact(firestore.runTransaction(transaction -> {
            MealLog log = log(transaction.get(logRef).get(), uid);
            EventDecision decision = decision(transaction.get(eventRef).get(), uid);
            if (log == null) {
                return Optional.<MealLog>empty();
            }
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
            transaction.set(logRef, logData(uid, linked));
            transaction.set(eventRef, eventData(uid, event, EventDecisionKind.LOGGED, logId, now));
            return Optional.of(linked);
        }), timeout, "Failed to link meal event.");
    }

    // ------------------------------------------------------------------ preferences

    @Override
    public MealPreferences preferences(String uid) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        DocumentSnapshot snapshot = await(preferencesRef(uid).get(), timeout, "Failed to read meal preferences.");
        Map<String, Object> data = snapshot.exists() ? snapshot.getData() : null;
        if (data == null || !uid.equals(data.get("uid"))) {
            return MealPreferences.DEFAULT;
        }
        return new MealPreferences(!Boolean.FALSE.equals(data.get("promptsEnabled")),
                FirestoreDocumentMapper.toInstant(data.get("updatedAt")));
    }

    @Override
    public MealPreferences savePreferences(String uid, boolean promptsEnabled, Instant now) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        Map<String, Object> data = new HashMap<>();
        data.put("uid", uid);
        data.put("promptsEnabled", promptsEnabled);
        data.put("updatedAt", timestamp(now));
        await(preferencesRef(uid).set(data), timeout, "Failed to save meal preferences.");
        return new MealPreferences(promptsEnabled, now);
    }

    /**
     * Runs a transaction and rethrows a meal-domain exception thrown inside it (name taken, event decided, a rejected
     * request...) as itself, instead of the generic persistence failure that {@code await} reports.
     */
    private <T> T transact(com.google.api.core.ApiFuture<T> future, Duration timeout, String failureMessage) {
        try {
            return await(future, timeout, failureMessage);
        } catch (FirestorePersistenceException failure) {
            for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof RuntimeException domain
                        && domain.getClass().getName().startsWith("com.repocare.backend.glucose.meals.")) {
                    throw domain;
                }
            }
            throw failure;
        }
    }

    // ------------------------------------------------------------------ references

    private Query mealsOf(String uid) {
        return firestore.collection(MEALS).whereEqualTo("uid", uid).limit(MAX_MEALS + 1);
    }

    private DocumentReference mealRef(String uid, String mealId) {
        return firestore.collection(MEALS).document(uid + "_" + mealId);
    }

    private DocumentReference logRef(String uid, String logId) {
        return firestore.collection(LOGS).document(uid + "_" + logId);
    }

    private DocumentReference eventRef(String uid, SourceEventRef event) {
        return eventRef(uid, MealStore.eventKey(event));
    }

    /** The event key is hashed so that no source record key or connection id appears in a document id. */
    private DocumentReference eventRef(String uid, String eventKey) {
        return firestore.collection(EVENTS).document(uid + "_" + sha256(eventKey));
    }

    private DocumentReference preferencesRef(String uid) {
        return firestore.collection(PREFERENCES).document(uid);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)), 0, 20);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by every JVM.", impossible);
        }
    }

    // ------------------------------------------------------------------ mapping

    private static Map<String, Object> mealData(String uid, Meal meal) {
        Map<String, Object> data = new HashMap<>();
        data.put("uid", uid);
        data.put("mealId", meal.mealId());
        data.put("name", meal.name());
        data.put("normalizedName", meal.normalizedName());
        data.put("archived", meal.archived());
        data.put("createdAt", timestamp(meal.createdAt()));
        data.put("updatedAt", timestamp(meal.updatedAt()));
        return data;
    }

    private static Meal meal(DocumentSnapshot snapshot, String uid) {
        Map<String, Object> data = snapshot.exists() ? snapshot.getData() : null;
        if (data == null || !uid.equals(data.get("uid")) || !(data.get("mealId") instanceof String id)
                || !(data.get("name") instanceof String name)) {
            return null;
        }
        Object normalized = data.get("normalizedName");
        return new Meal(id, name, normalized instanceof String text ? text
                : com.repocare.backend.glucose.meals.MealModels.normalizeName(name),
                Boolean.TRUE.equals(data.get("archived")), FirestoreDocumentMapper.toInstant(data.get("createdAt")),
                FirestoreDocumentMapper.toInstant(data.get("updatedAt")));
    }

    private static Map<String, Object> logData(String uid, MealLog log) {
        Map<String, Object> data = new HashMap<>();
        data.put("uid", uid);
        data.put("logId", log.logId());
        data.put("mealId", log.mealId());
        data.put("eatenAt", timestamp(log.eatenAt()));
        data.put("carbsGrams", log.carbsGrams());
        data.put("carbsOrigin", log.carbsOrigin() == null ? null : log.carbsOrigin().name());
        data.put("note", log.note());
        data.put("origin", log.origin().name());
        SourceEventRef event = log.sourceEvent();
        if (event != null) {
            Map<String, Object> source = new HashMap<>();
            source.put("provider", event.provider().name());
            source.put("connectionId", event.connectionId());
            source.put("recordKey", event.recordKey());
            source.put("eventAt", timestamp(event.eventAt()));
            source.put("recordedCarbsGrams", event.recordedCarbsGrams());
            data.put("sourceEvent", source);
        } else {
            data.put("sourceEvent", null);
        }
        MealContext context = log.context();
        if (context != null) {
            Map<String, Object> map = new HashMap<>();
            map.put("answer", context.answer().name());
            map.put("foodAt", timestamp(context.foodAt()));
            map.put("description", context.description());
            map.put("factors", context.factors().stream().map(Enum::name).toList());
            map.put("note", context.note());
            map.put("viaQuestion", context.viaQuestion());
            map.put("answeredAt", timestamp(context.answeredAt()));
            data.put("context", map);
        } else {
            data.put("context", null);
        }
        data.put("followUp", log.followUp() == null ? null : log.followUp().name());
        data.put("followUpAt", timestamp(log.followUpAt()));
        data.put("createdAt", timestamp(log.createdAt()));
        data.put("updatedAt", timestamp(log.updatedAt()));
        return data;
    }

    private static MealLog log(DocumentSnapshot snapshot, String uid) {
        Map<String, Object> data = snapshot.exists() ? snapshot.getData() : null;
        if (data == null || !uid.equals(data.get("uid"))) {
            return null;
        }
        try {
            Double carbs = data.get("carbsGrams") instanceof Number number ? number.doubleValue() : null;
            CarbsOrigin carbsOrigin = carbs == null ? null : CarbsOrigin.valueOf((String) data.get("carbsOrigin"));
            SourceEventRef event = null;
            Map<String, Object> source = FirestoreValues.toMap(data.get("sourceEvent"));
            if (source != null && !source.isEmpty()) {
                event = new SourceEventRef(GlucoseProvider.valueOf((String) source.get("provider")),
                        (String) source.get("connectionId"), (String) source.get("recordKey"),
                        FirestoreDocumentMapper.toInstant(source.get("eventAt")),
                        source.get("recordedCarbsGrams") instanceof Number n ? n.doubleValue() : null);
            }
            MealContext context = null;
            Map<String, Object> map = FirestoreValues.toMap(data.get("context"));
            if (map != null && !map.isEmpty()) {
                context = new MealContext(ContextAnswer.valueOf((String) map.get("answer")),
                        FirestoreDocumentMapper.toInstant(map.get("foodAt")), (String) map.get("description"),
                        FirestoreValues.toStringList(map.get("factors")).stream().map(ContextFactor::valueOf)
                                .toList(),
                        (String) map.get("note"), Boolean.TRUE.equals(map.get("viaQuestion")),
                        FirestoreDocumentMapper.toInstant(map.get("answeredAt")));
            }
            Object followUp = data.get("followUp");
            return new MealLog((String) data.get("logId"), (String) data.get("mealId"),
                    FirestoreDocumentMapper.toInstant(data.get("eatenAt")), carbs, carbsOrigin,
                    (String) data.get("note"), LogOrigin.valueOf((String) data.get("origin")), event, context,
                    followUp instanceof String state ? FollowUpState.valueOf(state) : null,
                    FirestoreDocumentMapper.toInstant(data.get("followUpAt")),
                    FirestoreDocumentMapper.toInstant(data.get("createdAt")),
                    FirestoreDocumentMapper.toInstant(data.get("updatedAt")));
        } catch (RuntimeException malformed) {
            // A malformed document is skipped, never guessed.
            return null;
        }
    }

    private static Map<String, Object> eventData(String uid, SourceEventRef event, EventDecisionKind kind,
            String logId, Instant now) {
        Map<String, Object> data = new HashMap<>();
        data.put("uid", uid);
        data.put("provider", event.provider().name());
        data.put("connectionId", event.connectionId());
        data.put("recordKey", event.recordKey());
        data.put("eventAt", timestamp(event.eventAt()));
        data.put("decision", kind.name());
        data.put("logId", logId);
        data.put("decidedAt", timestamp(now));
        return data;
    }

    private static EventDecision decision(DocumentSnapshot snapshot, String uid) {
        Map<String, Object> data = snapshot.exists() ? snapshot.getData() : null;
        if (data == null || !uid.equals(data.get("uid"))) {
            return null;
        }
        try {
            return new EventDecision(GlucoseProvider.valueOf((String) data.get("provider")),
                    (String) data.get("connectionId"), (String) data.get("recordKey"),
                    FirestoreDocumentMapper.toInstant(data.get("eventAt")),
                    EventDecisionKind.valueOf((String) data.get("decision")), (String) data.get("logId"),
                    FirestoreDocumentMapper.toInstant(data.get("decidedAt")));
        } catch (RuntimeException malformed) {
            return null;
        }
    }
}
