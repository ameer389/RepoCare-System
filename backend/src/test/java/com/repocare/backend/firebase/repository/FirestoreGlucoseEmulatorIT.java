package com.repocare.backend.firebase.repository;

import static com.repocare.backend.glucose.GlucoseFixtures.CSV;
import static com.repocare.backend.glucose.GlucoseFixtures.NIGHTSCOUT;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import java.util.stream.IntStream;
import com.repocare.backend.glucose.ingest.CheckpointAdvance;
import com.repocare.backend.glucose.ingest.CheckpointStatus;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.ingest.IngestionReport;
import com.repocare.backend.glucose.ingest.IngestionStatus;
import com.repocare.backend.glucose.ingest.RecordOutcome;
import com.repocare.backend.glucose.ingest.RunSummary;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Real Firestore semantics (transactions, contention, round trips) against the LOCAL Firestore emulator only.
 *
 * <p>Not part of {@code mvn test} (the {@code IT} suffix is outside Surefire's default includes) and skipped unless
 * {@code FIRESTORE_EMULATOR_HOST} is set. The project id must start with {@code demo-}, which the emulator treats as
 * a project that can never reach a real Firebase project. Run:
 * <pre>
 *   firebase emulators:start --only firestore --project demo-repocare-glucose
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 ./mvnw test -Dtest=FirestoreGlucoseEmulatorIT
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
class FirestoreGlucoseEmulatorIT {

    private static final String PROJECT = System.getenv().getOrDefault("GLUCOSE_EMULATOR_PROJECT",
            "demo-repocare-glucose");
    private static Firestore firestore;

    private final String uid = "it-" + UUID.randomUUID();
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    private final FirestoreGlucoseRecordRepository records = new FirestoreGlucoseRecordRepository(firestore);
    private final FirestoreGlucoseSourceRepository sources = new FirestoreGlucoseSourceRepository(firestore);
    private final GlucoseIngestionService service = new GlucoseIngestionService(
            new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
            new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, Clock.systemUTC());

    @BeforeAll
    static void connect() throws Exception {
        if (!PROJECT.startsWith("demo-")) {
            throw new IllegalStateException("Emulator tests only run against a demo- project.");
        }
        firestore = FirestoreOptions.newBuilder()
                .setProjectId(PROJECT)
                .setEmulatorHost(System.getenv("FIRESTORE_EMULATOR_HOST"))
                .setCredentials(new FirestoreOptions.EmulatorCredentials())
                .build()
                .getService();
        // Fail fast with a clear message instead of hanging when the emulator is unreachable.
        firestore.collection("glucoseProbe").document("probe").get().get(30, TimeUnit.SECONDS);
    }

    @AfterAll
    static void close() throws Exception {
        if (firestore != null) {
            firestore.close();
        }
    }

    @Test
    void aThirtyDayDatasetRoundTripsThroughRealFirestoreAndReIngestionWritesNothing() throws Exception {
        Instant start = GlucoseBuckets.start(now.minus(Duration.ofDays(31)));
        List<RawGlucoseRecord> month = GlucoseFixtures.fiveMinuteSeries(start, 8_640);

        IngestionReport first = service.ingestReadings(uid, NIGHTSCOUT, month, new CheckpointAdvance(0, now));
        String sampleId = GlucoseBuckets.documentId(uid, NIGHTSCOUT, start);
        Object updatedAt = firestore.collection("glucoseReadings").document(sampleId).get().get().get("updatedAt");
        IngestionReport second = service.ingestReadings(uid, NIGHTSCOUT, month, new CheckpointAdvance(1, now));

        assertThat(first.status()).isEqualTo(IngestionStatus.SUCCEEDED);
        assertThat(first.summary().accepted()).isEqualTo(8_640);
        assertThat(first.checkpoint()).isEqualTo(CheckpointStatus.ADVANCED);
        assertThat(second.summary().duplicate()).isEqualTo(8_640);
        assertThat(second.checkpoint()).isEqualTo(CheckpointStatus.ADVANCED);
        assertThat(firestore.collection("glucoseReadings").document(sampleId).get().get().get("updatedAt"))
                .as("an idempotent re-ingestion does not rewrite the bucket").isEqualTo(updatedAt);

        List<GlucoseReading> stored = records.findReadings(uid, NIGHTSCOUT, start, start.plus(Duration.ofDays(30)));
        assertThat(stored).hasSize(8_640);
        assertThat(stored).isSortedAccordingTo(java.util.Comparator.comparing(GlucoseReading::observedAt));
        assertThat(stored.get(0).observedAt()).isEqualTo(start);
        assertThat(sources.find(uid, NIGHTSCOUT).orElseThrow().state(GlucoseCollection.READINGS)
                .checkpointVersion()).isEqualTo(2);
    }

    @Test
    void concurrentMergesIntoOneBucketLoseNothing() throws Exception {
        Instant bucket = GlucoseBuckets.start(now.minus(Duration.ofDays(2)));
        GlucoseNormalizer normalizer = new GlucoseNormalizer(GlucoseValidationProperties.defaults());
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<RecordOutcome>> writers = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                GlucoseReading reading = normalizer.normalize(NIGHTSCOUT, GlucoseFixtures.reading("c-" + i,
                        bucket.plusSeconds(300L * i), 100 + i), now).value();
                writers.add(() -> records.mergeReadings(uid, NIGHTSCOUT, bucket, List.of(reading), now)
                        .outcomes().get(0));
            }
            for (Future<RecordOutcome> outcome : pool.invokeAll(writers)) {
                assertThat(outcome.get()).isEqualTo(RecordOutcome.ACCEPTED);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(records.findReadings(uid, NIGHTSCOUT, bucket, bucket.plus(GlucoseBuckets.SIZE))).hasSize(16);
    }

    @Test
    void concurrentCheckpointAdvancesFromTheSameVersionLetExactlyOneWin() throws Exception {
        RunSummary success = new RunSummary(now, IngestionStatus.SUCCEEDED, 0, 0, 0, 0, 0, 0, 0, 0, 0, Map.of(), null,
                null, null);
        ExecutorService pool = Executors.newFixedThreadPool(6);
        List<CheckpointStatus> statuses = new ArrayList<>();
        try {
            List<Callable<CheckpointStatus>> runs = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                Instant watermark = now.plusSeconds(i);
                runs.add(() -> sources.recordRun(uid, NIGHTSCOUT, GlucoseCollection.TREATMENTS, success,
                        new CheckpointAdvance(0, watermark), now));
            }
            for (Future<CheckpointStatus> status : pool.invokeAll(runs)) {
                statuses.add(status.get());
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(statuses).filteredOn(status -> status == CheckpointStatus.ADVANCED).hasSize(1);
        assertThat(statuses).filteredOn(status -> status == CheckpointStatus.REJECTED_STALE_VERSION).hasSize(5);
        assertThat(sources.find(uid, NIGHTSCOUT).orElseThrow().state(GlucoseCollection.TREATMENTS)
                .checkpointVersion()).isEqualTo(1);
    }

    @Test
    void usersAreIsolatedAndMissingAmountsSurviveARealRoundTrip() {
        String other = "it-" + UUID.randomUUID();
        Instant at = now.minus(Duration.ofDays(1)).truncatedTo(ChronoUnit.SECONDS);
        service.ingestTreatments(uid, CSV, List.of(GlucoseFixtures.carbs(null, at, 0),
                GlucoseFixtures.bolus(null, at.plusSeconds(60), 1.5, null)), null);

        List<TreatmentEvent> mine = records.findTreatments(uid, CSV, at.minusSeconds(60), at.plusSeconds(600));
        List<TreatmentEvent> theirs = records.findTreatments(other, CSV, at.minusSeconds(60), at.plusSeconds(600));

        assertThat(theirs).isEmpty();
        assertThat(sources.findAll(other)).isEmpty();
        assertThat(mine).hasSize(2);
        assertThat(mine.get(0).carbsGrams()).isZero();
        assertThat(mine.get(0).insulinUnits()).isNull();
        assertThat(mine.get(1).insulinUnits()).isEqualTo(1.5);
        assertThat(mine.get(1).carbsGrams()).isNull();
        assertThat(sources.findAll(uid)).singleElement().satisfies(source -> assertThat(source.source()).isEqualTo(CSV));
    }

    @Test
    void aRevisionThatMovesWindowsSupersedesTheOldCopyInRealFirestore() {
        Instant oldWindow = GlucoseBuckets.start(now.minus(Duration.ofDays(3)));
        Instant before = oldWindow.plus(GlucoseBuckets.SIZE).minusSeconds(120);
        Instant after = before.plusSeconds(240);
        Instant newWindow = GlucoseBuckets.start(after);
        Instant v1 = now.minus(Duration.ofDays(3));

        service.ingestReadings(uid, NIGHTSCOUT, List.of(GlucoseFixtures.reading("m", before, 100, v1)), null);
        IngestionReport moved = service.ingestReadings(uid, NIGHTSCOUT,
                List.of(GlucoseFixtures.reading("m", after, 104, v1.plusSeconds(60))), null);

        assertThat(moved.records().get(0).outcome()).isEqualTo(RecordOutcome.UPDATED);
        assertThat(records.findReadings(uid, NIGHTSCOUT, oldWindow, oldWindow.plus(GlucoseBuckets.SIZE)))
                .singleElement().satisfies(history -> {
                    assertThat(history.valueMgDl()).isEqualTo(100.0);
                    assertThat(history.isSuperseded()).isTrue();
                    assertThat(history.countable()).isFalse();
                });
        assertThat(records.findReadings(uid, NIGHTSCOUT, newWindow, newWindow.plus(GlucoseBuckets.SIZE)))
                .singleElement().satisfies(active -> assertThat(active.countable()).isTrue());
        assertThat(records.findReadings(uid, NIGHTSCOUT, oldWindow, newWindow.plus(GlucoseBuckets.SIZE)))
                .singleElement().satisfies(active -> assertThat(active.observedAt()).isEqualTo(after));
    }

    @Test
    void concurrentRevisionsMovingOneRecordToDifferentWindowsLeaveExactlyOneActiveCopy() throws Exception {
        Instant origin = GlucoseBuckets.start(now.minus(Duration.ofDays(5)));
        Instant v1 = now.minus(Duration.ofDays(5));
        service.ingestReadings(uid, NIGHTSCOUT, List.of(GlucoseFixtures.reading("race", origin.plusSeconds(60), 100,
                v1)), null);
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Callable<IngestionReport>> revisions = new ArrayList<>();
            for (int i = 1; i <= 6; i++) {
                // Revision i lands i windows later and is modified i minutes after v1: revision 6 is the newest.
                Instant at = origin.plus(GlucoseBuckets.SIZE.multipliedBy(i)).plusSeconds(60);
                Instant modified = v1.plusSeconds(60L * i);
                double value = 100 + i;
                revisions.add(() -> service.ingestReadings(uid, NIGHTSCOUT,
                        List.of(GlucoseFixtures.reading("race", at, value, modified)), null));
            }
            for (Future<IngestionReport> report : pool.invokeAll(revisions)) {
                assertThat(report.get().status()).isEqualTo(IngestionStatus.SUCCEEDED);
            }
        } finally {
            pool.shutdownNow();
        }
        List<GlucoseReading> all = new ArrayList<>();
        for (int i = 0; i <= 6; i++) {
            Instant window = origin.plus(GlucoseBuckets.SIZE.multipliedBy(i));
            all.addAll(records.findReadings(uid, NIGHTSCOUT, window, window.plus(GlucoseBuckets.SIZE)));
        }
        assertThat(all).filteredOn(GlucoseReading::countable).singleElement()
                .satisfies(active -> assertThat(active.valueMgDl()).isEqualTo(106.0));
        assertThat(records.findReadings(uid, NIGHTSCOUT, origin, origin.plus(GlucoseBuckets.SIZE.multipliedBy(7))))
                .singleElement().satisfies(active -> assertThat(active.valueMgDl()).isEqualTo(106.0));
    }

    @Test
    void aBucketFilledToItsByteBudgetIsAcceptedByRealFirestore() {
        Instant bucket = GlucoseBuckets.start(now.minus(Duration.ofDays(7)));
        List<ClassificationEvidence> evidence = IntStream.range(0, 16)
                .mapToObj(i -> new ClassificationEvidence("f".repeat(120) + i, "v".repeat(128))).toList();
        DataProvenance provenance = new DataProvenance("p".repeat(128), "d".repeat(128), "m".repeat(128));
        List<RawTreatmentRecord> dense = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            dense.add(new RawTreatmentRecord("i".repeat(100) + i, TreatmentType.BOLUS, "L".repeat(64),
                    SourceTimestamp.ofEpochMillis(bucket.plusSeconds(30L * i).toEpochMilli()), null, 10.0, 1.0,
                    InsulinMeasure.DELIVERED, 1.5, evidence, provenance));
        }

        IngestionReport report = service.ingestTreatments(uid, NIGHTSCOUT, dense, null);

        assertThat(report.status()).isEqualTo(IngestionStatus.SUCCEEDED);
        assertThat(report.summary().accepted()).isPositive();
        assertThat(report.summary().rejectionReasons()).containsOnlyKeys("BUCKET_CAPACITY");
        assertThat(records.findTreatments(uid, NIGHTSCOUT, bucket, bucket.plus(GlucoseBuckets.SIZE)))
                .hasSize(report.summary().accepted());
    }
}
