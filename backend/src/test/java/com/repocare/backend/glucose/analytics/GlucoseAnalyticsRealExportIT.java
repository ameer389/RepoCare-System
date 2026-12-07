package com.repocare.backend.glucose.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.AnalyticsResponse;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Day;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.PatternFinding;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.Query;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * OPT-IN validation of the analytics with the owner's own CareLink export, stored ONLY in the local Firestore emulator
 * and deleted at the end. The backend result is compared with values computed INDEPENDENTLY from the file by a
 * separate script (a private JSON outside the repository). Output goes to the local console only. Requires:
 * <pre>
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:8085
 *   CARELINK_REAL_EXPORT=&lt;absolute path of the .csv&gt;
 *   CARELINK_REAL_TIMEZONE=&lt;IANA zone confirmed by the owner&gt;
 *   CARELINK_REAL_PERIOD=&lt;first local date&gt;/&lt;last local date&gt;
 *   CARELINK_REAL_ANALYTICS_EXPECTED=&lt;private JSON of independently computed values&gt;
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CARELINK_REAL_EXPORT", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CARELINK_REAL_TIMEZONE", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CARELINK_REAL_PERIOD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CARELINK_REAL_ANALYTICS_EXPECTED", matches = ".+")
class GlucoseAnalyticsRealExportIT {

    private static final double TOLERANCE = 1e-9;
    private final List<String> mismatches = new ArrayList<>();

    private static void report(String format, Object... args) {
        System.out.println("REAL " + String.format(format, args));
    }

    private void same(String name, double actual, double expected) {
        if (Math.abs(actual - expected) > TOLERANCE * Math.max(1, Math.abs(expected))) {
            mismatches.add(name);
        }
    }

    @Test
    void analyticsOfTheOwnersExportMatchTheIndependentComputation() throws Exception {
        AnalyticsEmulatorSupport emulator = new AnalyticsEmulatorSupport(Clock.systemUTC());
        String uid = "it-real-analytics-" + UUID.randomUUID();
        try {
            String zone = System.getenv("CARELINK_REAL_TIMEZONE");
            String[] period = System.getenv("CARELINK_REAL_PERIOD").split("/");
            Map<?, ?> expected = new ObjectMapper().readValue(
                    Path.of(System.getenv("CARELINK_REAL_ANALYTICS_EXPECTED")).toFile(), Map.class);
            emulator.importer.importExport(uid, Files.readAllBytes(Path.of(System.getenv("CARELINK_REAL_EXPORT"))),
                    zone, false);

            Query query = new Query(null, LocalDate.parse(period[0]), LocalDate.parse(period[1]), zone,
                    "CARELINK_CSV");
            emulator.analytics.analyze(uid, query); // warm-up
            long t0 = System.nanoTime();
            AnalyticsResponse response = emulator.analytics.analyze(uid, query);
            long ms = (System.nanoTime() - t0) / 1_000_000;

            var m = response.metrics();
            if (m.readings() != ((Number) expected.get("readings")).intValue()) {
                mismatches.add("readings");
            }
            same("mean", m.meanMgDl(), ((Number) expected.get("mean")).doubleValue());
            same("sd", m.sdMgDl(), ((Number) expected.get("sd")).doubleValue());
            same("cv", m.cvPercent(), ((Number) expected.get("cv")).doubleValue());
            same("gmi", m.gmiPercent() == null ? Double.NaN : m.gmiPercent(),
                    ((Number) expected.get("gmi")).doubleValue());
            List<?> counts = (List<?>) expected.get("bandCounts");
            List<?> time = (List<?>) expected.get("timePercent");
            for (int i = 0; i < 5; i++) {
                if (m.ranges().get(i).readings() != ((Number) counts.get(i)).intValue()) {
                    mismatches.add("bandCount" + i);
                }
                same("timePercent" + i, m.ranges().get(i).timePercent(), ((Number) time.get(i)).doubleValue());
            }
            if (m.coverage().expectedSlots() != ((Number) expected.get("expectedSlots")).intValue()) {
                mismatches.add("expectedSlots");
            }
            if (m.coverage().filledSlots() != ((Number) expected.get("filledSlots")).intValue()) {
                mismatches.add("filledSlots");
            }
            if (m.coverage().gapCount() != ((Number) expected.get("gapCount")).intValue()) {
                mismatches.add("gapCount");
            }
            same("gapMinutes", m.coverage().gapMinutes(), ((Number) expected.get("gapMinutes")).doubleValue());
            Map<?, ?> daily = (Map<?, ?>) expected.get("daily");
            int daysMatched = 0;
            for (Day day : response.days()) {
                List<?> values = (List<?>) daily.get(day.date().toString());
                boolean match = values == null ? day.readings() == 0
                        : day.readings() == ((Number) values.get(0)).intValue()
                                && Math.abs(day.meanMgDl() - ((Number) values.get(1)).doubleValue()) < TOLERANCE;
                if (match) {
                    daysMatched++;
                } else {
                    mismatches.add("day " + day.date());
                }
            }

            // Aggregates only, for the owner's private comparison with the official report.
            report("computed in %d ms; readings=%d; period %s..%s partial=%s", ms, m.readings(),
                    response.period().startDate(), response.period().endDate(), response.period().partial());
            report("mean=%.3f SD=%.3f CV=%.3f%% GMI=%s; sufficiency=%s %s", m.meanMgDl(), m.sdMgDl(),
                    m.cvPercent(), m.gmiPercent() == null ? "suppressed" : String.format("%.3f%%", m.gmiPercent()),
                    response.sufficiency().status(), response.sufficiency().reasons());
            report("ranges sample%%: %s", m.ranges().stream().map(r -> String.format("%.3f", r.samplePercent()))
                    .toList());
            report("ranges time%%:   %s", m.ranges().stream().map(r -> String.format("%.3f", r.timePercent()))
                    .toList());
            report("coverage %.3f%% (%d/%d slots), gaps=%d totalling %.1f min; cadence %ds regular=%s",
                    m.coverage().percent(), m.coverage().filledSlots(), m.coverage().expectedSlots(),
                    m.coverage().gapCount(), m.coverage().gapMinutes(), m.cadence().seconds(), m.cadence().regular());
            report("days matched %d/%d; statuses %s", daysMatched, response.days().size(), response.days().stream()
                    .collect(java.util.stream.Collectors.groupingBy(Day::status, java.util.stream.Collectors.counting())));
            report("patterns %s (%d/%d blocks with evidence; low episodes=%d, high episodes=%d)",
                    response.patterns().status(), response.patterns().blocksWithEvidence(),
                    response.patterns().blocks(), response.patterns().lowEpisodes(),
                    response.patterns().highEpisodes());
            for (PatternFinding f : response.patterns().findings()) {
                report("  %s %02d:00-%02d:00 on %d/%d eligible days (%d episodes, median %.0f min)", f.kind(),
                        f.blockStartHour(), f.blockEndHour(), f.affectedDays(), f.eligibleDays(), f.episodes(),
                        f.medianEpisodeMinutes());
            }
            report("comparison %s; treatments: %s", response.comparison().status(), response.treatments().combined());
            report("mismatches vs independent computation: %s", mismatches);
            assertThat(mismatches).isEmpty();
        } finally {
            int remaining = emulator.deleteAll(uid);
            report("cleanup: remaining documents=%d", remaining);
            emulator.close();
            assertThat(remaining).isZero();
        }
    }
}
