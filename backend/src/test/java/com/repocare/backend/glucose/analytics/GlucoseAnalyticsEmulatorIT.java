package com.repocare.backend.glucose.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.AnalyticsResponse;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.Query;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * End-to-end analytics over the LOCAL Firestore emulator with synthetic data: CSV-only, Nightscout-only and combined
 * users, and the on-demand latency of a 30-day period. Every test user is deleted afterwards.
 * <pre>
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 ./mvnw test -Dtest=GlucoseAnalyticsEmulatorIT
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
class GlucoseAnalyticsEmulatorIT {

    private static final String ZONE = "Asia/Riyadh";
    private static final ZoneId RIYADH = ZoneId.of(ZONE);
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final LocalDate OCT_31 = LocalDate.of(2026, 10, 31);
    private static final GlucoseSource CSV = new GlucoseSource(GlucoseProvider.CARELINK_CSV, "csv-it");
    private static final String CSV_ONLY = "it-analytics-csv-" + UUID.randomUUID();
    private static final String NS_ONLY = "it-analytics-ns-" + UUID.randomUUID();
    private static final String COMBINED = "it-analytics-both-" + UUID.randomUUID();

    private static AnalyticsEmulatorSupport emulator;

    @BeforeAll
    static void seed() throws Exception {
        emulator = new AnalyticsEmulatorSupport(Clock.fixed(NOW, ZoneOffset.UTC));
        Instant csvStart = OCT_31.atStartOfDay(RIYADH).toInstant();
        // 30 complete local days of CSV history, then 3 recent days of Nightscout.
        for (String uid : List.of(CSV_ONLY, COMBINED)) {
            emulator.ingestion.ingestReadings(uid, CSV, csv(csvStart, 30 * 288), null);
        }
        for (String uid : List.of(NS_ONLY, COMBINED)) {
            List<RawGlucoseRecord> raws = new ArrayList<>();
            Instant start = NOW.minus(Duration.ofDays(3));
            for (int i = 0; i < 3 * 288; i++) {
                raws.add(GlucoseFixtures.reading("ns-" + i, start.plus(Duration.ofMinutes(5L * i)), 140));
            }
            emulator.ingestion.ingestReadings(uid, GlucoseFixtures.NIGHTSCOUT, raws, null);
        }
    }

    @AfterAll
    static void cleanUp() throws Exception {
        if (emulator == null) {
            return;
        }
        try {
            for (String uid : List.of(CSV_ONLY, NS_ONLY, COMBINED)) {
                assertThat(emulator.deleteAll(uid)).isZero();
            }
        } finally {
            emulator.close();
        }
    }

    private static List<RawGlucoseRecord> csv(Instant start, int count) {
        List<RawGlucoseRecord> raws = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Instant at = start.plus(Duration.ofMinutes(5L * i));
            String local = at.atZone(RIYADH).toLocalDateTime().toString().replace('T', ' ');
            // A smooth synthetic curve with a daily low around 03:00 and a high around 15:00.
            double mgDl = 150 + 110 * Math.sin(2 * Math.PI * ((i % 288) - 216) / 288.0);
            raws.add(new RawGlucoseRecord(null, (double) Math.round(mgDl), "mg/dL",
                    SourceTimestamp.ofLocalText(local, ZONE), null, null, MeasurementType.CGM, null));
        }
        return raws;
    }

    private static AnalyticsResponse timed(String uid, Query query, String label) {
        long t0 = System.nanoTime();
        AnalyticsResponse response = emulator.analytics.analyze(uid, query);
        System.out.printf("ANALYTICS %s: %d ms, %d readings%n", label, (System.nanoTime() - t0) / 1_000_000,
                response.metrics().readings());
        return response;
    }

    @Test
    void aCsvOnlyUserGets30RepresentativeDaysAnchoredAtTheirData() {
        timed(CSV_ONLY, new Query(30, null, null, ZONE, null), "warm-up");
        AnalyticsResponse response = timed(CSV_ONLY, new Query(30, null, null, ZONE, null), "csv-only 30 days");

        assertThat(response.period().startDate()).isEqualTo(OCT_31);
        assertThat(response.period().anchor()).isEqualTo("LATEST_DATA");
        assertThat(response.source().kind()).isEqualTo("IMPORT");
        assertThat(response.source().live()).isFalse();
        assertThat(response.metrics().readings()).isEqualTo(30 * 288);
        assertThat(response.metrics().coverage().percent()).isEqualTo(100.0);
        assertThat(response.sufficiency().status()).isEqualTo("REPRESENTATIVE");
        assertThat(response.metrics().gmiPercent()).isNotNull();
        assertThat(response.patterns().status()).isEqualTo("DETECTED");
        assertThat(response.patterns().findings()).extracting(GlucoseAnalyticsDtos.PatternFinding::kind)
                .contains("LOW", "HIGH");
        assertThat(response.comparison().status()).isEqualTo("NO_PRIOR_DATA");

        AnalyticsResponse fourteen = timed(CSV_ONLY, new Query(14, null, null, ZONE, null), "csv-only 14 days");
        assertThat(fourteen.comparison().status()).isEqualTo("COMPARED");
        assertThat(fourteen.comparison().deltas().meanMgDl()).isCloseTo(0.0,
                org.assertj.core.api.Assertions.within(1e-9));
    }

    @Test
    void aNightscoutOnlyUserIsLiveAndThePeriodEndsNow() {
        AnalyticsResponse response = timed(NS_ONLY, new Query(7, null, null, ZONE, null), "nightscout-only 7 days");

        assertThat(response.source().provider()).isEqualTo("NIGHTSCOUT");
        assertThat(response.source().live()).isTrue();
        assertThat(response.period().measureEnd()).isEqualTo(NOW);
        assertThat(response.metrics().readings()).isEqualTo(3 * 288);
        assertThat(response.sufficiency().status()).isEqualTo("DESCRIPTIVE");
        assertThat(response.metrics().gmiPercent()).isNull();
    }

    @Test
    void aCombinedUserNeverHasTheSourcesAddedTogether() {
        AnalyticsResponse auto = timed(COMBINED, new Query(null, OCT_31, OCT_31.plusDays(29), ZONE, null),
                "combined explicit 30 days");
        assertThat(auto.source().provider()).isEqualTo("CARELINK_CSV");
        assertThat(auto.metrics().readings()).isEqualTo(30 * 288);

        AnalyticsResponse latest = timed(COMBINED, new Query(7, null, null, ZONE, null), "combined latest 7 days");
        assertThat(latest.source().reason()).isEqualTo("MULTIPLE_SOURCES_NOT_COMBINED");
        assertThat(latest.source().excluded()).hasSize(1);
        int csv = latest.source().provider().equals("CARELINK_CSV") ? latest.metrics().readings()
                : latest.source().excluded().get(0).cgmReadings();
        int nightscout = latest.source().provider().equals("NIGHTSCOUT") ? latest.metrics().readings()
                : latest.source().excluded().get(0).cgmReadings();
        assertThat(latest.metrics().readings()).isEqualTo(Math.max(csv, nightscout));

        AnalyticsResponse requested = timed(COMBINED, new Query(7, null, null, ZONE, "NIGHTSCOUT"),
                "combined nightscout 7 days");
        assertThat(requested.source().provider()).isEqualTo("NIGHTSCOUT");
        assertThat(requested.metrics().readings()).isEqualTo(3 * 288);
    }
}
