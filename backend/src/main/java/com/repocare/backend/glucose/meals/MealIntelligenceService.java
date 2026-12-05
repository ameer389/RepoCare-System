package com.repocare.backend.glucose.meals;

import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.firebase.document.GlucoseSourceDocument.CollectionState;
import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.glucose.analytics.CgmMetrics.Sample;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler.ReconciledTreatment;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.meals.MealDtos.ComparisonResponse;
import com.repocare.backend.glucose.meals.MealDtos.ContextRequest;
import com.repocare.backend.glucose.meals.MealDtos.ContextView;
import com.repocare.backend.glucose.meals.MealDtos.CreateLogRequest;
import com.repocare.backend.glucose.meals.MealDtos.CreatedLogResponse;
import com.repocare.backend.glucose.meals.MealDtos.CurveView;
import com.repocare.backend.glucose.meals.MealDtos.ExcludedSourceView;
import com.repocare.backend.glucose.meals.MealDtos.HourStats;
import com.repocare.backend.glucose.meals.MealDtos.InsulinView;
import com.repocare.backend.glucose.meals.MealDtos.LogView;
import com.repocare.backend.glucose.meals.MealDtos.LogsResponse;
import com.repocare.backend.glucose.meals.MealDtos.MealView;
import com.repocare.backend.glucose.meals.MealDtos.MealsResponse;
import com.repocare.backend.glucose.meals.MealDtos.MilestoneView;
import com.repocare.backend.glucose.meals.MealDtos.OccurrenceView;
import com.repocare.backend.glucose.meals.MealDtos.PointView;
import com.repocare.backend.glucose.meals.MealDtos.PromptsResponse;
import com.repocare.backend.glucose.meals.MealDtos.QuestionView;
import com.repocare.backend.glucose.meals.MealDtos.RecurrenceView;
import com.repocare.backend.glucose.meals.MealDtos.ResponseView;
import com.repocare.backend.glucose.meals.MealDtos.SegmentView;
import com.repocare.backend.glucose.meals.MealDtos.SuggestionView;
import com.repocare.backend.glucose.meals.MealDtos.UpdateLogRequest;
import com.repocare.backend.glucose.meals.MealModels.CarbsOrigin;
import com.repocare.backend.glucose.meals.MealModels.ContextAnswer;
import com.repocare.backend.glucose.meals.MealModels.ContextFactor;
import com.repocare.backend.glucose.meals.MealModels.EventDecision;
import com.repocare.backend.glucose.meals.MealModels.EventDecisionKind;
import com.repocare.backend.glucose.meals.MealModels.LogOrigin;
import com.repocare.backend.glucose.meals.MealModels.Meal;
import com.repocare.backend.glucose.meals.MealModels.MealContext;
import com.repocare.backend.glucose.meals.MealModels.MealLog;
import com.repocare.backend.glucose.meals.MealModels.SourceEventRef;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Intake;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.IntakeKind;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.MeasurementStatus;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Milestone;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Point;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Result;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Segment;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Series;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.model.TreatmentType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Personalized meal intelligence (shared/api-contracts/glucose-meals.md): the meal library, meal logs, suggestions from
 * recent recorded carbohydrate events, the four-hour response, context questions and repeated-meal comparisons.
 * Responses are computed on demand from the canonical records; nothing derived is stored. Never recommends doses.
 */
public class MealIntelligenceService {

    /** Suggestion tokens: "s2." + 43 base64url characters. */
    private static final String TOKEN_PREFIX = "s2.";
    private static final int MAX_TOKEN_LENGTH = 64;

    static final Duration MAX_LIST_RANGE = Duration.ofDays(92);
    static final int MAX_LIST = 200;
    static final Duration FUTURE_SLACK = Duration.ofMinutes(5);
    /** At most this many of the user's logs are read around one meal; more means the context is unknown. */
    static final int NEIGHBOUR_LOGS_MAX = 200;
    static final Duration MAX_PAST = Duration.ofDays(365);
    static final double MAX_CARBS = 500;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9-]{8,40}");
    private static final Pattern MEAL_ID = Pattern.compile("[A-Za-z0-9_-]{8,40}");
    private static final Logger log = LoggerFactory.getLogger(MealIntelligenceService.class);

    /** A rejected request; {@code code} is the API error code, {@code status} the HTTP status. */
    public static class MealRequestException extends RuntimeException {
        private final String code;
        private final int status;
        private final String detail;

        public MealRequestException(int status, String code) {
            this(status, code, null);
        }

        public MealRequestException(int status, String code, String detail) {
            super("The meal request was not accepted.");
            this.status = status;
            this.code = code;
            this.detail = detail;
        }

        public String code() {
            return code;
        }

        public int status() {
            return status;
        }

        /** An id the client may use (for example the existing meal of a taken name); never personal data. */
        public String detail() {
            return detail;
        }
    }

    private final MealStore store;
    private final GlucoseRecordRepository records;
    private final GlucoseSourceRepository sources;
    private final CrossSourceReconciler reconciler;
    private final MealPolicy policy;
    private final MealResponseAnalyzer analyzer;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public MealIntelligenceService(MealStore store, GlucoseRecordRepository records, GlucoseSourceRepository sources,
            CrossSourceReconciler reconciler, MealPolicy policy, Clock clock) {
        this.store = store;
        this.records = records;
        this.sources = sources;
        this.reconciler = reconciler;
        this.policy = policy;
        this.analyzer = new MealResponseAnalyzer(policy);
        this.clock = clock;
    }

    // =================================================================== library

    public MealsResponse meals(String uid) {
        return new MealsResponse(store.meals(uid).stream().map(MealIntelligenceService::view).toList());
    }

    public MealView createMeal(String uid, String rawName) {
        String name = name(rawName);
        try {
            return view(store.createMeal(uid, newId(), name, clock.instant()));
        } catch (MealStore.NameTakenException taken) {
            throw new MealRequestException(409, "MEAL_NAME_EXISTS", taken.existingMealId());
        } catch (MealStore.LimitException full) {
            throw new MealRequestException(409, "MEAL_LIMIT_REACHED");
        }
    }

    public MealView updateMeal(String uid, String mealId, MealDtos.UpdateMealRequest request) {
        checkMealId(mealId);
        String name = request.name() == null ? null : name(request.name());
        try {
            return store.updateMeal(uid, mealId, name, request.archived(), clock.instant())
                    .map(MealIntelligenceService::view)
                    .orElseThrow(() -> new MealRequestException(404, "MEAL_NOT_FOUND"));
        } catch (MealStore.NameTakenException taken) {
            throw new MealRequestException(409, "MEAL_NAME_EXISTS", taken.existingMealId());
        }
    }

    // =================================================================== logs

    public LogsResponse logs(String uid, Instant from, Instant to) {
        Instant end = to == null ? clock.instant().plus(FUTURE_SLACK) : to;
        Instant start = from == null ? end.minus(Duration.ofDays(30)) : from;
        if (!start.isBefore(end) || Duration.between(start, end).compareTo(MAX_LIST_RANGE) > 0) {
            throw new MealRequestException(400, "INVALID_RANGE");
        }
        Map<String, Meal> meals = mealsById(uid);
        List<MealLog> found = store.logs(uid, start, end, MAX_LIST + 1);
        boolean truncated = found.size() > MAX_LIST;
        return new LogsResponse(start, end, found.stream().limit(MAX_LIST).map(l -> view(l, meals)).toList(),
                truncated);
    }

    public CreatedLogResponse createLog(String uid, CreateLogRequest request) {
        Instant now = clock.instant();
        if (request.requestId() == null || !ID.matcher(request.requestId()).matches()) {
            throw new MealRequestException(400, "INVALID_REQUEST_ID");
        }
        checkMealId(request.mealId());
        Meal meal = store.meal(uid, request.mealId()).orElseThrow(() -> new MealRequestException(404,
                "MEAL_NOT_FOUND"));
        Instant eatenAt = eatenAt(request.eatenAt(), now);
        Double carbs = carbs(request.carbsGrams());
        String note = text(request.note(), MealModels.MAX_NOTE_CHARS, "INVALID_NOTE");
        SourceEventRef event = null;
        CarbsOrigin carbsOrigin = carbs == null ? null : CarbsOrigin.USER_ENTERED;
        if (request.suggestionToken() != null) {
            event = resolveSuggestion(uid, request.suggestionToken(), now);
            if (carbs == null || carbs.equals(event.recordedCarbsGrams())) {
                carbs = event.recordedCarbsGrams();
                carbsOrigin = CarbsOrigin.RECORDED;
            }
        }
        MealLog draft = new MealLog(request.requestId(), meal.mealId(), eatenAt, carbs, carbsOrigin, note,
                event == null ? LogOrigin.MANUAL : LogOrigin.SUGGESTION, event, null, null, null, now, now);
        try {
            MealStore.Created<MealLog> created = store.createLog(uid, draft, now);
            return new CreatedLogResponse(view(created.value(), mealsById(uid)), created.replayed());
        } catch (MealStore.EventDecidedException decided) {
            throw new MealRequestException(409, "EVENT_ALREADY_DECIDED", decided.decision().logId());
        } catch (MealStore.StateConflictException conflict) {
            throw new MealRequestException(409, "REQUEST_ID_CONFLICT");
        }
    }

    public LogView updateLog(String uid, String logId, UpdateLogRequest request) {
        checkLogId(logId);
        Instant now = clock.instant();
        if (request.mealId() != null) {
            checkMealId(request.mealId());
            store.meal(uid, request.mealId()).orElseThrow(() -> new MealRequestException(404, "MEAL_NOT_FOUND"));
        }
        Instant eatenAt = request.eatenAt() == null ? null : eatenAt(request.eatenAt(), now);
        Double carbs = carbs(request.carbsGrams());
        String note = text(request.note(), MealModels.MAX_NOTE_CHARS, "INVALID_NOTE");
        boolean clearCarbs = Boolean.TRUE.equals(request.clearCarbs());
        boolean clearNote = Boolean.TRUE.equals(request.clearNote());
        if (clearCarbs && carbs != null || clearNote && note != null) {
            throw new MealRequestException(400, "INVALID_UPDATE");
        }
        return store.updateLog(uid, logId, current -> {
            Double newCarbs = clearCarbs ? null : carbs != null ? carbs : current.carbsGrams();
            CarbsOrigin origin = clearCarbs ? null : carbs == null ? current.carbsOrigin()
                    : current.sourceEvent() != null && carbs.equals(current.sourceEvent().recordedCarbsGrams())
                    ? CarbsOrigin.RECORDED : CarbsOrigin.USER_ENTERED;
            return current.withMeal(request.mealId() == null ? current.mealId() : request.mealId(),
                    eatenAt == null ? current.eatenAt() : eatenAt, newCarbs, origin,
                    clearNote ? null : note != null ? note : current.note(), now);
        }).map(updated -> view(updated, mealsById(uid)))
                .orElseThrow(() -> new MealRequestException(404, "LOG_NOT_FOUND"));
    }

    public void deleteLog(String uid, String logId) {
        checkLogId(logId);
        if (!store.deleteLog(uid, logId)) {
            throw new MealRequestException(404, "LOG_NOT_FOUND");
        }
    }

    // =================================================================== context

    public LogView setContext(String uid, String logId, ContextRequest request) {
        checkLogId(logId);
        Instant now = clock.instant();
        ContextAnswer answer;
        try {
            answer = ContextAnswer.valueOf(request.answer());
        } catch (RuntimeException invalid) {
            throw new MealRequestException(400, "INVALID_ANSWER");
        }
        List<ContextFactor> factors = new ArrayList<>();
        for (String factor : request.factors() == null ? List.<String>of() : request.factors()) {
            try {
                ContextFactor value = ContextFactor.valueOf(factor);
                if (!factors.contains(value)) {
                    factors.add(value);
                }
            } catch (RuntimeException invalid) {
                throw new MealRequestException(400, "INVALID_FACTOR");
            }
        }
        if (answer != ContextAnswer.OTHER_FACTOR && !factors.isEmpty()
                || answer != ContextAnswer.ADDITIONAL_FOOD && (request.foodAt() != null
                        || request.description() != null)) {
            throw new MealRequestException(400, "INVALID_CONTEXT");
        }
        String description = text(request.description(), MealModels.MAX_DESCRIPTION_CHARS, "INVALID_DESCRIPTION");
        String note = text(request.note(), MealModels.MAX_NOTE_CHARS, "INVALID_NOTE");
        boolean viaQuestion = Boolean.TRUE.equals(request.viaQuestion());
        return store.updateLog(uid, logId, current -> {
            if (request.foodAt() != null && (request.foodAt().isBefore(current.eatenAt().minus(policy.window()))
                    || request.foodAt().isAfter(current.eatenAt().plus(policy.window())))) {
                throw new MealRequestException(400, "INVALID_FOOD_TIME");
            }
            if (viaQuestion && current.followUp() != null) {
                throw new MealRequestException(409, "QUESTION_ALREADY_CLOSED");
            }
            return current.withContext(new MealContext(answer, request.foodAt(), description, factors, note,
                    viaQuestion, now), now);
        }).map(updated -> view(updated, mealsById(uid)))
                .orElseThrow(() -> new MealRequestException(404, "LOG_NOT_FOUND"));
    }

    /** Closes the automatic question of a log without an answer; it is not asked again. */
    public LogView skipQuestion(String uid, String logId) {
        checkLogId(logId);
        Instant now = clock.instant();
        return store.updateLog(uid, logId, current -> current.followUp() != null ? current
                : current.withFollowUpSkipped(now))
                .map(updated -> view(updated, mealsById(uid)))
                .orElseThrow(() -> new MealRequestException(404, "LOG_NOT_FOUND"));
    }

    // =================================================================== preferences

    public MealDtos.PreferencesResponse preferences(String uid) {
        return new MealDtos.PreferencesResponse(store.preferences(uid).promptsEnabled());
    }

    public MealDtos.PreferencesResponse savePreferences(String uid, Boolean promptsEnabled) {
        if (promptsEnabled == null) {
            throw new MealRequestException(400, "INVALID_PREFERENCES");
        }
        return new MealDtos.PreferencesResponse(store.savePreferences(uid, promptsEnabled, clock.instant())
                .promptsEnabled());
    }

    // =================================================================== suggestions and questions

    /**
     * Recent recorded carbohydrate events of a SYNCHRONIZED source (Nightscout) that have no decision yet, newest first
     * (at most {@code suggestionsShown}), and at most one pending context question. Imports never produce
     * suggestions. Nothing is returned when the user turned prompts off.
     */
    public PromptsResponse prompts(String uid) {
        Instant now = clock.instant();
        if (!store.preferences(uid).promptsEnabled()) {
            return new PromptsResponse(false, List.of(), null);
        }
        List<GlucoseSourceDocument> documents = sources.findAll(uid);
        Map<String, Meal> meals = mealsById(uid);
        Instant from = now.minus(policy.suggestionLookback());
        List<TreatmentEvent> candidates = new ArrayList<>();
        for (GlucoseSourceDocument document : documents) {
            if (document.source().provider() != GlucoseProvider.NIGHTSCOUT
                    || !overlaps(document.state(GlucoseCollection.TREATMENTS), from, now)) {
                continue;
            }
            for (TreatmentEvent event : records.findTreatments(uid, document.source(), from, now.plusSeconds(1))) {
                if (suggestible(event, from, now)) {
                    candidates.add(event);
                }
            }
        }
        Map<String, EventDecision> decisions = store.decisions(uid, candidates.stream()
                .map(MealIntelligenceService::eventKey).toList());
        candidates.removeIf(event -> decisions.containsKey(eventKey(event)));
        candidates.sort(Comparator.comparing(TreatmentEvent::occurredAt).reversed()
                .thenComparing(TreatmentEvent::recordKey));
        List<MealLog> recentLogs = store.logs(uid, from.minus(policy.linkCandidateRadius()),
                now.plus(FUTURE_SLACK), MAX_LIST);
        List<SuggestionView> suggestions = new ArrayList<>();
        for (TreatmentEvent event : candidates.subList(0, Math.min(policy.suggestionsShown(), candidates.size()))) {
            List<MealLog> near = recentLogs.stream().filter(l -> l.sourceEvent() == null
                    && Duration.between(l.eatenAt(), event.occurredAt()).abs()
                            .compareTo(policy.linkCandidateRadius()) <= 0).toList();
            suggestions.add(new SuggestionView(token(uid, event), event.source().provider().name(), event.occurredAt(),
                    event.carbsGrams(), near.size() == 1 ? view(near.get(0), meals) : null));
        }
        return new PromptsResponse(true, List.copyOf(suggestions), question(uid, now, recentLogs, meals,
                documents));
    }

    public void decide(String uid, String token, String decision) {
        EventDecisionKind kind;
        try {
            kind = EventDecisionKind.valueOf(decision);
        } catch (RuntimeException invalid) {
            throw new MealRequestException(400, "INVALID_DECISION");
        }
        if (kind == EventDecisionKind.LOGGED) {
            throw new MealRequestException(400, "INVALID_DECISION");
        }
        Instant now = clock.instant();
        store.decide(uid, resolveSuggestion(uid, token, now), kind, now);
    }

    public LogView link(String uid, String token, String logId) {
        checkLogId(logId);
        Instant now = clock.instant();
        SourceEventRef event = resolveSuggestion(uid, token, now);
        try {
            return store.linkEvent(uid, logId, event, now).map(l -> view(l, mealsById(uid)))
                    .orElseThrow(() -> new MealRequestException(404, "LOG_NOT_FOUND"));
        } catch (MealStore.EventDecidedException decided) {
            throw new MealRequestException(409, "EVENT_ALREADY_DECIDED", decided.decision().logId());
        } catch (MealStore.StateConflictException conflict) {
            throw new MealRequestException(409, "LOG_ALREADY_LINKED");
        }
    }

    private boolean suggestible(TreatmentEvent event, Instant from, Instant now) {
        return event.countable() && event.carbsGrams() != null && event.carbsGrams() > 0
                && !event.occurredAt().isBefore(from) && !event.occurredAt().isAfter(now);
    }

    /**
     * Resolves a suggestion token against the user's OWN canonical records: the event must exist, be countable, carry
     * a positive carbohydrate amount, belong to a synchronized source and be recent.
     *
     * <p>The token is one-way (a hash), so request logs that record the URL path never reveal the source, record or
     * meal time. It is matched by re-reading the user's own recent Nightscout carbohydrate events: a bounded read of
     * twice the suggestion window, so that a token that just aged out is reported as expired rather than unknown.
     */
    private SourceEventRef resolveSuggestion(String uid, String token, Instant now) {
        if (token == null || token.length() > MAX_TOKEN_LENGTH || !token.startsWith(TOKEN_PREFIX)) {
            throw new MealRequestException(400, "INVALID_SUGGESTION");
        }
        try {
            if (Base64.getUrlDecoder().decode(token.substring(TOKEN_PREFIX.length())).length != 32) {
                throw new MealRequestException(400, "INVALID_SUGGESTION");
            }
        } catch (IllegalArgumentException invalid) {
            throw new MealRequestException(400, "INVALID_SUGGESTION");
        }
        Instant from = now.minus(policy.suggestionLookback().multipliedBy(2));
        Instant to = now.plus(FUTURE_SLACK).plusSeconds(1);
        for (GlucoseSourceDocument document : sources.findAll(uid)) {
            if (document.source().provider() != GlucoseProvider.NIGHTSCOUT
                    || !overlaps(document.state(GlucoseCollection.TREATMENTS), from, to)) {
                continue;
            }
            for (TreatmentEvent event : records.findTreatments(uid, document.source(), from, to)) {
                if (!token.equals(token(uid, event))) {
                    continue;
                }
                if (!suggestible(event, now.minus(policy.suggestionLookback()), now.plus(FUTURE_SLACK))) {
                    throw new MealRequestException(410, "SUGGESTION_EXPIRED");
                }
                GlucoseSource source = document.source();
                return new SourceEventRef(source.provider(), source.connectionId(), event.recordKey(),
                        event.occurredAt(), event.carbsGrams());
            }
        }
        throw new MealRequestException(404, "EVENT_NOT_FOUND");
    }

    /** {@code s2.} + base64url(SHA-256 of the user, source, record and time): opaque, user-bound and one-way. */
    static String token(String uid, TreatmentEvent event) {
        String raw = String.join("\0", TOKEN_PREFIX, uid, event.source().provider().name(),
                event.source().connectionId(), event.recordKey(), Long.toString(event.occurredAt().toEpochMilli()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String eventKey(TreatmentEvent event) {
        return MealStore.eventKey(event.source().provider().name(), event.source().connectionId(),
                event.recordKey());
    }

    /**
     * The one pending context question: the newest recent log, created close to its meal time, without context or an
     * earlier question outcome, whose completed observation segment shows a sustained high or low, not expired.
     */
    private QuestionView question(String uid, Instant now, List<MealLog> recentLogs, Map<String, Meal> meals,
            List<GlucoseSourceDocument> documents) {
        Duration horizon = policy.window().plus(policy.questionExpiry());
        List<MealLog> candidates = store.logs(uid, now.minus(horizon), now.plus(FUTURE_SLACK), 20).stream()
                .filter(this::mayAsk).limit(5).toList();
        for (MealLog candidate : candidates) {
            Window window = load(uid, documents, List.of(candidate), now);
            Result result = analyze(candidate, window, now);
            QuestionView question = question(candidate, result, now, meals);
            if (question != null) {
                return question;
            }
        }
        return null;
    }

    private boolean mayAsk(MealLog log) {
        return log.context() == null && log.followUp() == null
                && !log.createdAt().isAfter(log.eatenAt().plus(policy.recentLogging()));
    }

    private QuestionView question(MealLog log, Result result, Instant now, Map<String, Meal> meals) {
        if (!mayAsk(log) || result.baseline() == null) {
            return null;
        }
        Segment segment;
        if (result.unknownTimeIntake()) {
            return null;
        }
        if (result.nextIntakeAt() != null && result.usable() != null) {
            // A completed usable segment before a known next intake, if long enough to be meaningful.
            if (Duration.between(log.eatenAt(), result.nextIntakeAt()).compareTo(policy.minQuestionSegment()) < 0
                    || result.observedThrough().isBefore(result.nextIntakeAt())) {
                return null;
            }
            segment = result.usable();
        } else {
            if (result.measurement() != MeasurementStatus.AVAILABLE) {
                return null;
            }
            segment = result.full();
        }
        if (segment.coveragePercent() < policy.minCoveragePercent()) {
            return null;
        }
        Instant expires = segment.to().plus(policy.questionExpiry());
        if (now.isAfter(expires)) {
            return null;
        }
        boolean high = segment.sustainedHigh();
        boolean low = segment.sustainedLow();
        if (!high && !low) {
            return null;
        }
        boolean lowFirst = low && (!high || segment.firstLowAt().isBefore(segment.firstHighAt()));
        Meal meal = meals.get(log.mealId());
        return new QuestionView(log.logId(), meal == null ? null : meal.name(), log.eatenAt(),
                lowFirst ? "LOW" : "HIGH", lowFirst ? segment.firstLowAt() : segment.firstHighAt(),
                lowFirst ? segment.firstLowEnd() : segment.firstHighEnd(), expires);
    }

    // =================================================================== response

    public ResponseView response(String uid, String logId) {
        checkLogId(logId);
        Instant now = clock.instant();
        MealLog mealLog = store.log(uid, logId).orElseThrow(() -> new MealRequestException(404, "LOG_NOT_FOUND"));
        Map<String, Meal> meals = mealsById(uid);
        List<GlucoseSourceDocument> documents = sources.findAll(uid);
        Window window = load(uid, documents, List.of(mealLog), now);
        Result result = analyze(mealLog, window, now);
        boolean prompts = store.preferences(uid).promptsEnabled();
        long started = System.nanoTime();
        ResponseView view = new ResponseView(MealPolicy.METHODOLOGY_VERSION, view(mealLog, meals),
                result.source() == null ? null : result.source().provider().name(),
                result.source() == null ? null : result.source().connectionId(),
                result.excluded().stream().map(e -> new ExcludedSourceView(e.source().provider().name(),
                        e.source().connectionId(), e.readings())).toList(),
                result.windowEnd(), result.observedThrough(), result.measurement().name(),
                result.measurementReasons(), view(result.baseline()), result.preTrendMgDl(),
                result.milestones().stream().map(MealIntelligenceService::view).toList(), view(result.full()),
                view(result.usable()), result.nextIntakeAt(),
                result.nextIntakeKind() == null ? null : result.nextIntakeKind().name(), result.priorIntake(),
                result.unknownTimeIntake(), result.context().name(), result.userReportedNoAdditionalFood(),
                result.userReportedFactors(), sourceEvidence(mealLog, window), insulin(mealLog, window), false,
                result.curve().stream().map(MealIntelligenceService::view).toList(),
                prompts ? question(mealLog, result, now, meals) : null);
        log.debug("Meal response assembled in {} ms.", (System.nanoTime() - started) / 1_000_000);
        return view;
    }

    /**
     * Whether the confirmed source event still supports the log: VALID, INVALIDATED (deleted, superseded or now
     * conflicting at the source), NOT_FOUND (no longer stored) or NONE (manual log). User-confirmed facts are kept.
     */
    private String sourceEvidence(MealLog mealLog, Window window) {
        SourceEventRef ref = mealLog.sourceEvent();
        if (ref == null) {
            return "NONE";
        }
        for (TreatmentEvent event : window.treatments()) {
            if (event.source().provider() == ref.provider() && event.source().connectionId().equals(
                    ref.connectionId()) && event.recordKey().equals(ref.recordKey())) {
                return event.countable() && event.carbsGrams() != null && event.carbsGrams() > 0 ? "VALID"
                        : "INVALIDATED";
            }
        }
        return "NOT_FOUND";
    }

    /** Recorded delivered boluses per source near the meal; programmed amounts never count as delivered. */
    private List<InsulinView> insulin(MealLog mealLog, Window window) {
        Instant t0 = mealLog.eatenAt();
        Instant end = t0.plus(policy.window());
        Map<GlucoseSource, double[]> totals = new LinkedHashMap<>();
        for (TreatmentEvent event : window.treatments()) {
            if (!event.countable() || !event.type().isBolus() || event.insulinUnits() == null
                    || event.insulinMeasure() != InsulinMeasure.DELIVERED) {
                continue;
            }
            Instant at = event.occurredAt();
            boolean own = mealLog.sourceEvent() != null && event.recordKey().equals(mealLog.sourceEvent().recordKey());
            boolean mealBolus = own || event.type() == TreatmentType.MEAL_BOLUS
                    && Duration.between(t0, at).abs().compareTo(policy.mealBolusRadius()) <= 0;
            boolean inWindow = !at.isBefore(t0) && at.isBefore(end);
            if (!mealBolus && !inWindow) {
                continue;
            }
            double[] values = totals.computeIfAbsent(event.source(), s -> new double[4]);
            if (mealBolus) {
                values[0]++;
                values[1] += event.insulinUnits();
            } else {
                values[2]++;
                values[3] += event.insulinUnits();
            }
        }
        List<InsulinView> views = new ArrayList<>();
        totals.forEach((source, v) -> views.add(new InsulinView(source.provider().name(), source.connectionId(),
                (int) v[0], v[1], (int) v[2], v[3])));
        return List.copyOf(views);
    }

    // =================================================================== comparison

    public ComparisonResponse comparison(String uid, String mealId, String referenceLogId) {
        checkMealId(mealId);
        Instant now = clock.instant();
        Meal meal = store.meal(uid, mealId).orElseThrow(() -> new MealRequestException(404, "MEAL_NOT_FOUND"));
        Instant historyFrom = now.minus(policy.comparisonHistory());
        List<MealLog> occurrences = store.logsOfMeal(uid, mealId, historyFrom, 500);
        MealLog reference;
        if (referenceLogId == null) {
            reference = occurrences.isEmpty() ? null : occurrences.get(0);
        } else {
            checkLogId(referenceLogId);
            reference = store.log(uid, referenceLogId).filter(l -> l.mealId().equals(mealId))
                    .orElseThrow(() -> new MealRequestException(404, "LOG_NOT_FOUND"));
        }
        if (reference == null) {
            return new ComparisonResponse(MealPolicy.METHODOLOGY_VERSION, mealId, meal.name(), null,
                    "CARBS_NOT_RECORDED", null, null, null, historyFrom, now, 0, 0, 0, 0, "INSUFFICIENT",
                    hourStats(List.of()), List.of(), List.of(), recurrence(List.of()));
        }
        Double refCarbs = reference.carbsGrams();
        Double carbsFrom = refCarbs == null ? null : Math.max(0, refCarbs - policy.carbTolerance());
        Double carbsTo = refCarbs == null ? null : refCarbs + policy.carbTolerance();
        if (reference.eatenAt().isBefore(historyFrom)) {
            // Only occurrences inside [historyFrom, now] may contribute. An older reference is not compared at all
            // (its own response stays available); nothing is analysed or read for it.
            return new ComparisonResponse(MealPolicy.METHODOLOGY_VERSION, mealId, meal.name(), reference.logId(),
                    refCarbs == null ? "CARBS_NOT_RECORDED" : "SIMILAR_CARBS", refCarbs, carbsFrom, carbsTo,
                    historyFrom, now, 0, 0, 0, 0, "REFERENCE_OUTSIDE_HORIZON", hourStats(List.of()), List.of(),
                    List.of(), recurrence(List.of()));
        }
        List<MealLog> group = new ArrayList<>();
        group.add(reference);
        int outside = 0;
        for (MealLog occurrence : occurrences) {
            if (occurrence.logId().equals(reference.logId())) {
                continue;
            }
            boolean inGroup = refCarbs == null ? occurrence.carbsGrams() == null
                    : occurrence.carbsGrams() != null
                            && Math.abs(occurrence.carbsGrams() - refCarbs) <= policy.carbTolerance() + 1e-9;
            if (inGroup) {
                group.add(occurrence);
            } else {
                outside++;
            }
        }
        // The reference first, then the most recent members, up to the analysis cap.
        List<MealLog> analyzed = new ArrayList<>(group.subList(0, Math.min(group.size(), policy.comparisonMax())));
        List<GlucoseSourceDocument> documents = sources.findAll(uid);
        List<OccurrenceView> views = new ArrayList<>();
        List<Result> results = new ArrayList<>();
        for (MealLog occurrence : analyzed) {
            // Each occurrence reads its own bounded neighbourhood (never one capped read across the whole span).
            Window window = load(uid, documents, List.of(occurrence), now);
            Result result = analyze(occurrence, window, now);
            results.add(result);
            views.add(new OccurrenceView(occurrence.logId(), occurrence.eatenAt(), occurrence.carbsGrams(),
                    result.source() == null ? null : result.source().provider().name(), result.measurement().name(),
                    result.context().name(), result.userReportedNoAdditionalFood(), view(result.baseline()),
                    result.milestones().stream().map(MealIntelligenceService::view).toList(), view(result.full()),
                    result.full().sustainedHigh(), result.full().sustainedLow(), result.completeAndClean()));
        }
        List<HourStats> hours = hourStats(results);
        boolean compared = hours.stream().anyMatch(h -> h.n() >= policy.minComparable());
        List<CurveView> curves = new ArrayList<>();
        for (int i = 0; i < analyzed.size() && curves.size() < policy.curvesMax(); i++) {
            Result result = results.get(i);
            if (result.measurement() == MeasurementStatus.AVAILABLE) {
                curves.add(new CurveView(analyzed.get(i).logId(), analyzed.get(i).eatenAt(), result.context().name(),
                        result.curve().stream().map(MealIntelligenceService::view).toList()));
            }
        }
        List<RecurrenceView> recurrence = recurrence(results.stream()
                .filter(Result::completeAndClean).toList(), analyzed, results);
        return new ComparisonResponse(MealPolicy.METHODOLOGY_VERSION, mealId, meal.name(), reference.logId(),
                refCarbs == null ? "CARBS_NOT_RECORDED" : "SIMILAR_CARBS", refCarbs, carbsFrom, carbsTo,
                historyFrom, now, group.size(), analyzed.size(), group.size() - analyzed.size(), outside,
                compared ? "COMPARED" : "INSUFFICIENT", hours, views, curves, recurrence);
    }

    private List<HourStats> hourStats(List<Result> results) {
        List<HourStats> hours = new ArrayList<>();
        for (int hour = 1; hour <= policy.window().toHours(); hour++) {
            int n = 0;
            int noFood = 0;
            double sum = 0;
            double deltaSum = 0;
            int deltas = 0;
            Double min = null;
            Double max = null;
            Map<String, Integer> excluded = new TreeMap<>();
            for (Result result : results) {
                Milestone milestone = result.milestones().get(hour - 1);
                if (!milestone.comparable()) {
                    excluded.merge(milestone.exclusion().name(), 1, Integer::sum);
                    continue;
                }
                double value = milestone.sample().mgDl();
                n++;
                noFood += result.userReportedNoAdditionalFood() ? 1 : 0;
                sum += value;
                if (milestone.deltaMgDl() != null) {
                    deltaSum += milestone.deltaMgDl();
                    deltas++;
                }
                min = min == null ? value : Math.min(min, value);
                max = max == null ? value : Math.max(max, value);
            }
            boolean enough = n >= policy.minComparable();
            hours.add(new HourStats(hour, n, noFood, enough ? sum / n : null,
                    enough && deltas == n ? deltaSum / n : null, enough ? min : null, enough ? max : null,
                    Map.copyOf(excluded)));
        }
        return List.copyOf(hours);
    }

    private List<RecurrenceView> recurrence(List<Result> eligible) {
        return recurrence(eligible, List.of(), List.of());
    }

    /** Recurrence over complete, comparable occurrences only (full 4-hour window, no known or possible overlap). */
    private List<RecurrenceView> recurrence(List<Result> eligible, List<MealLog> analyzed, List<Result> all) {
        // Why analysed occurrences are not in the denominator: never silently dropped.
        Map<String, Integer> notEligible = new TreeMap<>();
        for (Result result : all) {
            if (result.completeAndClean()) {
                continue;
            }
            String reason = result.measurement() != MeasurementStatus.AVAILABLE
                    ? "MEASUREMENT_" + result.measurement().name()
                    : result.milestones().stream().filter(m -> !m.comparable()).findFirst()
                            .map(m -> m.exclusion().name()).orElse("NOT_COMPARABLE");
            notEligible.merge(reason, 1, Integer::sum);
        }
        int horizon = (int) policy.window().toHours();
        List<RecurrenceView> views = new ArrayList<>();
        for (String kind : List.of("HIGH", "LOW")) {
            List<String> ids = new ArrayList<>();
            List<Instant> dates = new ArrayList<>();
            int noFood = 0;
            for (int i = 0; i < all.size(); i++) {
                Result result = all.get(i);
                if (!result.completeAndClean()) {
                    continue;
                }
                boolean hit = kind.equals("HIGH") ? result.full().sustainedHigh() : result.full().sustainedLow();
                if (hit) {
                    ids.add(analyzed.get(i).logId());
                    dates.add(analyzed.get(i).eatenAt());
                    noFood += result.userReportedNoAdditionalFood() ? 1 : 0;
                }
            }
            int n = eligible.size();
            String status = n < policy.recurrenceMinEligible() ? "INSUFFICIENT_EVIDENCE"
                    : ids.size() >= policy.recurrenceMinAffected()
                            && ids.size() >= policy.recurrenceMinShare() * n - 1e-9 ? "RECURRING" : "NOT_RECURRING";
            views.add(new RecurrenceView(kind, status, ids.size(), n, policy.recurrenceMinShare(),
                    policy.recurrenceMinAffected(), policy.recurrenceMinEligible(), List.copyOf(ids),
                    List.copyOf(dates), noFood, horizon, Map.copyOf(notEligible)));
        }
        return List.copyOf(views);
    }

    // =================================================================== data loading

    /**
     * Canonical data around one or more meals: CGM series per source, treatments, and the user's other logs.
     *
     * @param logsComplete {@code false} when more logs exist in the span than were read: the context is then unknown
     */
    record Window(List<Series> series, List<TreatmentEvent> treatments, List<MealLog> logs, boolean logsComplete) {
    }

    /**
     * One bounded read per source and collection for the span [first meal - 4h, last meal + 4h + milestone tolerance],
     * and one read of the user's logs in that span, capped at {@link #NEIGHBOUR_LOGS_MAX} and checked for truncation.
     */
    private Window load(String uid, List<GlucoseSourceDocument> documents, List<MealLog> meals, Instant now) {
        Instant first = meals.stream().map(MealLog::eatenAt).min(Instant::compareTo).orElse(now);
        Instant last = meals.stream().map(MealLog::eatenAt).max(Instant::compareTo).orElse(now);
        Instant to = last.plus(policy.window()).plus(policy.milestoneTolerance()).plusSeconds(1);
        List<MealLog> logs = store.logs(uid, first.minus(policy.priorWindow()), to, NEIGHBOUR_LOGS_MAX + 1);
        boolean logsComplete = logs.size() <= NEIGHBOUR_LOGS_MAX;
        if (!logsComplete) {
            logs = logs.subList(0, NEIGHBOUR_LOGS_MAX);
        }
        Instant from = first.minus(policy.priorWindow()).minus(policy.baselineTolerance());
        List<Series> series = new ArrayList<>();
        List<TreatmentEvent> treatments = new ArrayList<>();
        for (GlucoseSourceDocument document : documents) {
            CollectionState readings = document.state(GlucoseCollection.READINGS);
            if (overlaps(readings, from, to)) {
                List<Sample> samples = cgm(records.findReadings(uid, document.source(), from, to));
                if (!samples.isEmpty()) {
                    series.add(new Series(document.source(), samples, observedThrough(document, now)));
                }
            }
            if (overlaps(document.state(GlucoseCollection.TREATMENTS), from, to)) {
                treatments.addAll(records.findTreatments(uid, document.source(), from, to));
            }
        }
        return new Window(series, treatments, logs, logsComplete);
    }

    private Result analyze(MealLog mealLog, Window window, Instant now) {
        Instant t0 = mealLog.eatenAt();
        Instant from = t0.minus(policy.priorWindow());
        // Inclusive: an intake up to the +4h milestone's tolerance can still affect the +4h reading.
        Instant to = t0.plus(policy.window()).plus(policy.milestoneTolerance());
        List<Intake> intakes = new ArrayList<>();
        Set<String> linked = new HashSet<>();
        for (MealLog other : window.logs()) {
            if (other.sourceEvent() != null) {
                linked.add(other.sourceEvent().recordKey());
            }
            if (!other.logId().equals(mealLog.logId()) && !other.eatenAt().isBefore(from)
                    && !other.eatenAt().isAfter(to)) {
                intakes.add(new Intake(other.eatenAt(), IntakeKind.CONFIRMED_MEAL));
            }
        }
        if (mealLog.sourceEvent() != null) {
            linked.add(mealLog.sourceEvent().recordKey());
        }
        // Carbohydrate events of every source, reconciled so that one real entry recorded by two sources (and the copy
        // of a linked event) is recognized; a declined suggestion still counts as possible intake.
        List<TreatmentEvent> carbs = window.treatments().stream().filter(e -> e.countable()
                && e.carbsGrams() != null && e.carbsGrams() > 0 && !e.occurredAt().isBefore(from)
                && !e.occurredAt().isAfter(to)).toList();
        Set<Instant> seen = new HashSet<>();
        for (ReconciledTreatment item : reconciler.reconcileTreatments(carbs)) {
            TreatmentEvent event = item.event();
            String counterpart = item.carbs() == null ? null : item.carbs().counterpart();
            if (linked.contains(event.recordKey()) || counterpart != null && linked.contains(counterpart)
                    || !seen.add(event.occurredAt())) {
                continue;
            }
            boolean close = Duration.between(t0, event.occurredAt()).abs().compareTo(policy.sameMealRadius()) <= 0;
            intakes.add(new Intake(event.occurredAt(), close && mealLog.sourceEvent() == null
                    ? IntakeKind.POSSIBLE_SAME_MEAL : IntakeKind.POSSIBLE_CARBS));
        }
        MealContext context = mealLog.context();
        if (context != null && context.answer() == ContextAnswer.ADDITIONAL_FOOD) {
            intakes.add(new Intake(context.foodAt(), IntakeKind.REPORTED_FOOD));
        }
        return analyzer.analyze(t0, now, window.series(), intakes, context == null ? null : context.answer(),
                !window.logsComplete());
    }

    /** Countable CGM readings, chronological, one per instant (the lowest record key wins a same-instant tie). */
    private static List<Sample> cgm(List<GlucoseReading> stored) {
        List<GlucoseReading> list = new ArrayList<>(stored.stream()
                .filter(r -> r.measurementType() == MeasurementType.CGM && r.countable()
                        && Double.isFinite(r.valueMgDl()) && r.valueMgDl() > 0).toList());
        list.sort(Comparator.comparing(GlucoseReading::observedAt).thenComparing(GlucoseReading::recordKey));
        List<Sample> samples = new ArrayList<>();
        Instant last = null;
        for (GlucoseReading reading : list) {
            if (!reading.observedAt().equals(last)) {
                samples.add(new Sample(reading.observedAt(), reading.valueMgDl()));
                last = reading.observedAt();
            }
        }
        return samples;
    }

    /** Analytics rule: an import observed up to its last reading plus one cadence; a sync source also up to its last
     * successful synchronization. Never after now. */
    private static Instant observedThrough(GlucoseSourceDocument document, Instant now) {
        CollectionState state = document.state(GlucoseCollection.READINGS);
        Instant through = state.coverageTo() == null ? null : state.coverageTo().plus(Duration.ofMinutes(5));
        if (document.source().provider() != GlucoseProvider.CARELINK_CSV && state.lastSuccessAt() != null
                && (through == null || state.lastSuccessAt().isAfter(through))) {
            through = state.lastSuccessAt();
        }
        if (through == null || through.isAfter(now)) {
            return now;
        }
        return through;
    }

    private static boolean overlaps(CollectionState state, Instant from, Instant to) {
        return state.coverageFrom() != null && state.coverageTo() != null && state.coverageFrom().isBefore(to)
                && !state.coverageTo().isBefore(from);
    }

    // =================================================================== validation and views

    private Map<String, Meal> mealsById(String uid) {
        Map<String, Meal> map = new HashMap<>();
        for (Meal meal : store.meals(uid)) {
            map.put(meal.mealId(), meal);
        }
        return map;
    }

    private static String name(String raw) {
        String name = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.codePointCount(0, name.length()) > MealModels.MAX_NAME_CHARS
                || name.chars().anyMatch(Character::isISOControl)) {
            throw new MealRequestException(400, "INVALID_NAME");
        }
        return name;
    }

    private static String text(String raw, int max, String code) {
        if (raw == null) {
            return null;
        }
        String text = raw.strip();
        if (text.isEmpty()) {
            return null;
        }
        if (text.codePointCount(0, text.length()) > max
                || text.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n')) {
            throw new MealRequestException(400, code);
        }
        return text;
    }

    private static Instant eatenAt(Instant value, Instant now) {
        if (value == null || value.isAfter(now.plus(FUTURE_SLACK)) || value.isBefore(now.minus(MAX_PAST))) {
            throw new MealRequestException(400, "INVALID_MEAL_TIME");
        }
        return value;
    }

    private static Double carbs(Double value) {
        if (value == null) {
            return null;
        }
        if (!Double.isFinite(value) || value < 0 || value > MAX_CARBS) {
            throw new MealRequestException(400, "INVALID_CARBS");
        }
        return value;
    }

    private static void checkMealId(String mealId) {
        if (mealId == null || !MEAL_ID.matcher(mealId).matches()) {
            throw new MealRequestException(400, "INVALID_MEAL_ID");
        }
    }

    private static void checkLogId(String logId) {
        if (logId == null || !ID.matcher(logId).matches()) {
            throw new MealRequestException(400, "INVALID_LOG_ID");
        }
    }

    private String newId() {
        byte[] bytes = new byte[15];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static MealView view(Meal meal) {
        return new MealView(meal.mealId(), meal.name(), meal.archived(), meal.createdAt());
    }

    private static LogView view(MealLog log, Map<String, Meal> meals) {
        Meal meal = meals.get(log.mealId());
        SourceEventRef event = log.sourceEvent();
        MealContext context = log.context();
        return new LogView(log.logId(), log.mealId(), meal == null ? null : meal.name(),
                meal != null && meal.archived(), log.eatenAt(), log.carbsGrams(),
                log.carbsOrigin() == null ? null : log.carbsOrigin().name(), log.note(), log.origin().name(),
                event == null ? null : event.provider().name(), event == null ? null : event.eventAt(),
                event == null ? null : event.recordedCarbsGrams(),
                context == null ? null : new ContextView(context.answer().name(), context.foodAt(),
                        context.description(), context.factors().stream().map(Enum::name).toList(), context.note(),
                        context.viaQuestion(), context.answeredAt()),
                log.followUp() == null ? null : log.followUp().name(), log.createdAt());
    }

    private static PointView view(Point point) {
        return point == null ? null : new PointView(point.at(), point.mgDl(), point.offsetMinutes());
    }

    private static MilestoneView view(Milestone milestone) {
        return new MilestoneView(milestone.hour(), milestone.target(), milestone.status().name(),
                view(milestone.sample()), milestone.deltaMgDl(),
                milestone.exclusion() == null ? null : milestone.exclusion().name());
    }

    private static SegmentView view(Segment segment) {
        return segment == null ? null : new SegmentView(segment.from(), segment.to(), segment.minutes(),
                segment.readings(), view(segment.peak()), segment.peakDelta(), view(segment.low()),
                segment.lowDelta(), segment.coveragePercent(), segment.gapCount(), segment.gapMinutes(),
                segment.sustainedHigh(), segment.sustainedLow());
    }

}
