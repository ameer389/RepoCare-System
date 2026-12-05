package com.repocare.backend.glucose.nightscout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.repocare.backend.firebase.repository.FirestoreGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.FirestoreGlucoseSourceRepository;
import com.repocare.backend.firebase.repository.FirestoreProviderConnectionRepository;
import com.repocare.backend.glucose.analytics.AnalyticsPolicy;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.AnalyticsResponse;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService;
import com.repocare.backend.glucose.carelink.CareLinkCsvImportService;
import com.repocare.backend.glucose.carelink.CareLinkCsvProperties;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.ImportResponse;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler.Match;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.model.CanonicalRecord;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentEvent;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.slf4j.LoggerFactory;

/**
 * OPT-IN cross-source gate (validates the cross-source reconciliation rules): the owner's live Nightscout history and their
 * CareLink CSV export, both stored ONLY in the LOCAL Firestore emulator, compared over their real overlap, separately
 * for CGM readings, carbohydrate entries and delivered boluses. Prints aggregates only (counts, durations, offset and
 * difference statistics): no values, record ids, device serials, site address or event times. The read-only key is
 * read from a file OUTSIDE the repository and never printed. Everything the test wrote is deleted at the end.
 * <pre>
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:8085
 *   NIGHTSCOUT_LIVE_SITE=&lt;site&gt;  NIGHTSCOUT_LIVE_KEY_FILE=&lt;file outside the repository&gt;
 *   CARELINK_REAL_EXPORT=&lt;csv&gt;  CARELINK_REAL_TIMEZONE=&lt;IANA zone&gt;
 *   ./mvnw test -Dtest=NightscoutCsvOverlapIT
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
@EnabledIfEnvironmentVariable(named = "NIGHTSCOUT_LIVE_SITE", matches = ".+")
@EnabledIfEnvironmentVariable(named = "NIGHTSCOUT_LIVE_KEY_FILE", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CARELINK_REAL_EXPORT", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CARELINK_REAL_TIMEZONE", matches = ".+")
class NightscoutCsvOverlapIT {

    /** Diagnostic search radius for systematic offsets; it is NOT a matching tolerance of the product. */
    private static final Duration DIAGNOSTIC = Duration.ofMinutes(15);
    private static final List<String> COLLECTIONS = List.of("glucoseReadings", "glucoseTreatments", "glucoseSources",
            "providerConnections", "providerAccountLinks", "providerSyncLeases");

    private static void report(String format, Object... args) {
        System.out.printf("GATE " + format + "%n", args);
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

    /** One comparable fact: its time and amount. */
    private record Fact(Instant at, double amount) {
    }

    /** Greedy one-to-one pairing by smallest time difference within {@code window}. */
    private record Pairing(int pairs, int ambiguous, int unmatchedCsv, int unmatchedNightscout, long[] offsetsMillis,
            double[] amountDifferences) {
    }

    private static Pairing pair(List<Fact> csv, List<Fact> nightscout, Duration window) {
        record Candidate(int c, int n, long offset) {
        }
        List<Candidate> candidates = new ArrayList<>();
        int ambiguous = 0;
        for (int c = 0; c < csv.size(); c++) {
            int within = 0;
            for (int n = 0; n < nightscout.size(); n++) {
                long offset = Duration.between(csv.get(c).at(), nightscout.get(n).at()).toMillis();
                if (Math.abs(offset) <= window.toMillis()) {
                    candidates.add(new Candidate(c, n, offset));
                    within++;
                }
            }
            if (within > 1) {
                ambiguous++;
            }
        }
        candidates.sort((a, b) -> Long.compare(Math.abs(a.offset()), Math.abs(b.offset())));
        boolean[] usedCsv = new boolean[csv.size()];
        boolean[] usedNs = new boolean[nightscout.size()];
        List<Long> offsets = new ArrayList<>();
        List<Double> differences = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (usedCsv[candidate.c()] || usedNs[candidate.n()]) {
                continue;
            }
            usedCsv[candidate.c()] = true;
            usedNs[candidate.n()] = true;
            offsets.add(candidate.offset());
            differences.add(nightscout.get(candidate.n()).amount() - csv.get(candidate.c()).amount());
        }
        int pairs = offsets.size();
        return new Pairing(pairs, ambiguous, csv.size() - pairs, nightscout.size() - pairs,
                offsets.stream().mapToLong(Long::longValue).sorted().toArray(),
                differences.stream().mapToDouble(Double::doubleValue).sorted().toArray());
    }

    private static String stats(long[] millis) {
        if (millis.length == 0) {
            return "n/a";
        }
        long[] abs = Arrays.stream(millis).map(Math::abs).sorted().toArray();
        return String.format("median %.1f s, median |.| %.1f s, p95 |.| %.1f s, max |.| %.1f s",
                millis[millis.length / 2] / 1000.0, abs[abs.length / 2] / 1000.0,
                abs[(int) Math.min(abs.length - 1, Math.floor(abs.length * 0.95))] / 1000.0,
                abs[abs.length - 1] / 1000.0);
    }

    private static String stats(double[] differences, double tolerance) {
        if (differences.length == 0) {
            return "n/a";
        }
        long equal = Arrays.stream(differences).filter(d -> Math.abs(d) <= tolerance).count();
        double maxAbs = Arrays.stream(differences).map(Math::abs).max().orElse(0);
        return String.format("within tolerance %d/%d, max |difference| %.3f", equal, differences.length, maxAbs);
    }

    private static <T> List<Fact> facts(List<T> items, java.util.function.Function<T, Instant> at,
            ToDoubleFunction<T> amount) {
        return items.stream().map(i -> new Fact(at.apply(i), amount.applyAsDouble(i)))
                .sorted((a, b) -> a.at().compareTo(b.at())).toList();
    }

    private static void compare(String label, List<Fact> csv, List<Fact> nightscout, Duration window,
            double tolerance) {
        Pairing strict = pair(csv, nightscout, window);
        Pairing wide = pair(csv, nightscout, DIAGNOSTIC);
        report("%s: CSV %d, Nightscout %d", label, csv.size(), nightscout.size());
        report("  within %d s: one-to-one pairs %d (CSV records with several candidates: %d), unmatched CSV %d, "
                + "unmatched Nightscout %d", window.toSeconds(), strict.pairs(), strict.ambiguous(),
                strict.unmatchedCsv(), strict.unmatchedNightscout());
        report("  time offset (Nightscout - CSV): %s", stats(strict.offsetsMillis()));
        report("  amount (Nightscout - CSV): %s", stats(strict.amountDifferences(), tolerance));
        report("  diagnostic within %d min: pairs %d, unmatched CSV %d, unmatched Nightscout %d; offset %s",
                DIAGNOSTIC.toMinutes(), wide.pairs(), wide.unmatchedCsv(), wide.unmatchedNightscout(),
                stats(wide.offsetsMillis()));
    }

    private static <T extends CanonicalRecord<T>> List<T> within(List<T> items, Instant from, Instant to) {
        return items.stream().filter(i -> !i.time().isBefore(from) && i.time().isBefore(to)).toList();
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.MINUTES)
    void nightscoutAndTheCsvAgreeOverTheirRealOverlap() throws Exception {
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).setLevel(Level.INFO);
        ((Logger) LoggerFactory.getLogger("org.apache.hc")).setLevel(Level.OFF);
        String emulatorHost = System.getenv("FIRESTORE_EMULATOR_HOST");
        assertThat(emulatorHost).as("storage must be the LOCAL emulator").matches("(127\\.0\\.0\\.1|localhost):\\d+");
        Firestore firestore = FirestoreOptions.newBuilder().setProjectId("demo-repocare-glucose")
                .setEmulatorHost(emulatorHost).setCredentials(new FirestoreOptions.EmulatorCredentials()).build()
                .getService();
        String uid = "gate-" + UUID.randomUUID();
        Clock clock = Clock.systemUTC();
        try {
            ObjectMapper json = new ObjectMapper();
            byte[] sealingKey = new byte[32];
            new SecureRandom().nextBytes(sealingKey);
            NightscoutCredentials credentials = new NightscoutCredentials(new GoogleHealthTokenCipher(
                    "k1:" + Base64.getEncoder().encodeToString(sealingKey), "k1", new SecureRandom()), json);
            FirestoreGlucoseRecordRepository records = new FirestoreGlucoseRecordRepository(firestore,
                    Duration.ofSeconds(30));
            FirestoreGlucoseSourceRepository sources = new FirestoreGlucoseSourceRepository(firestore,
                    Duration.ofSeconds(30));
            FirestoreProviderConnectionRepository connections = new FirestoreProviderConnectionRepository(firestore);
            GlucoseIngestionService ingestion = new GlucoseIngestionService(
                    new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
                    new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);
            NightscoutProperties properties = NightscoutProperties.defaults();
            String siteUrl = System.getenv("NIGHTSCOUT_LIVE_SITE").strip();
            NightscoutSite site = NightscoutSite.parse(siteUrl, properties.trustedHostSuffixes());
            GlucoseSource nsSource = new GlucoseSource(GlucoseProvider.NIGHTSCOUT, site.connectionId());

            // 1. Nightscout: the real connect + initial synchronization (read-only key, sealed in the emulator).
            try (ApacheNightscoutTransport transport = new ApacheNightscoutTransport(properties);
                    BoundedCalls bounded = new BoundedCalls(Duration.ofSeconds(20), 4)) {
                NightscoutClient client = new NightscoutClient(transport, json);
                NightscoutConnectionService connectionService = new NightscoutConnectionService(properties, client,
                        credentials, connections, sources, records, bounded, started -> { }, clock);
                NightscoutSyncService sync = new NightscoutSyncService(properties, client, credentials, connections,
                        sources, ingestion, connectionService, bounded, clock);
                connectionService.connect(uid, siteUrl, readKey());
                NightscoutSyncService.Outcome outcome = sync.run(uid, NightscoutSyncService.Trigger.INITIAL);
                report("nightscout sync: %s; readings complete=%s, treatments complete=%s", outcome.result(),
                        outcome.readings().sync().complete(), outcome.treatments().sync().complete());
                connectionService.disconnect(uid);
            }

            // 2. CSV import into the same user.
            String zone = System.getenv("CARELINK_REAL_TIMEZONE");
            ImportResponse imported = new CareLinkCsvImportService(CareLinkCsvProperties.defaults(), ingestion,
                    records, sources, clock).importExport(uid,
                    Files.readAllBytes(Path.of(System.getenv("CARELINK_REAL_EXPORT"))), zone, false);
            GlucoseSource csvSource = new GlucoseSource(GlucoseProvider.CARELINK_CSV,
                    imported.sources().get(0).sourceId());
            report("csv import: %s, devices=%d", imported.result(), imported.sources().size());

            // 3. The overlap: the same UTC interval, observed by both sources.
            Instant wideFrom = clock.instant().minus(Duration.ofDays(40));
            Instant wideTo = clock.instant().plus(Duration.ofDays(1));
            List<GlucoseReading> nsReadings = records.findReadings(uid, nsSource, wideFrom, wideTo);
            List<GlucoseReading> csvReadings = records.findReadings(uid, csvSource, wideFrom, wideTo);
            List<TreatmentEvent> nsTreatments = records.findTreatments(uid, nsSource, wideFrom, wideTo);
            List<TreatmentEvent> csvTreatments = records.findTreatments(uid, csvSource, wideFrom, wideTo);
            Instant from = max(first(nsReadings), first(csvReadings));
            Instant to = min(last(nsReadings), last(csvReadings));
            if (from == null || to == null || !from.isBefore(to)) {
                report("no overlap between the two sources; gate cannot be evaluated");
                return;
            }
            to = to.plusSeconds(1);
            report("overlap: %.2f h of readings (same UTC interval for both sources; CSV read in the confirmed zone)",
                    Duration.between(from, to).toMinutes() / 60.0);
            report("nightscout device labels in overlap: %d distinct; CSV devices: %d",
                    within(nsReadings, from, to).stream().map(r -> r.provenance() == null ? "-"
                            : String.valueOf(r.provenance().deviceDisplayName())).distinct().count(),
                    imported.sources().size());

            // 4. Per category, countable records only.
            compare("CGM readings",
                    facts(within(csvReadings, from, to).stream().filter(r -> r.countable()
                            && r.measurementType() == MeasurementType.CGM).toList(), GlucoseReading::observedAt,
                            GlucoseReading::valueMgDl),
                    facts(within(nsReadings, from, to).stream().filter(r -> r.countable()
                            && r.measurementType() == MeasurementType.CGM).toList(), GlucoseReading::observedAt,
                            GlucoseReading::valueMgDl),
                    CrossSourceReconciler.Policy.DEFAULT.glucoseTime(),
                    CrossSourceReconciler.Policy.DEFAULT.glucoseValueMgDl());
            compare("carbohydrate entries",
                    facts(within(csvTreatments, from, to).stream().filter(e -> e.countable()
                            && e.carbsGrams() != null).toList(), TreatmentEvent::occurredAt, TreatmentEvent::carbsGrams),
                    facts(within(nsTreatments, from, to).stream().filter(e -> e.countable()
                            && e.carbsGrams() != null).toList(), TreatmentEvent::occurredAt, TreatmentEvent::carbsGrams),
                    CrossSourceReconciler.Policy.DEFAULT.treatmentTime(),
                    CrossSourceReconciler.Policy.DEFAULT.carbsGrams());
            compare("delivered boluses",
                    facts(within(csvTreatments, from, to).stream().filter(e -> e.countable() && e.type().isBolus()
                            && e.insulinMeasure() == InsulinMeasure.DELIVERED && e.insulinUnits() != null).toList(),
                            TreatmentEvent::occurredAt, TreatmentEvent::insulinUnits),
                    facts(within(nsTreatments, from, to).stream().filter(e -> e.countable() && e.type().isBolus()
                            && e.insulinMeasure() == InsulinMeasure.DELIVERED && e.insulinUnits() != null).toList(),
                            TreatmentEvent::occurredAt, TreatmentEvent::insulinUnits),
                    CrossSourceReconciler.Policy.DEFAULT.treatmentTime(),
                    CrossSourceReconciler.Policy.DEFAULT.insulinUnits());
            report("nightscout insulin records in overlap by type/measure: %s", histogram(within(nsTreatments, from,
                    to).stream().filter(e -> e.insulinUnits() != null).toList()));
            report("csv insulin records in overlap by type/measure: %s", histogram(within(csvTreatments, from,
                    to).stream().filter(e -> e.insulinUnits() != null).toList()));

            // 5. What the product's read-time reconciler decides over the same records.
            CrossSourceReconciler reconciler = new CrossSourceReconciler(CrossSourceReconciler.Policy.DEFAULT);
            List<GlucoseReading> allReadings = new ArrayList<>(within(csvReadings, from, to));
            allReadings.addAll(within(nsReadings, from, to));
            report("reconciler, readings: %s", reconciler.reconcileReadings(allReadings).stream()
                    .collect(Collectors.groupingBy(r -> r.glucose().match(), TreeMap::new, Collectors.counting())));
            List<TreatmentEvent> allTreatments = new ArrayList<>(within(csvTreatments, from, to));
            allTreatments.addAll(within(nsTreatments, from, to));
            var reconciled = reconciler.reconcileTreatments(allTreatments);
            report("reconciler, insulin: %s", reconciled.stream().filter(r -> r.insulin() != null)
                    .collect(Collectors.groupingBy(r -> r.insulin().match(), TreeMap::new, Collectors.counting())));
            report("reconciler, carbs: %s", reconciled.stream().filter(r -> r.carbs() != null)
                    .collect(Collectors.groupingBy(r -> r.carbs().match(), TreeMap::new, Collectors.counting())));

            // 6. The analytics never add the sources together.
            ZoneId zoneId = ZoneId.of(zone);
            LocalDate firstDay = from.atZone(zoneId).toLocalDate();
            LocalDate lastDay = to.atZone(zoneId).toLocalDate();
            GlucoseAnalyticsService analytics = new GlucoseAnalyticsService(records, sources,
                    AnalyticsPolicy.DEFAULT, clock);
            AnalyticsResponse auto = analytics.analyze(uid, new GlucoseAnalyticsService.Query(null, firstDay,
                    lastDay, zone, "AUTO"));
            report("analytics AUTO over the overlap days: selected %s, reason %s, excluded sources %d",
                    auto.source().provider(), auto.source().reason(), auto.source().excluded().size());
            assertThat(auto.source().excluded()).isNotEmpty();
            // The default view (newest 30 days, AUTO): one source is chosen; what the other holds must be stated.
            for (String preset : List.of("7", "14", "30")) {
                AnalyticsResponse latest = analytics.analyze(uid, new GlucoseAnalyticsService.Query(
                        Integer.valueOf(preset), null, null, zone, "AUTO"));
                report("analytics AUTO newest %s days: selected %s (%d readings, coverage %.1f%%, partial=%s, %s); "
                                + "excluded %s", preset, latest.source().provider(), latest.metrics().readings(),
                        latest.metrics().coverage().percent(), latest.period().partial(),
                        latest.sufficiency().status(), latest.source().excluded().stream()
                                .map(e -> String.format("%s readings=%d inSelectedGaps=%d afterSelectedEnd=%d",
                                        e.provider(), e.cgmReadings(), e.readingsInSelectedGaps(),
                                        e.readingsAfterSelectedEnd())).toList());
            }
        } finally {
            int remaining = 0;
            for (String collection : COLLECTIONS) {
                for (QueryDocumentSnapshot document : firestore.collection(collection).whereEqualTo("uid", uid).get()
                        .get(60, TimeUnit.SECONDS).getDocuments()) {
                    document.getReference().delete().get(30, TimeUnit.SECONDS);
                }
                remaining += firestore.collection(collection).whereEqualTo("uid", uid).get()
                        .get(60, TimeUnit.SECONDS).size();
            }
            report("cleanup: remaining documents with this test user=%d", remaining);
            firestore.close();
        }
    }

    private static Map<String, Long> histogram(List<TreatmentEvent> events) {
        return events.stream().collect(Collectors.groupingBy(e -> e.type() + "/" + e.insulinMeasure(), TreeMap::new,
                Collectors.counting()));
    }

    private static Instant first(List<GlucoseReading> readings) {
        return readings.stream().filter(r -> r.countable() && r.measurementType() == MeasurementType.CGM)
                .map(GlucoseReading::observedAt).min(Instant::compareTo).orElse(null);
    }

    private static Instant last(List<GlucoseReading> readings) {
        return readings.stream().filter(r -> r.countable() && r.measurementType() == MeasurementType.CGM)
                .map(GlucoseReading::observedAt).max(Instant::compareTo).orElse(null);
    }

    private static Instant max(Instant a, Instant b) {
        return a == null || b == null ? null : a.isAfter(b) ? a : b;
    }

    private static Instant min(Instant a, Instant b) {
        return a == null || b == null ? null : a.isBefore(b) ? a : b;
    }
}
