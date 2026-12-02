package com.repocare.backend.glucose.nightscout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.repocare.backend.firebase.repository.FirestoreGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.FirestoreGlucoseSourceRepository;
import com.repocare.backend.firebase.repository.FirestoreProviderConnectionRepository;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.CoverageResponse;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.StatusResponse;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import com.repocare.backend.sensor.googlehealth.GoogleHealthTokenCipher;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.slf4j.LoggerFactory;

/**
 * LIVE verification of the real RepoCare Nightscout implementation against the owner's own Nightscout Pro site, with
 * the LOCAL Firestore emulator as storage (never production). Opt-in only: runs when FIRESTORE_EMULATOR_HOST,
 * NIGHTSCOUT_LIVE_SITE and NIGHTSCOUT_LIVE_KEY_FILE are all set. The read-only access key is read from a local file
 * OUTSIDE the repository and is never printed. Only aggregate counts, spans and ages are printed: no glucose values,
 * no record ids, no exact event times. Excluded from {@code mvn test} (IT suffix).
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
@EnabledIfEnvironmentVariable(named = "NIGHTSCOUT_LIVE_SITE", matches = ".+")
@EnabledIfEnvironmentVariable(named = "NIGHTSCOUT_LIVE_KEY_FILE", matches = ".+")
class NightscoutLiveVerificationIT {

    private static final Duration POLL_EVERY = Duration.ofSeconds(90);

    private static Firestore firestore;

    @BeforeAll
    static void setUp() throws Exception {
        // Without a logback config file, logback logs everything at DEBUG, and HttpClient's DEBUG output includes the
        // request line (the token exchange path contains the access key). Silence it before any request is made.
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).setLevel(Level.INFO);
        ((Logger) LoggerFactory.getLogger("org.apache.hc")).setLevel(Level.OFF);
        assertThat(LoggerFactory.getLogger("org.apache.hc.client5.http.impl.classic.MainClientExec").isDebugEnabled())
                .isFalse();
        assertThat(LoggerFactory.getLogger("org.apache.hc.client5.http.wire").isErrorEnabled()).isFalse();

        String emulator = System.getenv("FIRESTORE_EMULATOR_HOST");
        assertThat(emulator).as("storage must be the LOCAL emulator").matches("(127\\.0\\.0\\.1|localhost):\\d+");
        firestore = FirestoreOptions.newBuilder().setProjectId("demo-repocare-live")
                .setEmulatorHost(emulator)
                .setCredentials(new FirestoreOptions.EmulatorCredentials()).build().getService();
        firestore.collection("glucoseProbe").document("probe").get().get(30, TimeUnit.SECONDS);
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (firestore != null) {
            firestore.close();
        }
    }

    private static String readKey() throws Exception {
        Path file = Path.of(System.getenv("NIGHTSCOUT_LIVE_KEY_FILE")).toRealPath();
        Path repo = Path.of("").toAbsolutePath().getParent().toRealPath();
        if (file.startsWith(repo)) {
            fail("The key file must be outside the repository.");
        }
        String key = Files.readString(file).strip();
        if (key.isEmpty()) {
            fail("The key file is empty.");
        }
        return key;
    }

    private static void report(String format, Object... args) {
        System.out.printf("LIVE " + format + "%n", args);
    }

    private static <T> Map<String, Long> histogram(List<T> items, Function<T, Object> key) {
        return items.stream().collect(Collectors.groupingBy(item -> String.valueOf(key.apply(item)), TreeMap::new,
                Collectors.counting()));
    }

    private static double hours(Instant from, Instant to) {
        return from == null || to == null ? 0 : Duration.between(from, to).toMinutes() / 60.0;
    }

    @Test
    @Timeout(value = 45, unit = TimeUnit.MINUTES)
    void theRealImplementationSynchronizesTheOwnersNightscoutSite() throws Exception {
        String siteUrl = System.getenv("NIGHTSCOUT_LIVE_SITE").strip();
        Duration incrementalWait = Duration.ofMinutes(Long.parseLong(
                Objects.requireNonNullElse(System.getenv("NIGHTSCOUT_LIVE_INCREMENTAL_WAIT_MINUTES"), "25")));
        String uid = "live-" + UUID.randomUUID();
        Clock clock = Clock.systemUTC();

        NightscoutProperties properties = NightscoutProperties.defaults();
        ObjectMapper json = new ObjectMapper();
        byte[] sealingKey = new byte[32];
        new SecureRandom().nextBytes(sealingKey);
        NightscoutCredentials credentials = new NightscoutCredentials(new GoogleHealthTokenCipher(
                "k1:" + Base64.getEncoder().encodeToString(sealingKey), "k1", new SecureRandom()), json);
        FirestoreGlucoseRecordRepository records = new FirestoreGlucoseRecordRepository(firestore,
                Duration.ofSeconds(20));
        FirestoreGlucoseSourceRepository sources = new FirestoreGlucoseSourceRepository(firestore,
                Duration.ofSeconds(20));
        FirestoreProviderConnectionRepository connections = new FirestoreProviderConnectionRepository(firestore);
        GlucoseIngestionService ingestion = new GlucoseIngestionService(
                new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
                new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);

        NightscoutSite site = NightscoutSite.parse(siteUrl, properties.trustedHostSuffixes());
        GlucoseSource source = new GlucoseSource(GlucoseProvider.NIGHTSCOUT, site.connectionId());

        try (ApacheNightscoutTransport transport = new ApacheNightscoutTransport(properties);
                BoundedCalls bounded = new BoundedCalls(Duration.ofSeconds(20), 4)) {
            NightscoutClient client = new NightscoutClient(transport, json);
            NightscoutConnectionService connectionService = new NightscoutConnectionService(properties, client,
                    credentials, connections, sources, records, bounded, started -> { }, clock);
            NightscoutSyncService sync = new NightscoutSyncService(properties, client, credentials, connections,
                    sources, ingestion, connectionService, bounded, clock);

            // 1. Connect: trusted host, API v3, token exchange, read-only permission check, sealed storage.
            String key = readKey();
            StatusResponse connected = connectionService.connect(uid, siteUrl, key);
            report("connect: state=%s (trusted host, API v3, token exchange and read-only permissions accepted)",
                    connected.state());
            assertThat(connected.state()).isIn("CONNECTED", "SYNCING");
            var stored = connections.find(uid, NightscoutConnectionService.PROVIDER).orElseThrow();
            assertThat(stored.encryptedSession()).as("credentials are stored sealed").isNotNull();
            // A boolean, so that a failure message can never echo the key or the sealed value.
            boolean plaintextStored = json.writeValueAsString(stored.encryptedSession()).contains(key);
            assertThat(plaintextStored).as("the access key is not stored in plain text").isFalse();

            // 2. Initial synchronization (30-day request; Nightscout returns what it still has).
            long started = System.nanoTime();
            NightscoutSyncService.Outcome initial = sync.run(uid, NightscoutSyncService.Trigger.INITIAL);
            long initialMillis = (System.nanoTime() - started) / 1_000_000;
            report("initial sync: result=%s in %d ms", initial.result(), initialMillis);
            report("  readings:   %s", initial.readings().sync());
            report("  treatments: %s", initial.treatments().sync());
            report("  unsupported treatments=%d, deleted at source=%d, capacity-rejected=%d/%d, incomplete=%s/%s",
                    initial.unsupportedTreatments(), initial.deletedAtSource(),
                    initial.readings().capacityRejected(), initial.treatments().capacityRejected(),
                    initial.readings().incompleteReason(), initial.treatments().incompleteReason());
            assertThat(initial.result()).isIn("SUCCESS", "NO_NEW_DATA");
            assertThat(initial.readings().sync().failed()).isZero();
            assertThat(initial.treatments().sync().failed()).isZero();
            assertThat(initial.readings().sync().complete()).isTrue();
            assertThat(initial.treatments().sync().complete()).isTrue();

            Instant from = clock.instant().minus(Duration.ofDays(35));
            Instant to = clock.instant().plus(Duration.ofDays(1));
            List<GlucoseReading> readings = records.findReadings(uid, source, from, to);
            List<TreatmentEvent> treatments = records.findTreatments(uid, source, from, to);
            report("persisted: readings=%d (countable %d), treatments=%d (countable %d)", readings.size(),
                    readings.stream().filter(GlucoseReading::countable).count(), treatments.size(),
                    treatments.stream().filter(TreatmentEvent::countable).count());
            assertThat(readings).hasSize(initial.readings().sync().accepted());
            assertThat(treatments).hasSize(initial.treatments().sync().accepted());
            assertNoDuplicateSources(readings, treatments);

            // 3. Coverage and latest reading.
            CoverageResponse coverage = connectionService.coverage(uid);
            report("coverage: requested %d days, available history %.2f days; readings span %.1f h, "
                            + "treatments span %.1f h",
                    coverage.initialHistoryDays(), coverage.availableHistoryDays(),
                    hours(coverage.readings().coverageFrom(), coverage.readings().coverageTo()),
                    coverage.treatments() == null ? 0
                            : hours(coverage.treatments().coverageFrom(), coverage.treatments().coverageTo()));
            assertThat(coverage.initialHistoryDays()).isEqualTo(30);

            String jwt = client.exchangeToken(site, key);
            Instant upstreamNewest = newestUpstreamEntry(client, site, jwt, clock.instant().minus(Duration.ofHours(6)));
            sync.run(uid, NightscoutSyncService.Trigger.SCHEDULED);
            StatusResponse status = connectionService.status(uid);
            Instant latest = status.latestReading() == null ? null : status.latestReading().recordedAt();
            report("status: state=%s, latest reading age=%s min, equals newest upstream entry=%s, "
                            + "last successful sync recorded=%s",
                    status.state(), status.latestReadingAgeMinutes(), Objects.equals(latest, upstreamNewest),
                    status.lastSyncAt() != null);
            assertThat(status.state()).isIn("SYNCED", "STALE", "NO_DATA");
            if (upstreamNewest != null) {
                assertThat(latest).as("latest stored reading vs newest upstream entry").isNotNull();
                assertThat(latest).isAfterOrEqualTo(upstreamNewest);
            }

            // 4. Treatment classification (aggregates only).
            report("treatment types: %s", histogram(treatments, TreatmentEvent::type));
            report("source event types: %s", histogram(treatments, TreatmentEvent::sourceEventType));
            report("bolus initiation: %s", histogram(treatments, TreatmentEvent::bolusInitiation));
            report("insulin measure: %s", histogram(treatments, TreatmentEvent::insulinMeasure));
            report("classification evidence: %s", histogram(
                    treatments.stream().flatMap(t -> t.classificationEvidence() == null ? java.util.stream.Stream.empty()
                            : t.classificationEvidence().stream()).toList(), Object::toString));
            report("treatments with carbs=%d, with insulin=%d, with both=%d",
                    treatments.stream().filter(t -> t.carbsGrams() != null).count(),
                    treatments.stream().filter(t -> t.insulinUnits() != null).count(),
                    treatments.stream().filter(t -> t.carbsGrams() != null && t.insulinUnits() != null).count());
            report("unsupported upstream treatments (eventType | has insulin | has carbs | has rate): %s",
                    unsupportedTreatmentLabels(client, site, jwt,
                            clock.instant().minus(properties.initialHistory()).toEpochMilli(), properties));
            report("reading measurement types: %s", histogram(readings, GlucoseReading::measurementType));
            report("reading quality flags: %s", histogram(readings.stream()
                    .flatMap(r -> r.qualityFlags().stream()).toList(), Object::toString));

            // 5. Repeat synchronization: nothing duplicated.
            int readingsBefore = records.findReadings(uid, source, from, to).size();
            int treatmentsBefore = records.findTreatments(uid, source, from, to).size();
            NightscoutSyncService.Outcome replay = sync.run(uid, NightscoutSyncService.Trigger.SCHEDULED);
            report("repeat sync: result=%s; readings %s; treatments %s", replay.result(), replay.readings().sync(),
                    replay.treatments().sync());
            List<GlucoseReading> afterReplay = records.findReadings(uid, source, from, to);
            List<TreatmentEvent> treatmentsAfterReplay = records.findTreatments(uid, source, from, to);
            assertThat(afterReplay).hasSize(readingsBefore + replay.readings().sync().accepted());
            assertThat(treatmentsAfterReplay).hasSize(treatmentsBefore + replay.treatments().sync().accepted());
            assertNoDuplicateSources(afterReplay, treatmentsAfterReplay);

            // 6. Incremental: wait for the uploader to deliver a new reading, then a replay of that window.
            Instant baseline = latestCountable(afterReplay);
            Instant waitUntil = clock.instant().plus(incrementalWait);
            NightscoutSyncService.Outcome incremental = null;
            int polls = 0;
            while (clock.instant().isBefore(waitUntil)) {
                Thread.sleep(POLL_EVERY.toMillis());
                polls++;
                NightscoutSyncService.Outcome run = sync.run(uid, NightscoutSyncService.Trigger.SCHEDULED);
                assertThat(run.readings().sync().failed()).isZero();
                Instant now = latestCountable(records.findReadings(uid, source, from, to));
                if (run.readings().sync().accepted() > 0 && now != null && (baseline == null || now.isAfter(baseline))) {
                    incremental = run;
                    report("incremental sync after %d polls (~%d min): result=%s; readings %s; treatments %s; "
                                    + "newest reading advanced by %d min", polls, polls * POLL_EVERY.toSeconds() / 60,
                            run.result(), run.readings().sync(), run.treatments().sync(),
                            baseline == null ? 0 : Duration.between(baseline, now).toMinutes());
                    break;
                }
            }
            if (incremental == null) {
                fail("No new upstream reading arrived within " + incrementalWait.toMinutes() + " minutes.");
            }
            int beforeIncrementalReplay = records.findReadings(uid, source, from, to).size();
            NightscoutSyncService.Outcome incrementalReplay = sync.run(uid, NightscoutSyncService.Trigger.SCHEDULED);
            List<GlucoseReading> finalReadings = records.findReadings(uid, source, from, to);
            List<TreatmentEvent> finalTreatments = records.findTreatments(uid, source, from, to);
            report("incremental replay: readings %s; stored readings %d -> %d", incrementalReplay.readings().sync(),
                    beforeIncrementalReplay, finalReadings.size());
            assertThat(finalReadings).hasSize(beforeIncrementalReplay + incrementalReplay.readings().sync().accepted());
            assertNoDuplicateSources(finalReadings, finalTreatments);

            // 7. Disconnect: credentials removed, synchronization refused, stored data kept.
            StatusResponse disconnected = connectionService.disconnect(uid);
            var afterDisconnect = connections.find(uid, NightscoutConnectionService.PROVIDER).orElseThrow();
            NightscoutException refused = null;
            try {
                sync.run(uid, NightscoutSyncService.Trigger.SCHEDULED);
            } catch (NightscoutException expected) {
                refused = expected;
            }
            int keptReadings = records.findReadings(uid, source, from, to).size();
            int keptTreatments = records.findTreatments(uid, source, from, to).size();
            report("disconnect: state=%s, credentials removed=%s, sync afterwards=%s, data kept: readings %d/%d, "
                            + "treatments %d/%d", disconnected.state(), afterDisconnect.encryptedSession() == null,
                    refused == null ? "ALLOWED" : refused.kind(), keptReadings, finalReadings.size(), keptTreatments,
                    finalTreatments.size());
            assertThat(disconnected.state()).isEqualTo("DISCONNECTED");
            assertThat(afterDisconnect.encryptedSession()).isNull();
            assertThat(refused).isNotNull();
            assertThat(refused.kind()).isEqualTo(NightscoutException.Kind.NOT_CONNECTED);
            assertThat(keptReadings).isEqualTo(finalReadings.size());
            assertThat(keptTreatments).isEqualTo(finalTreatments.size());

            // 8. A wrong key for the same site is refused (last: Nightscout may delay requests after a failure).
            NightscoutException rejected = null;
            try {
                connectionService.connect("live-" + UUID.randomUUID(), siteUrl, "repocare-wrong-key-0000000000");
            } catch (NightscoutException expected) {
                rejected = expected;
            }
            report("wrong key: %s", rejected == null ? "ACCEPTED (unexpected)" : rejected.kind());
            assertThat(rejected).isNotNull();
            assertThat(rejected.kind()).isEqualTo(NightscoutException.Kind.ACCESS_KEY_REJECTED);
        }
    }

    /** Newest valid entry time that Nightscout reports as changed since {@code since}, or null. */
    private static Instant newestUpstreamEntry(NightscoutClient client, NightscoutSite site, String jwt,
            Instant since) {
        List<JsonNode> page = client.history(site, jwt, NightscoutClient.ENTRIES, since.toEpochMilli(), 500);
        return page.stream()
                .filter(node -> node.path("isValid").asBoolean(true))
                .filter(node -> node.path("date").isNumber())
                .map(node -> Instant.ofEpochMilli(node.path("date").asLong()))
                .max(Instant::compareTo).orElse(null);
    }

    /** Labels (and which amount fields are present) of the treatments the mapper does not store. No values. */
    private static Map<String, Long> unsupportedTreatmentLabels(NightscoutClient client, NightscoutSite site,
            String jwt, long fromMillis, NightscoutProperties properties) {
        Map<String, JsonNode> byId = new java.util.LinkedHashMap<>();
        long cursor = fromMillis;
        for (int page = 0; page < properties.maxPagesPerRun(); page++) {
            List<JsonNode> rows = client.history(site, jwt, NightscoutClient.TREATMENTS, cursor,
                    properties.pageSize());
            rows.forEach(row -> byId.put(NightscoutMapper.id(row) + "|" + row.path("srvModified").asText(), row));
            if (rows.size() < properties.pageSize()) {
                break;
            }
            Long last = NightscoutMapper.serverModified(rows.get(rows.size() - 1), NightscoutClient.TREATMENTS);
            if (last == null || last - 1 <= cursor) {
                break;
            }
            cursor = last - 1;
        }
        return byId.values().stream()
                .filter(row -> NightscoutMapper.type(row.path("eventType").asText(null),
                        row.path("carbs").isNumber() ? row.path("carbs").asDouble() : null,
                        row.path("insulin").isNumber() ? row.path("insulin").asDouble() : null) == null)
                .collect(Collectors.groupingBy(row -> row.path("eventType").asText("(none)") + " | "
                                + row.path("insulin").isNumber() + " | " + row.path("carbs").isNumber() + " | "
                                + (row.has("rate") || row.has("absolute") || row.has("percent")),
                        TreeMap::new, Collectors.counting()));
    }

    private static Instant latestCountable(List<GlucoseReading> readings) {
        return readings.stream().filter(GlucoseReading::countable).map(GlucoseReading::observedAt)
                .max(Instant::compareTo).orElse(null);
    }

    private static void assertNoDuplicateSources(List<GlucoseReading> readings, List<TreatmentEvent> treatments) {
        long readingIds = readings.stream().map(GlucoseReading::sourceRecordId).filter(Objects::nonNull).count();
        long distinctReadingIds = readings.stream().map(GlucoseReading::sourceRecordId).filter(Objects::nonNull)
                .distinct().count();
        long treatmentIds = treatments.stream().map(TreatmentEvent::sourceRecordId).filter(Objects::nonNull).count();
        long distinctTreatmentIds = treatments.stream().map(TreatmentEvent::sourceRecordId).filter(Objects::nonNull)
                .distinct().count();
        long readingKeys = readings.stream().map(GlucoseReading::recordKey).distinct().count();
        long treatmentKeys = treatments.stream().map(TreatmentEvent::recordKey).distinct().count();
        report("  duplicate check: reading source ids %d/%d distinct, treatment source ids %d/%d distinct, "
                        + "record keys %d/%d and %d/%d distinct", distinctReadingIds, readingIds, distinctTreatmentIds,
                treatmentIds, readingKeys, readings.size(), treatmentKeys, treatments.size());
        assertThat(distinctReadingIds).as("no reading stored twice").isEqualTo(readingIds);
        assertThat(distinctTreatmentIds).as("no treatment stored twice").isEqualTo(treatmentIds);
        assertThat(readingKeys).isEqualTo(readings.size());
        assertThat(treatmentKeys).isEqualTo(treatments.size());
    }
}
