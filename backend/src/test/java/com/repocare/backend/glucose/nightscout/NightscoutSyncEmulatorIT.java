package com.repocare.backend.glucose.nightscout;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.repocare.backend.firebase.repository.FirestoreGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.FirestoreGlucoseSourceRepository;
import com.repocare.backend.firebase.repository.FirestoreProviderConnectionRepository;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import com.repocare.backend.sensor.googlehealth.GoogleHealthTokenCipher;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * The Nightscout synchronization end to end on the LOCAL Firestore emulator: real glucose repositories, the real
 * shared providerConnections repository (lease and fence), a synthetic upstream ({@link FakeNightscout}). Measures the
 * initial 30-day synchronization and incremental synchronizations SEPARATELY and prints the timings. Emulator timings
 * are not production timings (the emulator has no real indexes and serializes more). Excluded from {@code mvn test}.
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
class NightscoutSyncEmulatorIT {

    private static Firestore firestore;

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

    @Test
    void initialThirtyDaySyncAndIncrementalSyncsMeasuredSeparately() {
        String uid = "it-" + UUID.randomUUID();
        FakeNightscout upstream = new FakeNightscout();
        NightscoutProperties properties = NightscoutProperties.defaults();
        ObjectMapper json = new ObjectMapper();
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        NightscoutCredentials credentials = new NightscoutCredentials(new GoogleHealthTokenCipher(
                "k1:" + Base64.getEncoder().encodeToString(key), "k1", new SecureRandom()), json);
        FirestoreGlucoseRecordRepository records = new FirestoreGlucoseRecordRepository(firestore,
                Duration.ofSeconds(20));
        FirestoreGlucoseSourceRepository sources = new FirestoreGlucoseSourceRepository(firestore,
                Duration.ofSeconds(20));
        FirestoreProviderConnectionRepository connections = new FirestoreProviderConnectionRepository(firestore);
        NightscoutClient client = new NightscoutClient(upstream, json);
        GlucoseIngestionService ingestion = new GlucoseIngestionService(
                new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
                new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, Clock.systemUTC());
        try (BoundedCalls bounded = new BoundedCalls(Duration.ofSeconds(20), 4)) {
            NightscoutConnectionService connectionService = new NightscoutConnectionService(properties, client,
                    credentials, connections, sources, records, bounded, started -> { }, Clock.systemUTC());
            NightscoutSyncService sync = new NightscoutSyncService(properties, client, credentials, connections,
                    sources, ingestion, connectionService, bounded, Clock.systemUTC());

            // 30 days of 5-minute CGM readings ending now, plus 4 treatments a day.
            Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
            for (int i = 0; i < 8_640; i++) {
                Instant at = now.minus(Duration.ofMinutes(5L * (8_639 - i)));
                upstream.entry("e-" + i, at, 90 + (i % 150), at.toEpochMilli());
            }
            for (int i = 0; i < 120; i++) {
                Instant at = now.minus(Duration.ofHours(6L * i)).minusSeconds(97);
                upstream.treatment("t-" + i, at, "Meal Bolus", 30.0, 3.0, at.toEpochMilli());
            }
            connectionService.connect(uid, "https://perf-site.nightscoutpro.com", FakeNightscout.KEY);

            long started = System.nanoTime();
            NightscoutSyncService.Outcome initial = sync.run(uid, NightscoutSyncService.Trigger.INITIAL);
            Duration initialTime = Duration.ofNanos(System.nanoTime() - started);
            assertThat(initial.result()).isEqualTo("SUCCESS");
            assertThat(initial.readings().sync().accepted()).isEqualTo(8_640);
            assertThat(initial.treatments().sync().accepted()).isEqualTo(120);

            List<Duration> incremental = new ArrayList<>();
            for (int step = 1; step <= 3; step++) {
                Instant at = now.plus(Duration.ofMinutes(5L * step));
                upstream.entry("next-" + step, at, 130, at.toEpochMilli());
                started = System.nanoTime();
                NightscoutSyncService.Outcome next = sync.run(uid, NightscoutSyncService.Trigger.SCHEDULED);
                incremental.add(Duration.ofNanos(System.nanoTime() - started));
                assertThat(next.result()).isEqualTo("SUCCESS");
                assertThat(next.readings().sync().accepted()).isEqualTo(1);
                assertThat(next.readings().sync().complete()).isTrue();
            }
            started = System.nanoTime();
            NightscoutSyncService.Outcome idle = sync.run(uid, NightscoutSyncService.Trigger.SCHEDULED);
            Duration idleTime = Duration.ofNanos(System.nanoTime() - started);
            assertThat(idle.result()).isEqualTo("NO_NEW_DATA");

            System.out.printf("NIGHTSCOUT-PERF initial 30-day sync: %d s (8,640 readings + 120 treatments; "
                            + "lease %d s)%n", initialTime.toSeconds(), properties.leaseDuration().toSeconds());
            System.out.printf("NIGHTSCOUT-PERF incremental (1 new reading): %s ms%n",
                    incremental.stream().map(d -> Long.toString(d.toMillis())).toList());
            System.out.printf("NIGHTSCOUT-PERF incremental (no change): %d ms (re-reads the 90-minute overlap)%n",
                    idleTime.toMillis());
            assertThat(connectionService.status(uid).state()).isIn("SYNCED", "STALE");
        }
    }
}
