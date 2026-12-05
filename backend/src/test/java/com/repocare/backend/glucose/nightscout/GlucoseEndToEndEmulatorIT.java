package com.repocare.backend.glucose.nightscout;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.repocare.backend.firebase.repository.FirestoreGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.FirestoreGlucoseSourceRepository;
import com.repocare.backend.firebase.repository.FirestoreMealStore;
import com.repocare.backend.firebase.repository.FirestoreProviderConnectionRepository;
import com.repocare.backend.glucose.analytics.AnalyticsPolicy;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.AnalyticsResponse;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.CompareQuery;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.Query;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PeriodComparisonResponse;
import com.repocare.backend.glucose.carelink.CareLinkCsvFixtures;
import com.repocare.backend.glucose.carelink.CareLinkCsvImportService;
import com.repocare.backend.glucose.carelink.CareLinkCsvProperties;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.ImportResponse;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.HistoryResponse;
import com.repocare.backend.glucose.history.GlucoseHistoryService;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.meals.MealDtos.ComparisonResponse;
import com.repocare.backend.glucose.meals.MealDtos.ContextRequest;
import com.repocare.backend.glucose.meals.MealDtos.CreateLogRequest;
import com.repocare.backend.glucose.meals.MealDtos.HourStats;
import com.repocare.backend.glucose.meals.MealDtos.LogView;
import com.repocare.backend.glucose.meals.MealDtos.ResponseView;
import com.repocare.backend.glucose.meals.MealDtos.SuggestionView;
import com.repocare.backend.glucose.meals.MealIntelligenceService;
import com.repocare.backend.glucose.meals.MealPolicy;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import com.repocare.backend.sensor.googlehealth.GoogleHealthTokenCipher;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Glucose Intelligence end to end on the LOCAL Firestore emulator only (a {@code demo-} project can never reach a real Firebase
 * project), with SYNTHETIC data and a synthetic Nightscout upstream: CSV import, history, analytics, automatic and
 * custom period comparison (with read counts and timings), manual meal log, a recent Nightscout carbohydrate
 * suggestion linked explicitly or kept as a separate meal, context, repeated-meal comparison with overlap exclusions,
 * disconnect and retained history. Every document of the test user is deleted afterwards. Emulator timings are not
 * production timings.
 * <pre>
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 ./mvnw test -Dtest=GlucoseEndToEndEmulatorIT
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
class GlucoseEndToEndEmulatorIT {

    private static final String ZONE = "Asia/Riyadh";
    private static final ZoneId ZONE_ID = ZoneId.of(ZONE);
    private static final List<String> COLLECTIONS = List.of("glucoseReadings", "glucoseTreatments",
            "glucoseSources", "glucoseMeals", "glucoseMealLogs", "glucoseMealEvents", "glucoseMealPreferences",
            "providerConnections");

    private static Firestore firestore;
    private static String uid;

    /** Counts reading queries, so bounded reads can be shown. */
    private static final class CountingRecords extends FirestoreGlucoseRecordRepository {
        final AtomicInteger readingQueries = new AtomicInteger();

        CountingRecords(Firestore firestore) {
            super(firestore, Duration.ofSeconds(30));
        }

        @Override
        public List<GlucoseReading> findReadings(String uid, GlucoseSource source, Instant from, Instant to) {
            readingQueries.incrementAndGet();
            return super.findReadings(uid, source, from, to);
        }
    }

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
            if (uid != null) {
                for (String collection : COLLECTIONS) {
                    for (QueryDocumentSnapshot document : firestore.collection(collection).whereEqualTo("uid", uid)
                            .get().get(60, TimeUnit.SECONDS).getDocuments()) {
                        document.getReference().delete().get(30, TimeUnit.SECONDS);
                    }
                    remaining += firestore.collection(collection).whereEqualTo("uid", uid).get()
                            .get(60, TimeUnit.SECONDS).size();
                }
                firestore.collection("providerConnections").document(uid + "_NIGHTSCOUT").delete()
                        .get(30, TimeUnit.SECONDS);
            }
            System.out.printf("E2E cleanup: remaining documents=%d%n", remaining);
            assertThat(remaining).isZero();
        } finally {
            firestore.close();
        }
    }

    private static <T> T timed(String label, Callable<T> call) throws Exception {
        long t0 = System.nanoTime();
        T value = call.call();
        System.out.printf("E2E %s: %d ms%n", label, (System.nanoTime() - t0) / 1_000_000);
        return value;
    }

    @Test
    void importAnalyseCompareLogLinkCompareAndDisconnect() throws Exception {
        uid = "it-e2e-" + UUID.randomUUID();
        Clock clock = Clock.systemUTC();
        CountingRecords records = new CountingRecords(firestore);
        FirestoreGlucoseSourceRepository sources = new FirestoreGlucoseSourceRepository(firestore,
                Duration.ofSeconds(30));
        GlucoseIngestionService ingestion = new GlucoseIngestionService(
                new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
                new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);
        CareLinkCsvImportService importer = new CareLinkCsvImportService(CareLinkCsvProperties.defaults(),
                ingestion, records, sources, clock);
        GlucoseHistoryService history = new GlucoseHistoryService(records, sources,
                new CrossSourceReconciler(CrossSourceReconciler.Policy.DEFAULT), clock);
        GlucoseAnalyticsService analytics = new GlucoseAnalyticsService(records, sources, AnalyticsPolicy.DEFAULT,
                clock);
        MealIntelligenceService meals = new MealIntelligenceService(
                new FirestoreMealStore(firestore, Duration.ofSeconds(30)), records, sources,
                new CrossSourceReconciler(CrossSourceReconciler.Policy.DEFAULT), MealPolicy.DEFAULT, clock);

        // 1. A synthetic 30-day CareLink export ending 11 days ago, imported twice.
        LocalDate today = LocalDate.now(ZONE_ID);
        LocalDate firstDay = today.minusDays(40);
        byte[] csv = CareLinkCsvFixtures.month(firstDay.atStartOfDay(), 30).bytes();
        ImportResponse imported = timed("csv import (30 days)",
                () -> importer.importExport(uid, csv, ZONE, false));
        assertThat(imported.result()).isEqualTo("SUCCEEDED");
        assertThat(timed("csv re-import", () -> importer.importExport(uid, csv, ZONE, false)).result())
                .isEqualTo("ALREADY_IMPORTED");

        // 2. History of the imported days.
        Instant from = firstDay.atStartOfDay(ZONE_ID).toInstant();
        HistoryResponse days = timed("history (31 days)",
                () -> history.history(uid, from, from.plus(Duration.ofDays(31))));
        assertThat(days.readings()).hasSize(30 * 288);

        // 3. Analytics of the newest 30 days (anchored at the import's last day; imports are never live).
        AnalyticsResponse month = timed("analytics 30 days",
                () -> analytics.analyze(uid, new Query(30, null, null, ZONE, null)));
        assertThat(month.metrics().readings()).isEqualTo(30 * 288);
        assertThat(month.source().kind()).isEqualTo("IMPORT");
        assertThat(month.source().live()).isFalse();

        // 4. Comparisons: automatic 14 days, custom non-adjacent 7-day periods, and 30 days without a period B.
        records.readingQueries.set(0);
        PeriodComparisonResponse auto14 = timed("compare automatic 14 days",
                () -> analytics.compare(uid, new CompareQuery(14, null, null, ZONE, null, null)));
        int autoReads = records.readingQueries.getAndSet(0);
        assertThat(auto14.status()).startsWith("COMPARED");
        assertThat(auto14.a().period().endDate()).isEqualTo(firstDay.plusDays(29));
        assertThat(auto14.b().period().endDate()).isEqualTo(firstDay.plusDays(15));
        assertThat(auto14.source().provider()).isEqualTo("CARELINK_CSV");

        PeriodComparisonResponse custom = timed("compare custom distant 7-day periods",
                () -> analytics.compare(uid, new CompareQuery(7, firstDay.plusDays(23), firstDay, ZONE,
                        "CARELINK_CSV", null)));
        int customReads = records.readingQueries.getAndSet(0);
        assertThat(custom.mode()).isEqualTo("CUSTOM");
        assertThat(custom.status()).isEqualTo("COMPARED_WITH_LIMITATIONS");
        assertThat(custom.notes()).extracting(n -> n.code()).contains("NOT_REPRESENTATIVE");

        PeriodComparisonResponse thirty = timed("compare automatic 30 days",
                () -> analytics.compare(uid, new CompareQuery(30, null, null, ZONE, null, null)));
        assertThat(thirty.status()).isEqualTo("NO_COMMON_SOURCE");
        System.out.printf("E2E reading queries: automatic=%d custom=%d (one per source and period)%n", autoReads,
                customReads);
        assertThat(autoReads).isEqualTo(2);
        assertThat(customReads).isEqualTo(2);

        // 5. Nightscout (synthetic upstream): the last 3 hours of CGM and two recent carbohydrate entries.
        FakeNightscout upstream = new FakeNightscout();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        for (int i = 0; i < 36; i++) {
            Instant at = now.minus(Duration.ofMinutes(5L * (35 - i)));
            upstream.entry("e-" + i, at, 120 + (i % 20), at.toEpochMilli());
        }
        Instant carbsAt = now.minus(Duration.ofMinutes(40));
        Instant otherCarbsAt = now.minus(Duration.ofMinutes(150));
        upstream.treatment("t-1", carbsAt, "Carb Correction", 45.0, null, carbsAt.toEpochMilli());
        upstream.treatment("t-2", otherCarbsAt, "Carb Correction", 20.0, null, otherCarbsAt.toEpochMilli());
        NightscoutProperties properties = NightscoutProperties.defaults();
        ObjectMapper json = new ObjectMapper();
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        NightscoutCredentials credentials = new NightscoutCredentials(new GoogleHealthTokenCipher(
                "k1:" + Base64.getEncoder().encodeToString(key), "k1", new SecureRandom()), json);
        FirestoreProviderConnectionRepository connections = new FirestoreProviderConnectionRepository(firestore);
        NightscoutClient client = new NightscoutClient(upstream, json);
        try (BoundedCalls bounded = new BoundedCalls(Duration.ofSeconds(20), 4)) {
            NightscoutConnectionService connection = new NightscoutConnectionService(properties, client,
                    credentials, connections, sources, records, bounded, started -> { }, clock);
            NightscoutSyncService sync = new NightscoutSyncService(properties, client, credentials, connections,
                    sources, ingestion, connection, bounded, clock);
            connection.connect(uid, "https://e2e-demo.nightscoutpro.com", FakeNightscout.KEY);
            assertThat(timed("nightscout initial sync", () -> sync.run(uid, NightscoutSyncService.Trigger.INITIAL))
                    .result()).isEqualTo("SUCCESS");

            // 6. A manual meal 5 minutes before the 45 g entry; the suggestion offers it for an explicit link.
            String oats = meals.createMeal(uid, "Synthetic oats").mealId();
            LogView manual = meals.createLog(uid, new CreateLogRequest("e2e-request-1", oats,
                    carbsAt.minus(Duration.ofMinutes(5)), null, null, null)).log();
            List<SuggestionView> suggestions = timed("meal prompts", () -> meals.prompts(uid)).suggestions();
            assertThat(suggestions).hasSize(2);
            SuggestionView near = suggestions.get(0);
            assertThat(near.carbsGrams()).isEqualTo(45.0);
            assertThat(near.linkCandidate().logId()).isEqualTo(manual.logId());
            LogView linked = meals.link(uid, near.token(), manual.logId());
            assertThat(linked.recordedCarbsGrams()).isEqualTo(45.0);

            // The other entry is confirmed as a different meal: a separate log, never merged.
            String dates = meals.createMeal(uid, "Synthetic dates").mealId();
            LogView separate = meals.createLog(uid, new CreateLogRequest("e2e-request-2", dates, otherCarbsAt,
                    null, null, suggestions.get(1).token())).log();
            assertThat(separate.logId()).isNotEqualTo(manual.logId());
            assertThat(meals.prompts(uid).suggestions()).isEmpty();

            // 7. Context on the linked meal, then its response (window still open: pending milestones).
            meals.setContext(uid, linked.logId(), new ContextRequest("NO_ADDITIONAL_FOOD", null, null, null, null,
                    false));
            ResponseView response = timed("meal response", () -> meals.response(uid, linked.logId()));
            assertThat(response.userReportedNoAdditionalFood()).isTrue();
            assertThat(response.provider()).isEqualTo("NIGHTSCOUT");

            // 8. Repeated meal: three early mornings on imported days, each followed by the imported 08:00 meal, so
            //    the later milestones overlap the next intake and are excluded, never counted.
            String breakfast = meals.createMeal(uid, "Synthetic porridge").mealId();
            String reference = null;
            for (int d = 20; d <= 22; d++) {
                Instant eaten = firstDay.plusDays(d).atTime(5, 30).atZone(ZONE_ID).toInstant();
                reference = meals.createLog(uid, new CreateLogRequest("e2e-request-p" + d, breakfast, eaten, 40.0,
                        null, null)).log().logId();
            }
            String referenceLog = reference;
            ComparisonResponse repeated = timed("meal comparison (3 occurrences)",
                    () -> meals.comparison(uid, breakfast, referenceLog));
            assertThat(repeated.analyzed()).isEqualTo(3);
            assertThat(repeated.hours()).isNotEmpty();
            for (HourStats hour : repeated.hours()) {
                int excluded = hour.excluded().values().stream().mapToInt(Integer::intValue).sum();
                assertThat(hour.n() + excluded).as("hour %d", hour.hour()).isEqualTo(3);
            }
            System.out.printf("E2E meal comparison: status=%s hours=%s occurrences=%s%n", repeated.status(),
                    repeated.hours().stream().map(h -> h.hour() + ":" + h.n() + "/" + h.excluded()).toList(),
                    repeated.occurrences().stream().map(o -> o.measurement() + "/" + o.context()).toList());
            assertThat(repeated.hours().get(0).n()).isEqualTo(3);
            assertThat(repeated.hours().get(3).n()).isZero();
            assertThat(repeated.hours().get(3).excluded()).containsEntry("AFTER_NEXT_INTAKE", 3);

            // 9. Disconnect: the access key is gone, stored history stays.
            assertThat(connection.disconnect(uid).state()).isEqualTo("DISCONNECTED");
            HistoryResponse after = history.history(uid, now.minus(Duration.ofHours(3)), now);
            assertThat(after.readings()).isNotEmpty();
            assertThat(after.readings()).allSatisfy(r -> assertThat(r.provider()).isEqualTo("NIGHTSCOUT"));
            assertThat(meals.response(uid, linked.logId()).provider()).isEqualTo("NIGHTSCOUT");
        }
    }
}
