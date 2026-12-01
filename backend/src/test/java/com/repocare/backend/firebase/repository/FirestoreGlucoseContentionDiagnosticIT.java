package com.repocare.backend.firebase.repository;

import static com.repocare.backend.glucose.GlucoseFixtures.CSV;
import static com.repocare.backend.glucose.GlucoseFixtures.NIGHTSCOUT;

import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
 * DIAGNOSTIC (not an assertion suite): isolates where Firestore transaction lock contention comes from, on the local
 * emulator only. Prints duration, failures and stored count per scenario. No retries beyond the SDK's own.
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
class FirestoreGlucoseContentionDiagnosticIT {

    private static Firestore firestore;
    private static final int WRITERS = 16;
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    private final GlucoseNormalizer normalizer = new GlucoseNormalizer(GlucoseValidationProperties.defaults());

    @BeforeAll
    static void connect() throws Exception {
        firestore = FirestoreOptions.newBuilder().setProjectId("demo-repocare-glucose")
                .setEmulatorHost(System.getenv("FIRESTORE_EMULATOR_HOST"))
                .setCredentials(new FirestoreOptions.EmulatorCredentials()).build().getService();
        firestore.collection("glucoseProbe").document("probe").get().get(30, TimeUnit.SECONDS);
    }

    @AfterAll
    static void close() throws Exception {
        firestore.close();
    }

    private record Write(String uid, GlucoseSource source, Instant bucket, GlucoseReading reading) {
    }

    private void scenario(String name, IntFunction<Write> writes, boolean concurrent) throws Exception {
        FirestoreGlucoseRecordRepository records = new FirestoreGlucoseRecordRepository(firestore,
                Duration.ofSeconds(60));
        List<Callable<String>> tasks = new ArrayList<>();
        List<Write> all = new ArrayList<>();
        for (int i = 0; i < WRITERS; i++) {
            Write write = writes.apply(i);
            all.add(write);
            tasks.add(() -> {
                long started = System.nanoTime();
                try {
                    records.mergeReadings(write.uid(), write.source(), write.bucket(), List.of(write.reading()), now,
                            null);
                    return "OK " + (System.nanoTime() - started) / 1_000_000 + "ms";
                } catch (RuntimeException failure) {
                    Throwable root = failure;
                    while (root.getCause() != null) {
                        root = root.getCause();
                    }
                    return "FAIL " + (System.nanoTime() - started) / 1_000_000 + "ms " + root.getMessage();
                }
            });
        }
        long started = System.nanoTime();
        List<String> results = new ArrayList<>();
        if (concurrent) {
            ExecutorService pool = Executors.newFixedThreadPool(8);
            try {
                for (Future<String> result : pool.invokeAll(tasks)) {
                    results.add(result.get());
                }
            } finally {
                pool.shutdownNow();
            }
        } else {
            for (Callable<String> task : tasks) {
                results.add(task.call());
            }
        }
        long total = (System.nanoTime() - started) / 1_000_000;
        long failures = results.stream().filter(result -> result.startsWith("FAIL")).count();
        long stored = all.stream().map(w -> w.uid() + "|" + w.source() + "|" + w.bucket()).distinct()
                .mapToLong(key -> {
                    Write first = all.stream().filter(w -> (w.uid() + "|" + w.source() + "|" + w.bucket()).equals(key))
                            .findFirst().orElseThrow();
                    return records.findReadings(first.uid(), first.source(), first.bucket(),
                            first.bucket().plus(GlucoseBuckets.SIZE)).size();
                }).sum();
        long maxMs = results.stream().mapToLong(r -> Long.parseLong(r.split(" ")[1].replace("ms", ""))).max()
                .orElse(0);
        System.out.printf("DIAG %-48s total=%6dms max=%6dms failures=%2d stored=%2d/%d%n", name, total, maxMs,
                failures, stored, WRITERS);
        results.stream().filter(r -> r.startsWith("FAIL")).limit(2).forEach(r -> System.out.println("DIAG   " + r));
    }

    private GlucoseReading idReading(GlucoseSource source, Instant bucket, int i) {
        return normalizer.normalize(source, GlucoseFixtures.reading("x-" + UUID.randomUUID(),
                bucket.plusSeconds(300L * i), 100 + i), now).value();
    }

    private GlucoseReading fingerprintReading(Instant bucket, int i) {
        Instant at = bucket.plusSeconds(300L * i);
        return normalizer.normalize(CSV, new RawGlucoseRecord(null, 100.0 + i, "mg/dL",
                com.repocare.backend.glucose.normalize.SourceTimestamp.ofEpochMillis(at.toEpochMilli()), null, null,
                com.repocare.backend.glucose.model.MeasurementType.CGM, null), now).value();
    }

    @Test
    void contentionScenarios() throws Exception {
        Instant base = GlucoseBuckets.start(now.minus(Duration.ofDays(3)));
        String user = "diag-" + UUID.randomUUID();

        scenario("A one bucket, 16 concurrent, fingerprint (no lookup)",
                i -> new Write(user, CSV, base, fingerprintReading(base, i)), true);
        scenario("B one bucket, 16 concurrent, source ids (lookup)",
                i -> new Write(user, NIGHTSCOUT, base.minus(GlucoseBuckets.SIZE),
                        idReading(NIGHTSCOUT, base.minus(GlucoseBuckets.SIZE), i)), true);
        scenario("C 16 buckets one user, concurrent, source ids (lookup)",
                i -> new Write(user, NIGHTSCOUT, base.minus(GlucoseBuckets.SIZE.multipliedBy(10L + i)),
                        idReading(NIGHTSCOUT, base.minus(GlucoseBuckets.SIZE.multipliedBy(10L + i)), 0)), true);
        scenario("D 16 users one bucket each, concurrent, source ids",
                i -> new Write("diag-" + UUID.randomUUID(), NIGHTSCOUT, base,
                        idReading(NIGHTSCOUT, base, 0)), true);
        scenario("E one bucket, 16 sequential, source ids (real sync shape)",
                i -> new Write(user, NIGHTSCOUT, base.minus(GlucoseBuckets.SIZE.multipliedBy(40)),
                        idReading(NIGHTSCOUT, base.minus(GlucoseBuckets.SIZE.multipliedBy(40)), i)), false);
    }
}
