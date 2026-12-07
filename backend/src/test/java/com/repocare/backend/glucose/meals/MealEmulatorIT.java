package com.repocare.backend.glucose.meals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.repocare.backend.firebase.repository.FirestoreGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.FirestoreGlucoseSourceRepository;
import com.repocare.backend.firebase.repository.FirestoreMealStore;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.meals.MealDtos.ComparisonResponse;
import com.repocare.backend.glucose.meals.MealDtos.ContextRequest;
import com.repocare.backend.glucose.meals.MealDtos.CreateLogRequest;
import com.repocare.backend.glucose.meals.MealDtos.LogView;
import com.repocare.backend.glucose.meals.MealDtos.ResponseView;
import com.repocare.backend.glucose.meals.MealIntelligenceService.MealRequestException;
import com.repocare.backend.glucose.meals.MealIntelligenceServiceTests.MovableClock;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * The meal feature over the real Firestore repositories and canonical ingestion, against the LOCAL emulator only (a
 * {@code demo-} project cannot reach a real Firebase project). Synthetic Nightscout and CSV data and synthetic meal
 * names. Every document of the test users is deleted afterwards.
 * <pre>
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 ./mvnw test -Dtest=MealEmulatorIT
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
class MealEmulatorIT {

    private static final Instant NOW = Instant.parse("2026-03-10T20:00:00Z");
    private static final List<String> COLLECTIONS = List.of("glucoseReadings", "glucoseTreatments",
            "glucoseSources", "glucoseMeals", "glucoseMealLogs", "glucoseMealEvents", "glucoseMealPreferences");
    private static final GlucoseSource NS = GlucoseFixtures.NIGHTSCOUT;
    private static final GlucoseSource CSV = new GlucoseSource(GlucoseProvider.CARELINK_CSV, "csv-1");
    private static final List<String> USERS = new ArrayList<>();

    private static Firestore firestore;
    private final MovableClock clock = new MovableClock(NOW);
    private GlucoseIngestionService ingestion;
    private MealIntelligenceService service;

    @BeforeAll
    static void connect() throws Exception {
        String project = System.getenv().getOrDefault("GLUCOSE_EMULATOR_PROJECT", "demo-repocare-glucose");
        assertThat(project).startsWith("demo-");
        firestore = FirestoreOptions.newBuilder().setProjectId(project)
                .setEmulatorHost(System.getenv("FIRESTORE_EMULATOR_HOST"))
                .setCredentials(new FirestoreOptions.EmulatorCredentials()).build().getService();
        firestore.collection("glucoseProbe").document("probe").get().get(30, TimeUnit.SECONDS);
    }

    @AfterAll
    static void cleanUp() throws Exception {
        if (firestore == null) {
            return;
        }
        try {
            int remaining = 0;
            for (String uid : USERS) {
                for (String collection : COLLECTIONS) {
                    for (QueryDocumentSnapshot document : firestore.collection(collection).whereEqualTo("uid", uid)
                            .get().get(60, TimeUnit.SECONDS).getDocuments()) {
                        document.getReference().delete().get(30, TimeUnit.SECONDS);
                    }
                    remaining += firestore.collection(collection).whereEqualTo("uid", uid).get()
                            .get(60, TimeUnit.SECONDS).size();
                }
            }
            System.out.printf("MEALS cleanup: remaining documents=%d%n", remaining);
            assertThat(remaining).isZero();
        } finally {
            firestore.close();
        }
    }

    private String user() {
        String uid = "it-meals-" + UUID.randomUUID();
        USERS.add(uid);
        FirestoreGlucoseRecordRepository records = new FirestoreGlucoseRecordRepository(firestore,
                Duration.ofSeconds(30));
        FirestoreGlucoseSourceRepository sources = new FirestoreGlucoseSourceRepository(firestore,
                Duration.ofSeconds(30));
        ingestion = new GlucoseIngestionService(new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
                new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);
        service = new MealIntelligenceService(new FirestoreMealStore(firestore, Duration.ofSeconds(30)), records,
                sources, new CrossSourceReconciler(CrossSourceReconciler.Policy.DEFAULT), MealPolicy.DEFAULT, clock);
        return uid;
    }

    private static Instant at(Instant base, long minutes) {
        return base.plus(Duration.ofMinutes(minutes));
    }

    private void nsReadings(String uid, Instant base, int from, int to, IntFunction<Double> value) {
        List<RawGlucoseRecord> raws = new ArrayList<>();
        for (int m = from; m <= to; m += 5) {
            raws.add(GlucoseFixtures.reading("r-" + base.getEpochSecond() + "-" + m, at(base, m), value.apply(m)));
        }
        ingestion.ingestReadings(uid, NS, raws, null);
    }

    private static double curve(int m) {
        return m <= 0 ? 120 : m >= 60 && m <= 100 ? 270 : 170;
    }

    private static <T> T timed(String label, Callable<T> call) throws Exception {
        long t0 = System.nanoTime();
        T value = call.call();
        System.out.printf("MEALS %s: %d ms%n", label, (System.nanoTime() - t0) / 1_000_000);
        return value;
    }

    @Test
    void demoFlowOnTheEmulator() throws Exception {
        String uid = user();
        // 1. A recent Nightscout carbohydrate entry is suggested.
        Instant meal = at(NOW, -5 * 60);
        nsReadings(uid, meal, -60, 300, MealEmulatorIT::curve);
        clock.now = at(meal, 20);
        ingestion.ingestTreatments(uid, NS, List.of(GlucoseFixtures.carbs("c-1", meal, 60)), null);
        var suggestion = service.prompts(uid).suggestions().get(0);
        assertThat(suggestion.carbsGrams()).isEqualTo(60.0);

        // 2. Confirmed as a new saved meal.
        String mealId = service.createMeal(uid, "Synthetic Shawarma").mealId();
        assertThatThrownBy(() -> service.createMeal(uid, "synthetic  SHAWARMA"))
                .isInstanceOfSatisfying(MealRequestException.class, e ->
                        assertThat(e.code()).isEqualTo("MEAL_NAME_EXISTS"));
        LogView logged = service.createLog(uid, new CreateLogRequest("demo-log-0001", mealId, meal, null, null,
                suggestion.token())).log();
        assertThat(logged.carbsOrigin()).isEqualTo("RECORDED");
        assertThat(service.prompts(uid).suggestions()).isEmpty();

        // 3. A manual log is available too (no carbs).
        LogView manual = service.createLog(uid, new CreateLogRequest("demo-log-0002", mealId, at(meal, -26 * 60),
                null, null, null)).log();
        assertThat(manual.carbsGrams()).isNull();

        // 4. The observed response, then the one question about the sustained high.
        clock.now = NOW;
        ResponseView response = timed("response", () -> service.response(uid, logged.logId()));
        assertThat(response.measurement()).isEqualTo("AVAILABLE");
        assertThat(response.full().peak().mgDl()).isEqualTo(270.0);
        assertThat(response.question()).isNotNull();
        assertThat(response.question().kind()).isEqualTo("HIGH");

        // 5. Context: an additional snack at +2h; later milestones leave the comparable group.
        service.setContext(uid, logged.logId(), new ContextRequest("ADDITIONAL_FOOD", at(meal, 150), "synthetic",
                null, null, true));
        ResponseView withSnack = service.response(uid, logged.logId());
        assertThat(withSnack.context()).isEqualTo("KNOWN_OVERLAP");
        assertThat(withSnack.question()).isNull();
        assertThat(withSnack.milestones().get(0).exclusion()).isNull();
        assertThat(withSnack.milestones().get(3).exclusion()).isEqualTo("AFTER_NEXT_INTAKE");
        assertThat(service.prompts(uid).question()).isNull();
    }

    @Test
    void concurrentConfirmationsAndRetriesCreateOneLogPerEvent() throws Exception {
        String uid = user();
        clock.now = NOW;
        ingestion.ingestTreatments(uid, NS, List.of(GlucoseFixtures.carbs("c-1", at(NOW, -15), 45)), null);
        String mealId = service.createMeal(uid, "Synthetic Rice").mealId();
        String token = service.prompts(uid).suggestions().get(0).token();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Callable<String>> calls = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            // Two clients each retry their own request id four times.
            String requestId = "concurrent-" + (i % 2) + "-000";
            calls.add(() -> {
                try {
                    return service.createLog(uid, new CreateLogRequest(requestId, mealId, at(NOW, -15), null, null,
                            token)).replayed() ? "REPLAY:" + requestId : "CREATED:" + requestId;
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
        System.out.printf("MEALS concurrency outcomes: %s%n", outcomes.stream().map(o -> o.replaceAll(":.*", ""))
                .sorted().toList());
        assertThat(outcomes.stream().filter(o -> o.startsWith("CREATED"))).hasSize(1);
        String winner = outcomes.stream().filter(o -> o.startsWith("CREATED")).findFirst().orElseThrow()
                .substring("CREATED:".length());
        // Retries of the winning request replay it; the other client is told the event is decided.
        assertThat(outcomes).allSatisfy(o -> assertThat(o).isIn("CREATED:" + winner, "REPLAY:" + winner,
                "EVENT_ALREADY_DECIDED"));
        assertThat(service.logs(uid, null, null).logs()).hasSize(1);

        // Removing the log releases the event in the same transaction.
        service.deleteLog(uid, winner);
        assertThat(service.prompts(uid).suggestions()).hasSize(1);
    }

    @Test
    void representativeHistoryAndComparisonStayBounded() throws Exception {
        String uid = user();
        clock.now = NOW;
        String mealId = service.createMeal(uid, "Synthetic Kabsa").mealId();
        // 12 analysed occurrences of one meal (CSV history), plus 250 other logs (every 8 h, older than 13 days).
        for (int day = 1; day <= 12; day++) {
            Instant meal = at(NOW, -day * 24 * 60L - 7 * 60);
            List<RawGlucoseRecord> raws = new ArrayList<>();
            for (int m = -60; m <= 300; m += 5) {
                String local = at(meal, m).atZone(ZoneId.of("Asia/Riyadh")).toLocalDateTime().toString()
                        .replace('T', ' ');
                raws.add(new RawGlucoseRecord(null, curve(m), "mg/dL", SourceTimestamp.ofLocalText(local,
                        "Asia/Riyadh"), null, null, MeasurementType.CGM, null));
            }
            ingestion.ingestReadings(uid, CSV, raws, null);
            service.createLog(uid, new CreateLogRequest("kabsa-" + day + "-0000", mealId, meal, 60.0 + day % 3,
                    null, null));
        }
        String other = service.createMeal(uid, "Synthetic Snack").mealId();
        for (int i = 0; i < 250; i++) {
            service.createLog(uid, new CreateLogRequest("snack-" + i + "-0000", other,
                    at(NOW, -14 * 24 * 60L - i * 8 * 60L), null, null, null));
        }
        var list = timed("history list (30 days)", () -> service.logs(uid, null, null));
        assertThat(list.logs()).hasSizeGreaterThan(40);
        var longList = timed("history list (92 days)", () -> service.logs(uid, at(NOW, -92 * 24 * 60L), NOW));
        assertThat(longList.logs()).hasSize(200);
        assertThat(longList.truncated()).isTrue();
        String reference = service.logs(uid, at(NOW, -2 * 24 * 60L), NOW).logs().stream()
                .filter(l -> l.mealId().equals(mealId)).findFirst().orElseThrow().logId();
        ComparisonResponse comparison = timed("comparison (12 occurrences)",
                () -> service.comparison(uid, mealId, reference));
        System.out.printf("MEALS comparison: group=%d analyzed=%d status=%s recurrence=%s%n", comparison.groupSize(),
                comparison.analyzed(), comparison.status(), comparison.recurrence().get(0).status());
        assertThat(comparison.analyzed()).isEqualTo(12);
        assertThat(comparison.status()).isEqualTo("COMPARED");
        assertThat(comparison.recurrence().get(0).status()).isEqualTo("RECURRING");
        timed("prompts", () -> service.prompts(uid));
    }
}
