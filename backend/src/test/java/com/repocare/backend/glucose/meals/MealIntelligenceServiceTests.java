package com.repocare.backend.glucose.meals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.repository.InMemoryGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.InMemoryGlucoseSourceRepository;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.meals.MealDtos.ComparisonResponse;
import com.repocare.backend.glucose.meals.MealDtos.ContextRequest;
import com.repocare.backend.glucose.meals.MealDtos.CreateLogRequest;
import com.repocare.backend.glucose.meals.MealDtos.CreatedLogResponse;
import com.repocare.backend.glucose.meals.MealDtos.HourStats;
import com.repocare.backend.glucose.meals.MealDtos.LogView;
import com.repocare.backend.glucose.meals.MealDtos.MilestoneView;
import com.repocare.backend.glucose.meals.MealDtos.OccurrenceView;
import com.repocare.backend.glucose.meals.MealDtos.PromptsResponse;
import com.repocare.backend.glucose.meals.MealDtos.RecurrenceView;
import com.repocare.backend.glucose.meals.MealDtos.ResponseView;
import com.repocare.backend.glucose.meals.MealDtos.SuggestionView;
import com.repocare.backend.glucose.meals.MealIntelligenceService.MealRequestException;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

/** The meal service over real canonical ingestion and in-memory storage. Synthetic data and meal names only. */
class MealIntelligenceServiceTests {

    private static final String UID = "user-a";
    private static final String OTHER = "user-b";
    private static final Instant NOW = Instant.parse("2026-03-10T20:00:00Z");
    private static final GlucoseSource NS = GlucoseFixtures.NIGHTSCOUT;
    private static final GlucoseSource CSV = new GlucoseSource(GlucoseProvider.CARELINK_CSV, "csv-1");

    /** A clock tests can move. */
    static final class MovableClock extends Clock {
        Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final MovableClock clock = new MovableClock(NOW);
    private final InMemoryGlucoseRecordRepository records = new InMemoryGlucoseRecordRepository();
    private final InMemoryGlucoseSourceRepository sources = new InMemoryGlucoseSourceRepository();
    private final InMemoryMealStore store = new InMemoryMealStore();
    private final GlucoseIngestionService ingestion = new GlucoseIngestionService(
            new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
            new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);
    private final MealIntelligenceService service = new MealIntelligenceService(store, records, sources,
            new CrossSourceReconciler(CrossSourceReconciler.Policy.DEFAULT), MealPolicy.DEFAULT, clock);
    private int ids;

    // ------------------------------------------------------------------ fixtures

    private static Instant at(Instant base, long minutes) {
        return base.plus(Duration.ofMinutes(minutes));
    }

    /** Nightscout CGM every 5 minutes for minutes [from, to] around {@code base}. */
    private void nsReadings(String uid, Instant base, int from, int to, IntFunction<Double> value) {
        List<RawGlucoseRecord> raws = new ArrayList<>();
        for (int m = from; m <= to; m += 5) {
            Double v = value.apply(m);
            if (v != null) {
                raws.add(GlucoseFixtures.reading("r-" + base.getEpochSecond() + "-" + m, at(base, m), v));
            }
        }
        ingestion.ingestReadings(uid, NS, raws, null);
    }

    private void csvReadings(String uid, Instant base, int from, int to, IntFunction<Double> value) {
        List<RawGlucoseRecord> raws = new ArrayList<>();
        for (int m = from; m <= to; m += 5) {
            String local = at(base, m).atZone(ZoneId.of("Asia/Riyadh")).toLocalDateTime().toString()
                    .replace('T', ' ');
            raws.add(new RawGlucoseRecord(null, value.apply(m), "mg/dL", SourceTimestamp.ofLocalText(local,
                    "Asia/Riyadh"), null, null, MeasurementType.CGM, null));
        }
        ingestion.ingestReadings(uid, CSV, raws, null);
    }

    private void nsCarbs(String uid, String id, Instant at, double grams) {
        ingestion.ingestTreatments(uid, NS, List.of(GlucoseFixtures.carbs(id, at, grams)), null);
    }

    private static double rise(int minute) {
        if (minute <= 0) {
            return 120;
        }
        return minute <= 90 ? 120 + minute : 210 - (minute - 90) * 0.5;
    }

    private String meal(String uid, String name) {
        return service.createMeal(uid, name).mealId();
    }

    private String requestId() {
        return "request-" + (++ids) + "-000";
    }

    private LogView log(String uid, String mealId, Instant eatenAt, Double carbs) {
        return service.createLog(uid, new CreateLogRequest(requestId(), mealId, eatenAt, carbs, null, null)).log();
    }

    private PromptsResponse prompts() {
        return service.prompts(UID);
    }

    private static void rejected(Runnable call, int status, String code) {
        assertThatThrownBy(call::run).isInstanceOf(MealRequestException.class).satisfies(e -> {
            assertThat(((MealRequestException) e).status()).isEqualTo(status);
            assertThat(((MealRequestException) e).code()).isEqualTo(code);
        });
    }

    // ------------------------------------------------------------------ library

    @Test
    void namesAreReusableNormalizedAndRenamingKeepsOccurrences() {
        String shawarma = meal(UID, "Chicken  Shawarma");
        rejected(() -> service.createMeal(UID, "chicken shawarma "), 409, "MEAL_NAME_EXISTS");
        String arabic = meal(UID, "شاورما دجاج");
        rejected(() -> service.createMeal(UID, "شَاوِرما دجاج"), 409, "MEAL_NAME_EXISTS");
        rejected(() -> service.createMeal(UID, "  "), 400, "INVALID_NAME");
        rejected(() -> service.createMeal(UID, "x".repeat(61)), 400, "INVALID_NAME");
        // Similar is not the same food.
        meal(UID, "Chicken Shawarma Plate");

        LogView first = log(UID, shawarma, at(NOW, -600), 60.0);
        service.updateMeal(UID, shawarma, new MealDtos.UpdateMealRequest("Shawarma wrap", null));
        assertThat(service.logs(UID, null, null).logs()).singleElement()
                .satisfies(l -> {
                    assertThat(l.logId()).isEqualTo(first.logId());
                    assertThat(l.mealName()).isEqualTo("Shawarma wrap");
                });
        rejected(() -> service.updateMeal(UID, shawarma, new MealDtos.UpdateMealRequest("شاورما دجاج", null)),
                409, "MEAL_NAME_EXISTS");

        // An archived name may be created again; the archived meal and its history stay.
        service.updateMeal(UID, arabic, new MealDtos.UpdateMealRequest(null, true));
        assertThat(meal(UID, "شاورما دجاج")).isNotEqualTo(arabic);
        assertThat(service.meals(UID).meals()).hasSize(4);
        assertThat(service.meals(OTHER).meals()).isEmpty();
    }

    // ------------------------------------------------------------------ manual logging

    @Test
    void aManualLogNeedsNoCarbsAndNoGlucoseData() {
        String mealId = meal(UID, "Lentil soup");
        LogView logged = log(UID, mealId, at(NOW, -20), null);

        assertThat(logged.carbsGrams()).isNull();
        assertThat(logged.carbsOrigin()).isNull();
        assertThat(logged.origin()).isEqualTo("MANUAL");
        ResponseView response = service.response(UID, logged.logId());
        assertThat(response.measurement()).isEqualTo("AWAITING_DATA");
        assertThat(response.provider()).isNull();
        assertThat(response.milestones()).allSatisfy(m -> assertThat(m.status()).isEqualTo("PENDING"));
        assertThat(response.insulin()).isEmpty();
        assertThat(response.insulinComplete()).isFalse();
        assertThat(response.sourceEvidence()).isEqualTo("NONE");

        rejected(() -> log(UID, mealId, at(NOW, 10), null), 400, "INVALID_MEAL_TIME");
        rejected(() -> log(UID, mealId, at(NOW, -60), -1.0), 400, "INVALID_CARBS");
        rejected(() -> log(UID, mealId, at(NOW, -60), 501.0), 400, "INVALID_CARBS");
        rejected(() -> service.createLog(UID, new CreateLogRequest("bad id", mealId, NOW, null, null, null)), 400,
                "INVALID_REQUEST_ID");
        rejected(() -> log(UID, "unknownmeal123", NOW, null), 404, "MEAL_NOT_FOUND");
    }

    @Test
    void aCsvOnlyUserLogsRetrospectivelyAndGetsAnObservedResponse() {
        Instant meal = at(NOW, -24 * 60);
        csvReadings(UID, meal, -60, 300, MealIntelligenceServiceTests::rise);
        String mealId = meal(UID, "Kabsa");
        LogView logged = log(UID, mealId, meal, 75.0);

        ResponseView response = service.response(UID, logged.logId());
        assertThat(response.provider()).isEqualTo("CARELINK_CSV");
        assertThat(response.measurement()).isEqualTo("AVAILABLE");
        assertThat(response.baseline().mgDl()).isEqualTo(120.0);
        assertThat(response.milestones()).extracting(m -> m.sample().mgDl()).containsExactly(180.0, 195.0, 165.0,
                135.0);
        assertThat(response.full().peak().mgDl()).isEqualTo(210.0);
        // No suggestions are ever made from an import.
        ingestion.ingestTreatments(UID, CSV, List.of(new RawTreatmentRecord(null, TreatmentType.CARBOHYDRATE,
                "BWZ", SourceTimestamp.ofLocalText(at(NOW, -30).atZone(ZoneId.of("Asia/Riyadh"))
                        .toLocalDateTime().toString().replace('T', ' '), "Asia/Riyadh"), null, 40.0, null, null,
                null, List.of(), null)), null);
        assertThat(prompts().suggestions()).isEmpty();
    }

    @Test
    void aRepeatedRequestIdReturnsTheSameLogAndCorrectionsAndRemovalWork() {
        String mealId = meal(UID, "Oats");
        CreateLogRequest request = new CreateLogRequest("retry-0001", mealId, at(NOW, -30), 40.0, "with milk",
                null);
        CreatedLogResponse first = service.createLog(UID, request);
        CreatedLogResponse again = service.createLog(UID, request);
        assertThat(first.replayed()).isFalse();
        assertThat(again.replayed()).isTrue();
        assertThat(again.log().logId()).isEqualTo(first.log().logId());
        assertThat(service.logs(UID, null, null).logs()).hasSize(1);

        LogView corrected = service.updateLog(UID, "retry-0001", new MealDtos.UpdateLogRequest(null, at(NOW, -45),
                null, true, null, true));
        assertThat(corrected.eatenAt()).isEqualTo(at(NOW, -45));
        assertThat(corrected.carbsGrams()).isNull();
        assertThat(corrected.note()).isNull();

        service.deleteLog(UID, "retry-0001");
        assertThat(service.logs(UID, null, null).logs()).isEmpty();
        rejected(() -> service.deleteLog(UID, "retry-0001"), 404, "LOG_NOT_FOUND");
    }

    // ------------------------------------------------------------------ suggestions

    @Test
    void recentNightscoutCarbsAreSuggestedOnceAndDecisionsAreDurable() {
        nsCarbs(UID, "c-old", at(NOW, -25 * 60), 50);
        nsCarbs(UID, "c-1", at(NOW, -20), 60);
        nsCarbs(UID, "c-2", at(NOW, -90), 30);
        nsCarbs(UID, "c-3", at(NOW, -200), 15);
        nsCarbs(UID, "c-4", at(NOW, -300), 20);
        ingestion.ingestTreatments(UID, NS, List.of(GlucoseFixtures.bolus("b-1", at(NOW, -10), 3.0, null)), null);

        List<SuggestionView> shown = prompts().suggestions();
        assertThat(shown).extracting(SuggestionView::carbsGrams).containsExactly(60.0, 30.0, 15.0);
        assertThat(shown.get(0).eventAt()).isEqualTo(at(NOW, -20));

        service.decide(UID, shown.get(1).token(), "NOT_A_MEAL");
        service.decide(UID, shown.get(2).token(), "SKIPPED");
        assertThat(prompts().suggestions()).extracting(SuggestionView::carbsGrams).containsExactly(60.0, 20.0);
        // Repeating a decision changes nothing.
        service.decide(UID, shown.get(2).token(), "NOT_A_MEAL");
        assertThat(prompts().suggestions()).hasSize(2);

        // Older than 24 hours: expired, never resurrected.
        clock.now = at(NOW, 24 * 60);
        assertThat(prompts().suggestions()).isEmpty();
        rejected(() -> service.decide(UID, shown.get(0).token(), "SKIPPED"), 410, "SUGGESTION_EXPIRED");
    }

    @Test
    void confirmingASuggestionKeepsBothTimesAndRecordedCarbs() {
        nsCarbs(UID, "c-1", at(NOW, -20), 60);
        String mealId = meal(UID, "Chicken Shawarma");
        String token = prompts().suggestions().get(0).token();

        LogView logged = service.createLog(UID, new CreateLogRequest(requestId(), mealId, at(NOW, -35), null, null,
                token)).log();
        assertThat(logged.origin()).isEqualTo("SUGGESTION");
        assertThat(logged.eatenAt()).isEqualTo(at(NOW, -35));
        assertThat(logged.sourceEventAt()).isEqualTo(at(NOW, -20));
        assertThat(logged.carbsGrams()).isEqualTo(60.0);
        assertThat(logged.carbsOrigin()).isEqualTo("RECORDED");
        assertThat(prompts().suggestions()).isEmpty();

        // The same event never creates a second log, whatever the request id.
        rejected(() -> service.createLog(UID, new CreateLogRequest(requestId(), mealId, at(NOW, -20), 70.0, null,
                token)), 409, "EVENT_ALREADY_DECIDED");
        assertThat(service.logs(UID, null, null).logs()).hasSize(1);
        // Canonical storage got no second carbohydrate event.
        assertThat(records.findTreatments(UID, NS, at(NOW, -60), NOW)).hasSize(1);

        // Removing the log releases the event; it may be confirmed again.
        service.deleteLog(UID, logged.logId());
        assertThat(prompts().suggestions()).hasSize(1);
    }

    @Test
    void aUserEnteredAmountIsKeptApartFromTheRecordedOne() {
        nsCarbs(UID, "c-1", at(NOW, -20), 60);
        String mealId = meal(UID, "Pizza");
        String token = prompts().suggestions().get(0).token();
        LogView logged = service.createLog(UID, new CreateLogRequest(requestId(), mealId, at(NOW, -20), 80.0, null,
                token)).log();
        assertThat(logged.carbsGrams()).isEqualTo(80.0);
        assertThat(logged.carbsOrigin()).isEqualTo("USER_ENTERED");
        assertThat(logged.recordedCarbsGrams()).isEqualTo(60.0);
    }

    @Test
    void concurrentConfirmationsOfOneEventCreateExactlyOneLog() throws Exception {
        nsCarbs(UID, "c-1", at(NOW, -20), 60);
        String mealId = meal(UID, "Rice");
        String token = prompts().suggestions().get(0).token();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Callable<String>> calls = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String requestId = "concurrent-" + i + "-000";
            calls.add(() -> {
                try {
                    return service.createLog(UID, new CreateLogRequest(requestId, mealId, at(NOW, -20), null, null,
                            token)).replayed() ? "REPLAY" : "CREATED";
                } catch (MealRequestException conflict) {
                    return conflict.code();
                }
            });
        }
        List<String> outcomes = new ArrayList<>();
        for (Future<String> future : pool.invokeAll(calls)) {
            outcomes.add(future.get());
        }
        pool.shutdown();
        assertThat(outcomes).containsOnlyOnce("CREATED");
        assertThat(outcomes.stream().filter("EVENT_ALREADY_DECIDED"::equals)).hasSize(7);
        assertThat(service.logs(UID, null, null).logs()).hasSize(1);
    }

    @Test
    void aUniqueNearbyManualLogIsOfferedForLinkingAndLinkingIsIdempotent() {
        String mealId = meal(UID, "Burger");
        LogView manual = log(UID, mealId, at(NOW, -40), null);
        nsCarbs(UID, "c-1", at(NOW, -30), 70);

        SuggestionView suggestion = prompts().suggestions().get(0);
        assertThat(suggestion.linkCandidate().logId()).isEqualTo(manual.logId());
        LogView linked = service.link(UID, suggestion.token(), manual.logId());
        assertThat(linked.sourceEventAt()).isEqualTo(at(NOW, -30));
        assertThat(linked.carbsGrams()).isNull();
        assertThat(service.link(UID, suggestion.token(), manual.logId()).logId()).isEqualTo(manual.logId());
        assertThat(prompts().suggestions()).isEmpty();

        // Two nearby manual logs: no candidate is guessed.
        log(UID, mealId, at(NOW, -70), null);
        log(UID, mealId, at(NOW, -65), null);
        nsCarbs(UID, "c-2", at(NOW, -75), 20);
        assertThat(prompts().suggestions()).singleElement().satisfies(s -> assertThat(s.linkCandidate()).isNull());
    }

    @Test
    void suggestionTokensAreOneWayAndBoundToTheUser() {
        nsCarbs(UID, "c-private", at(NOW, -20), 60);
        String token = prompts().suggestions().get(0).token();

        // Request logs record URL paths: the token must not reveal the record or the meal time.
        assertThat(token).startsWith("s2.").hasSize(46);
        String decoded = new String(java.util.Base64.getUrlDecoder().decode(token.substring(3)),
                java.nio.charset.StandardCharsets.ISO_8859_1);
        assertThat(token + decoded).doesNotContain("c-private")
                .doesNotContain(Long.toString(at(NOW, -20).toEpochMilli())).doesNotContain(UID);
        rejected(() -> service.decide(UID, "v1|NIGHTSCOUT|site-1|c-private|0", "SKIPPED"), 400,
                "INVALID_SUGGESTION");
        rejected(() -> service.decide(UID, "s2.not-base64!", "SKIPPED"), 400, "INVALID_SUGGESTION");
        rejected(() -> service.decide(UID, "s2." + "A".repeat(43), "SKIPPED"), 404, "EVENT_NOT_FOUND");
        // The same event seen by another account would have a different token.
        nsCarbs(OTHER, "c-private", at(NOW, -20), 60);
        assertThat(service.prompts(OTHER).suggestions().get(0).token()).isNotEqualTo(token);
        service.decide(UID, token, "SKIPPED");
        assertThat(service.prompts(OTHER).suggestions()).hasSize(1);
    }

    @Test
    void anotherUserCannotSeeChangeOrConfirmAnything() {
        nsCarbs(UID, "c-1", at(NOW, -20), 60);
        String mealId = meal(UID, "Dates");
        LogView logged = log(UID, mealId, at(NOW, -60), null);
        String token = prompts().suggestions().get(0).token();

        rejected(() -> service.response(OTHER, logged.logId()), 404, "LOG_NOT_FOUND");
        rejected(() -> service.deleteLog(OTHER, logged.logId()), 404, "LOG_NOT_FOUND");
        rejected(() -> service.updateMeal(OTHER, mealId, new MealDtos.UpdateMealRequest("x", null)), 404,
                "MEAL_NOT_FOUND");
        String theirMeal = meal(OTHER, "Dates");
        rejected(() -> service.createLog(OTHER, new CreateLogRequest(requestId(), theirMeal, at(NOW, -20), null,
                null, token)), 404, "EVENT_NOT_FOUND");
        rejected(() -> service.link(OTHER, token, logged.logId()), 404, "EVENT_NOT_FOUND");
        assertThat(service.logs(OTHER, null, null).logs()).isEmpty();
        assertThat(service.prompts(OTHER).suggestions()).isEmpty();
    }

    @Test
    void turningPromptsOffHidesSuggestionsAndQuestions() {
        nsCarbs(UID, "c-1", at(NOW, -20), 60);
        service.savePreferences(UID, false);
        PromptsResponse prompts = prompts();
        assertThat(prompts.promptsEnabled()).isFalse();
        assertThat(prompts.suggestions()).isEmpty();
        service.savePreferences(UID, true);
        assertThat(prompts().suggestions()).hasSize(1);
    }

    // ------------------------------------------------------------------ evidence, overlap and context

    @Test
    void aSourceDeletionInvalidatesTheEvidenceButKeepsTheUsersLog() {
        nsCarbs(UID, "c-1", at(NOW, -20), 60);
        String mealId = meal(UID, "Falafel");
        String token = prompts().suggestions().get(0).token();
        LogView logged = service.createLog(UID, new CreateLogRequest(requestId(), mealId, at(NOW, -20), null, null,
                token)).log();
        assertThat(service.response(UID, logged.logId()).sourceEvidence()).isEqualTo("VALID");

        ingestion.ingestTreatments(UID, NS, List.of(new RawTreatmentRecord("c-1", TreatmentType.CARBOHYDRATE,
                "Carb Correction", SourceTimestamp.ofEpochMillis(at(NOW, -20).toEpochMilli()), at(NOW, -1), 60.0,
                null, null, null, List.of(), null, true)), null);

        ResponseView after = service.response(UID, logged.logId());
        assertThat(after.sourceEvidence()).isEqualTo("INVALIDATED");
        assertThat(after.log().carbsGrams()).isEqualTo(60.0);
    }

    @Test
    void theMealsOwnEntryAndItsCsvCopyAreNotASecondMeal() {
        Instant meal = at(NOW, -6 * 60);
        nsReadings(UID, meal, -60, 300, MealIntelligenceServiceTests::rise);
        clock.now = at(meal, 10);
        nsCarbs(UID, "c-1", meal, 60);
        String mealId = meal(UID, "Shawarma");
        String token = prompts().suggestions().get(0).token();
        LogView logged = service.createLog(UID, new CreateLogRequest(requestId(), mealId, meal, null, null, token))
                .log();
        // The same entry also arrives from a CSV export, 16 seconds apart.
        String local = meal.plusSeconds(16).atZone(ZoneId.of("Asia/Riyadh")).toLocalDateTime().toString()
                .replace('T', ' ');
        ingestion.ingestTreatments(UID, CSV, List.of(new RawTreatmentRecord(null, TreatmentType.CARBOHYDRATE,
                "BWZ", SourceTimestamp.ofLocalText(local, "Asia/Riyadh"), null, 60.0, null, null, null, List.of(),
                null)), null);
        clock.now = NOW;

        ResponseView response = service.response(UID, logged.logId());
        assertThat(response.context()).isEqualTo("NO_KNOWN_OVERLAP");
        assertThat(response.milestones()).allSatisfy(m -> assertThat(m.exclusion()).isNull());
    }

    @Test
    void twoMealsCloseTogetherKeepEveryMeasurementAndMarkTheOverlap() {
        Instant first = at(NOW, -8 * 60);
        nsReadings(UID, first, -60, 420, m -> m <= 0 ? 120.0 : 150.0);
        String a = meal(UID, "Meal A");
        String b = meal(UID, "Meal B");
        LogView mealA = log(UID, a, first, 50.0);
        LogView mealB = log(UID, b, at(first, 120), 40.0);

        ResponseView responseA = service.response(UID, mealA.logId());
        assertThat(responseA.context()).isEqualTo("KNOWN_OVERLAP");
        assertThat(responseA.milestones()).extracting(MilestoneView::exclusion).containsExactly(null,
                "AFTER_NEXT_INTAKE", "AFTER_NEXT_INTAKE", "AFTER_NEXT_INTAKE");
        assertThat(responseA.milestones()).allSatisfy(m -> assertThat(m.sample()).isNotNull());
        assertThat(responseA.usable()).isNotNull();

        ResponseView responseB = service.response(UID, mealB.logId());
        assertThat(responseB.priorIntake()).isTrue();
        assertThat(responseB.milestones()).allSatisfy(m -> assertThat(m.exclusion()).isEqualTo("PRIOR_INTAKE"));

        // Moving meal B later than four hours after A releases A's milestones.
        service.updateLog(UID, mealB.logId(), new MealDtos.UpdateLogRequest(null, at(first, 245), null, null, null,
                null));
        assertThat(service.response(UID, mealA.logId()).milestones()).allSatisfy(m ->
                assertThat(m.exclusion()).isNull());
    }

    @Test
    void confirmingANearbyEventAsADifferentMealKeepsBothMealsAndAppliesOverlapRules() {
        Instant meal = at(NOW, -6 * 60);
        nsReadings(UID, meal, -60, 300, MealIntelligenceServiceTests::rise);
        String shawarma = meal(UID, "Shawarma");
        String dessert = meal(UID, "Dessert");
        clock.now = at(meal, 15);
        LogView manual = log(UID, shawarma, meal, 60.0);
        nsCarbs(UID, "c-1", at(meal, 10), 30);
        String token = prompts().suggestions().get(0).token();
        // The user says the entry was a dessert, not the logged shawarma: a second, separate meal.
        LogView second = service.createLog(UID, new CreateLogRequest(requestId(), dessert, at(meal, 10), null, null,
                token)).log();
        clock.now = NOW;

        assertThat(service.logs(UID, null, null).logs()).hasSize(2);
        ResponseView first = service.response(UID, manual.logId());
        assertThat(first.log().sourceEventAt()).isNull();
        assertThat(first.sourceEvidence()).isEqualTo("NONE");
        assertThat(first.context()).isEqualTo("KNOWN_OVERLAP");
        assertThat(first.nextIntakeKind()).isEqualTo("CONFIRMED_MEAL");
        assertThat(first.nextIntakeAt()).isEqualTo(at(meal, 10));
        assertThat(first.milestones()).allSatisfy(m -> assertThat(m.exclusion()).isEqualTo("AFTER_NEXT_INTAKE"));

        ResponseView dessertResponse = service.response(UID, second.logId());
        assertThat(dessertResponse.priorIntake()).isTrue();
        assertThat(dessertResponse.milestones()).allSatisfy(m ->
                assertThat(m.exclusion()).isEqualTo("PRIOR_INTAKE"));
        // The confirmed entry is the dessert's own: not an extra intake for it.
        assertThat(dessertResponse.nextIntakeAt()).isNull();
    }

    @Test
    void aDeclinedSuggestionStillCountsAsPossibleIntake() {
        Instant meal = at(NOW, -5 * 60);
        nsReadings(UID, meal, -60, 300, MealIntelligenceServiceTests::rise);
        String mealId = meal(UID, "Pasta");
        LogView logged = log(UID, mealId, meal, 70.0);
        clock.now = at(meal, 185);
        nsCarbs(UID, "low-treatment", at(meal, 180), 15);
        service.decide(UID, prompts().suggestions().get(0).token(), "NOT_A_MEAL");
        clock.now = NOW;

        ResponseView response = service.response(UID, logged.logId());
        assertThat(response.context()).isEqualTo("UNKNOWN_CONTEXT");
        assertThat(response.nextIntakeKind()).isEqualTo("POSSIBLE_CARBS");
        assertThat(response.milestones()).extracting(MilestoneView::exclusion).containsExactly(null, null,
                "AFTER_NEXT_INTAKE", "AFTER_NEXT_INTAKE");
    }

    @Test
    void contextAnswersUpdateTheResultAndAreValidated() {
        Instant meal = at(NOW, -5 * 60);
        nsReadings(UID, meal, -60, 300, MealIntelligenceServiceTests::rise);
        String mealId = meal(UID, "Sandwich");
        LogView logged = log(UID, mealId, meal, 45.0);

        service.setContext(UID, logged.logId(), new ContextRequest("ADDITIONAL_FOOD", at(meal, 150), "dates",
                null, null, false));
        ResponseView withFood = service.response(UID, logged.logId());
        assertThat(withFood.context()).isEqualTo("KNOWN_OVERLAP");
        // Reported at +150 min, treated as approximate (30 min earlier): from +2h on, nothing is unaffected.
        assertThat(withFood.nextIntakeAt()).isEqualTo(at(meal, 120));
        assertThat(withFood.milestones()).extracting(MilestoneView::exclusion).containsExactly(null,
                "AFTER_NEXT_INTAKE", "AFTER_NEXT_INTAKE", "AFTER_NEXT_INTAKE");

        service.setContext(UID, logged.logId(), new ContextRequest("NO_ADDITIONAL_FOOD", null, null, null, null,
                false));
        ResponseView none = service.response(UID, logged.logId());
        assertThat(none.userReportedNoAdditionalFood()).isTrue();
        assertThat(none.context()).isEqualTo("NO_KNOWN_OVERLAP");

        rejected(() -> service.setContext(UID, logged.logId(), new ContextRequest("NO_ADDITIONAL_FOOD", null, null,
                List.of("ACTIVITY"), null, false)), 400, "INVALID_CONTEXT");
        rejected(() -> service.setContext(UID, logged.logId(), new ContextRequest("MAYBE", null, null, null, null,
                false)), 400, "INVALID_ANSWER");
        rejected(() -> service.setContext(UID, logged.logId(), new ContextRequest("ADDITIONAL_FOOD",
                at(meal, 600), null, null, null, false)), 400, "INVALID_FOOD_TIME");
        LogView factor = service.setContext(UID, logged.logId(), new ContextRequest("OTHER_FACTOR", null, null,
                List.of("ACTIVITY", "PUMP_SENSOR_ISSUE"), "walk", false));
        assertThat(factor.context().factors()).containsExactly("ACTIVITY", "PUMP_SENSOR_ISSUE");
        assertThat(service.response(UID, logged.logId()).context()).isEqualTo("USER_REPORTED_FACTORS");
    }

    @Test
    void insulinIsContextPerSourceAndNeverATotal() {
        Instant meal = at(NOW, -5 * 60);
        nsReadings(UID, meal, -60, 300, MealIntelligenceServiceTests::rise);
        ingestion.ingestTreatments(UID, NS, List.of(
                new RawTreatmentRecord("mb-1", TreatmentType.MEAL_BOLUS, "Meal Bolus",
                        SourceTimestamp.ofEpochMillis(at(meal, -5).toEpochMilli()), null, null, 5.0,
                        InsulinMeasure.DELIVERED, null, List.of(), null),
                GlucoseFixtures.bolus("auto-1", at(meal, 60), 0.4, null),
                new RawTreatmentRecord("p-1", TreatmentType.BOLUS, "Bolus",
                        SourceTimestamp.ofEpochMillis(at(meal, 90).toEpochMilli()), null, null, 2.0,
                        InsulinMeasure.PROGRAMMED, null, List.of(), null)), null);
        String mealId = meal(UID, "Biryani");
        LogView logged = log(UID, mealId, meal, 80.0);

        ResponseView response = service.response(UID, logged.logId());
        assertThat(response.insulinComplete()).isFalse();
        assertThat(response.insulin()).singleElement().satisfies(i -> {
            assertThat(i.provider()).isEqualTo("NIGHTSCOUT");
            assertThat(i.mealLinkedBoluses()).isEqualTo(1);
            assertThat(i.mealLinkedUnits()).isEqualTo(5.0);
            assertThat(i.otherBoluses()).isEqualTo(1);
            assertThat(i.otherUnits()).isEqualTo(0.4);
        });
    }

    // ------------------------------------------------------------------ follow-up question

    @Test
    void oneQuestionAfterASustainedHighThenNeverAgain() {
        Instant meal = at(NOW, -5 * 60);
        nsReadings(UID, meal, -60, 300, m -> m >= 60 && m <= 120 ? 280.0 : 140.0);
        String mealId = meal(UID, "Chicken Shawarma");
        clock.now = at(meal, 15);
        LogView logged = log(UID, mealId, meal, 60.0);
        clock.now = NOW;

        MealDtos.QuestionView question = prompts().question();
        assertThat(question.logId()).isEqualTo(logged.logId());
        assertThat(question.kind()).isEqualTo("HIGH");
        assertThat(question.from()).isEqualTo(at(meal, 60));
        assertThat(question.mealName()).isEqualTo("Chicken Shawarma");
        assertThat(service.response(UID, logged.logId()).question()).isNotNull();

        service.skipQuestion(UID, logged.logId());
        assertThat(prompts().question()).isNull();
        // A skipped question is not an answer: nothing is confirmed absent.
        ResponseView skipped = service.response(UID, logged.logId());
        assertThat(skipped.log().context()).isNull();
        assertThat(skipped.log().followUp()).isEqualTo("SKIPPED");
        assertThat(skipped.userReportedNoAdditionalFood()).isFalse();
        assertThat(skipped.userReportedFactors()).isFalse();
        assertThat(skipped.context()).isEqualTo("NO_KNOWN_OVERLAP");
        // A later voluntary answer is accepted but creates no new question.
        service.setContext(UID, logged.logId(), new ContextRequest("NOT_SURE", null, null, null, null, false));
        assertThat(prompts().question()).isNull();
        rejected(() -> service.setContext(UID, logged.logId(), new ContextRequest("NOT_SURE", null, null, null,
                null, true)), 409, "QUESTION_ALREADY_CLOSED");
    }

    @Test
    void noQuestionForStableGlucoseOldLogsOpenWindowsOrAfterExpiry() {
        // Meals far enough apart that their synthetic readings never share an instant.
        Instant meal = at(NOW, -20 * 60);
        nsReadings(UID, meal, -60, 300, m -> 140.0);
        String mealId = meal(UID, "Salad");
        clock.now = at(meal, 5);
        log(UID, mealId, meal, 20.0);
        clock.now = NOW;
        assertThat(prompts().question()).isNull();

        // A sustained low, but the meal was logged long afterwards (backfill): no question.
        Instant earlier = at(NOW, -12 * 60);
        nsReadings(UID, earlier, -60, 300, m -> m >= 30 && m <= 60 ? 60.0 : 140.0);
        log(UID, mealId, earlier, 30.0);
        assertThat(prompts().question()).isNull();

        // A recent sustained low while the window is still open: not yet.
        Instant open = at(NOW, -120);
        nsReadings(UID, open, -60, 120, m -> m >= 30 && m <= 60 ? 60.0 : 140.0);
        clock.now = at(open, 5);
        LogView recent = log(UID, mealId, open, 30.0);
        clock.now = NOW;
        assertThat(prompts().question()).isNull();

        // After the window closes it is asked, once; a day later it has expired.
        clock.now = at(open, 250);
        nsReadings(UID, open, 125, 250, m -> 140.0);
        assertThat(prompts().question().logId()).isEqualTo(recent.logId());
        assertThat(prompts().question().kind()).isEqualTo("LOW");
        clock.now = at(open, 240 + 24 * 60 + 1);
        assertThat(prompts().question()).isNull();
    }

    // ------------------------------------------------------------------ comparison and recurrence

    private LogView occurrence(String mealId, int daysAgo, Double carbs, boolean high) {
        Instant meal = at(NOW, -daysAgo * 24 * 60L);
        nsReadings(UID, meal, -60, 300, m -> high && m >= 60 && m <= 100 ? 270.0 : m <= 0 ? 120.0 : 160.0);
        return log(UID, mealId, meal, carbs);
    }

    @Test
    void similarCarbOccurrencesAreComparedHourByHour() {
        String mealId = meal(UID, "Shawarma");
        LogView reference = occurrence(mealId, 1, 60.0, true);
        occurrence(mealId, 2, 70.0, true);
        occurrence(mealId, 3, 50.0, false);
        occurrence(mealId, 4, 70.1, true);
        occurrence(mealId, 5, null, true);

        ComparisonResponse comparison = service.comparison(UID, mealId, reference.logId());
        assertThat(comparison.carbGroup()).isEqualTo("SIMILAR_CARBS");
        assertThat(comparison.carbsFrom()).isEqualTo(50.0);
        assertThat(comparison.carbsTo()).isEqualTo(70.0);
        assertThat(comparison.groupSize()).isEqualTo(3);
        assertThat(comparison.outsideGroup()).isEqualTo(2);
        assertThat(comparison.status()).isEqualTo("COMPARED");
        HourStats first = comparison.hours().get(0);
        assertThat(first.n()).isEqualTo(3);
        assertThat(first.noAdditionalFoodReported()).isZero();
        assertThat(first.meanMgDl()).isEqualTo((270.0 + 270.0 + 160.0) / 3);
        assertThat(comparison.curves()).hasSize(3);
        // Three eligible occurrences, two with a sustained high: 2 < 3 affected, not recurring.
        RecurrenceView high = comparison.recurrence().get(0);
        assertThat(high.kind()).isEqualTo("HIGH");
        assertThat(high.eligible()).isEqualTo(3);
        assertThat(high.affected()).isEqualTo(2);
        assertThat(high.status()).isEqualTo("NOT_RECURRING");
    }

    @Test
    void aRecurrenceNeedsThreeOfAtLeastThreeAndSixtyPercent() {
        String mealId = meal(UID, "Shawarma");
        LogView reference = occurrence(mealId, 1, 60.0, true);
        occurrence(mealId, 2, 60.0, true);
        occurrence(mealId, 3, 60.0, true);
        occurrence(mealId, 4, 60.0, false);
        occurrence(mealId, 5, 60.0, false);

        RecurrenceView high = service.comparison(UID, mealId, reference.logId()).recurrence().get(0);
        assertThat(high.eligible()).isEqualTo(5);
        assertThat(high.affected()).isEqualTo(3);
        assertThat(high.status()).isEqualTo("RECURRING");
        assertThat(high.affectedLogIds()).hasSize(3).contains(reference.logId());
        assertThat(high.affectedDates()).hasSize(3);
        assertThat(high.horizonHours()).isEqualTo(4);
        assertThat(high.notEligible()).isEmpty();
        assertThat(high.minShare()).isEqualTo(0.6);
    }

    @Test
    void overlappingOrShortEvidenceNeverMakesARecurrence() {
        String mealId = meal(UID, "Shawarma");
        String other = meal(UID, "Dessert");
        LogView reference = occurrence(mealId, 1, 60.0, true);
        LogView second = occurrence(mealId, 2, 60.0, true);
        occurrence(mealId, 3, 60.0, true);
        // A dessert one hour after the second occurrence.
        log(UID, other, at(NOW, -2 * 24 * 60 + 60), 30.0);

        ComparisonResponse comparison = service.comparison(UID, mealId, reference.logId());
        RecurrenceView high = comparison.recurrence().get(0);
        assertThat(high.eligible()).isEqualTo(2);
        assertThat(high.status()).isEqualTo("INSUFFICIENT_EVIDENCE");
        assertThat(high.horizonHours()).isEqualTo(4);
        assertThat(high.notEligible()).containsExactlyEntriesOf(java.util.Map.of("AFTER_NEXT_INTAKE", 1));
        assertThat(comparison.occurrences()).filteredOn(o -> o.logId().equals(second.logId())).singleElement()
                .satisfies(o -> {
                    assertThat(o.context()).isEqualTo("KNOWN_OVERLAP");
                    assertThat(o.eligibleForRecurrence()).isFalse();
                });
        assertThat(comparison.hours().get(1).excluded()).containsEntry("AFTER_NEXT_INTAKE", 1);

        // A single occurrence: insufficient, no aggregate.
        String alone = meal(UID, "Soup");
        LogView only = occurrence(alone, 6, 20.0, true);
        ComparisonResponse single = service.comparison(UID, alone, only.logId());
        assertThat(single.status()).isEqualTo("INSUFFICIENT");
        assertThat(single.hours()).allSatisfy(h -> assertThat(h.meanMgDl()).isNull());
    }

    @Test
    void unknownCarbsAreComparedOnlyWithUnknownCarbs() {
        String mealId = meal(UID, "Home meal");
        LogView reference = occurrence(mealId, 1, null, false);
        occurrence(mealId, 2, null, false);
        occurrence(mealId, 3, 40.0, false);
        ComparisonResponse comparison = service.comparison(UID, mealId, reference.logId());
        assertThat(comparison.carbGroup()).isEqualTo("CARBS_NOT_RECORDED");
        assertThat(comparison.groupSize()).isEqualTo(2);
        assertThat(comparison.outsideGroup()).isEqualTo(1);
    }

    // ------------------------------------------------------------------ review fixes: context, horizon, +4h boundary

    @Test
    void moreThanFiveHundredInterveningLogsNeverHideAnOlderOverlap() {
        String mealId = meal(UID, "Shawarma");
        String dessert = meal(UID, "Dessert");
        String snack = meal(UID, "Snack");
        LogView reference = occurrence(mealId, 1, 60.0, false);
        occurrence(mealId, 2, 60.0, false);
        LogView older = occurrence(mealId, 10, 60.0, false);
        // A known dessert one hour after the older occurrence.
        log(UID, dessert, at(older.eatenAt(), 60), 30.0);
        // 600 later logs between the occurrences, outside every analysed window.
        Instant snacks = at(NOW, -5 * 24 * 60L);
        for (int i = 0; i < 600; i++) {
            log(UID, snack, at(snacks, i), 5.0);
        }

        ComparisonResponse comparison = service.comparison(UID, mealId, reference.logId());
        assertThat(comparison.analyzed()).isEqualTo(3);
        assertThat(comparison.occurrences()).filteredOn(o -> o.logId().equals(older.logId())).singleElement()
                .satisfies(o -> {
                    assertThat(o.context()).isEqualTo("KNOWN_OVERLAP");
                    assertThat(o.milestones()).allSatisfy(m -> assertThat(m.exclusion())
                            .isEqualTo("AFTER_NEXT_INTAKE"));
                    assertThat(o.eligibleForRecurrence()).isFalse();
                });
        assertThat(comparison.occurrences()).filteredOn(o -> !o.logId().equals(older.logId()))
                .allSatisfy(o -> assertThat(o.eligibleForRecurrence()).isTrue());
        assertThat(comparison.recurrence().get(0).notEligible()).containsEntry("AFTER_NEXT_INTAKE", 1);
        assertThat(comparison.hours()).allSatisfy(h -> assertThat(h.n()).isEqualTo(2));
    }

    @Test
    void aTruncatedNeighbourhoodIsUnknownContextNeverAbsence() {
        String mealId = meal(UID, "Shawarma");
        String other = meal(UID, "Other");
        LogView logged = occurrence(mealId, 1, 60.0, false);
        // The oldest neighbour (a known earlier meal) falls outside the capped read of newest-first logs.
        log(UID, other, at(logged.eatenAt(), -120), 20.0);
        for (int i = 0; i < MealIntelligenceService.NEIGHBOUR_LOGS_MAX; i++) {
            Instant at = at(logged.eatenAt(), 180).plusMillis(i);
            service.createLog(UID, new CreateLogRequest(requestId(), other, at, 5.0, null, null));
        }

        ResponseView response = service.response(UID, logged.logId());
        assertThat(response.milestones()).allSatisfy(m -> assertThat(m.exclusion()).isEqualTo("UNKNOWN_CONTEXT"));
        ComparisonResponse comparison = service.comparison(UID, mealId, logged.logId());
        assertThat(comparison.occurrences()).singleElement()
                .satisfies(o -> assertThat(o.eligibleForRecurrence()).isFalse());
    }

    @Test
    void aReferenceOutsideTheHorizonIsNotComparedButStaysReadable() {
        String mealId = meal(UID, "Shawarma");
        Instant historyFrom = NOW.minus(MealPolicy.DEFAULT.comparisonHistory());
        LogView old = log(UID, mealId, historyFrom.minusSeconds(1), 60.0);
        LogView recent = occurrence(mealId, 1, 60.0, true);
        occurrence(mealId, 2, 60.0, true);

        ComparisonResponse outside = service.comparison(UID, mealId, old.logId());
        assertThat(outside.status()).isEqualTo("REFERENCE_OUTSIDE_HORIZON");
        assertThat(outside.referenceLogId()).isEqualTo(old.logId());
        assertThat(outside.historyFrom()).isEqualTo(historyFrom);
        assertThat(outside.groupSize()).isZero();
        assertThat(outside.analyzed()).isZero();
        assertThat(outside.occurrences()).isEmpty();
        assertThat(outside.curves()).isEmpty();
        assertThat(outside.hours()).allSatisfy(h -> assertThat(h.n()).isZero());
        assertThat(outside.recurrence()).allSatisfy(r -> {
            assertThat(r.eligible()).isZero();
            assertThat(r.status()).isEqualTo("INSUFFICIENT_EVIDENCE");
        });
        // The historical meal detail is still available.
        assertThat(service.response(UID, old.logId()).log().logId()).isEqualTo(old.logId());

        // A reference inside the horizon never pulls in the older occurrence.
        ComparisonResponse inside = service.comparison(UID, mealId, recent.logId());
        assertThat(inside.status()).isEqualTo("COMPARED");
        assertThat(inside.groupSize()).isEqualTo(2);
        assertThat(inside.occurrences()).noneMatch(o -> o.logId().equals(old.logId()));
    }

    @Test
    void aReferenceExactlyAtTheHorizonStartIsInside() {
        String mealId = meal(UID, "Shawarma");
        Instant historyFrom = NOW.minus(MealPolicy.DEFAULT.comparisonHistory());
        LogView boundary = log(UID, mealId, historyFrom, 60.0);
        occurrence(mealId, 1, 60.0, false);

        ComparisonResponse comparison = service.comparison(UID, mealId, boundary.logId());
        assertThat(comparison.status()).isNotEqualTo("REFERENCE_OUTSIDE_HORIZON");
        assertThat(comparison.groupSize()).isEqualTo(2);
        assertThat(comparison.occurrences()).extracting(OccurrenceView::logId).contains(boundary.logId());
    }

    @Test
    void aConfirmedMealOrUnlinkedCarbsAtTheFourHourBoundaryAreLoadedAndApplied() {
        String mealId = meal(UID, "Pasta");
        String other = meal(UID, "Other");

        // Confirmed meal exactly at +4h.
        Instant first = at(NOW, -30 * 60);
        nsReadings(UID, first, -60, 300, MealIntelligenceServiceTests::rise);
        LogView a = log(UID, mealId, first, 60.0);
        log(UID, other, at(first, 240), 20.0);
        ResponseView exact = service.response(UID, a.logId());
        assertThat(exact.milestones()).extracting(MilestoneView::exclusion).containsExactly(null, null, null,
                "AFTER_NEXT_INTAKE");
        assertThat(exact.context()).isEqualTo("KNOWN_OVERLAP");
        assertThat(exact.nextIntakeAt()).isEqualTo(at(first, 240));

        // Unlinked carbohydrates at +4h05 with the selected +4h sample after them (+4h10).
        Instant second = at(NOW, -20 * 60);
        nsReadings(UID, second, -60, 300, m -> m >= 230 && m <= 245 ? null : rise(m));
        LogView b = log(UID, mealId, second, 60.0);
        nsCarbs(UID, "late-carbs", at(second, 245), 15);
        ResponseView late = service.response(UID, b.logId());
        assertThat(late.milestones().get(3).sample().offsetMinutes()).isEqualTo(250.0);
        assertThat(late.milestones()).extracting(MilestoneView::exclusion).containsExactly(null, null, null,
                "AFTER_NEXT_INTAKE");
        assertThat(late.context()).isEqualTo("UNKNOWN_CONTEXT");
        assertThat(late.nextIntakeKind()).isEqualTo("POSSIBLE_CARBS");

        // Confirmed meal at +4h05 after a +4h00 sample: nothing is excluded.
        Instant third = at(NOW, -10 * 60);
        nsReadings(UID, third, -60, 300, MealIntelligenceServiceTests::rise);
        LogView c = log(UID, mealId, third, 60.0);
        log(UID, other, at(third, 245), 20.0);
        ResponseView clean = service.response(UID, c.logId());
        assertThat(clean.milestones()).allSatisfy(m -> assertThat(m.exclusion()).isNull());
        assertThat(clean.context()).isEqualTo("NO_KNOWN_OVERLAP");
        assertThat(clean.nextIntakeAt()).isNull();
    }
}
