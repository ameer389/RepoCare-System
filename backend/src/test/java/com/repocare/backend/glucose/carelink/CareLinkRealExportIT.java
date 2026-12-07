package com.repocare.backend.glucose.carelink;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.ImportResponse;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.RecordCounts;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.HistoryResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.model.TreatmentType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * OPT-IN validation with the owner's own CareLink export, read from a local path, stored ONLY in the local Firestore
 * emulator and deleted at the end. It prints aggregate counts only: no names, serial numbers, timestamps or values.
 * The file never enters the repository. Requires all of:
 * <pre>
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:8085
 *   CARELINK_REAL_EXPORT=&lt;absolute path of the .csv&gt;
 *   CARELINK_REAL_TIMEZONE=&lt;IANA zone confirmed by the owner, e.g. Asia/Riyadh&gt;
 *   CARELINK_REAL_EXPECTED=&lt;optional: private JSON of independently computed totals, outside the repository&gt;
 *   ./mvnw test -Dtest=CareLinkRealExportIT
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CARELINK_REAL_EXPORT", matches = ".+")
@EnabledIfEnvironmentVariable(named = "CARELINK_REAL_TIMEZONE", matches = ".+")
class CareLinkRealExportIT {

    private static void report(String format, Object... args) {
        System.out.println("REAL " + String.format(format, args));
    }

    private static String counts(RecordCounts c) {
        return String.format("received=%d accepted=%d updated=%d duplicate=%d conflicting=%d rejected=%d failed=%d "
                        + "reasons=%s", c.received(), c.accepted(), c.updated(), c.duplicate(), c.conflicting(),
                c.rejected(), c.failed(), c.rejectionReasons());
    }

    /**
     * Compares the stored treatments with totals computed INDEPENDENTLY from the file (a separate script writes them to
     * a private JSON file outside the repository). Prints match results only, never the amounts.
     */
    private static void compareAmounts(CareLinkEmulatorSupport emulator, String uid, ImportResponse first,
            Path expectedFile) throws Exception {
        Map<?, ?> expected = new ObjectMapper().readValue(expectedFile.toFile(), Map.class);
        GlucoseSource source = new GlucoseSource(GlucoseProvider.CARELINK_CSV, first.sources().get(0).sourceId());
        List<TreatmentEvent> stored = emulator.records.findTreatments(uid, source,
                first.observedFrom().minus(Duration.ofDays(2)), first.observedTo().plus(Duration.ofDays(2)));
        List<TreatmentEvent> boluses = stored.stream().filter(e -> e.type() == TreatmentType.BOLUS).toList();
        List<TreatmentEvent> carbs = stored.stream().filter(e -> e.type() == TreatmentType.CARBOHYDRATE).toList();
        BigDecimal insulin = sum(boluses.stream().map(TreatmentEvent::insulinUnits).toList());
        BigDecimal programmed = sum(boluses.stream().map(TreatmentEvent::programmedInsulinUnits).toList());
        BigDecimal grams = sum(carbs.stream().map(TreatmentEvent::carbsGrams).toList());
        boolean countMatches = boluses.size() == ((Number) expected.get("deliveredCount")).intValue();
        boolean insulinMatches = insulin.compareTo(new BigDecimal((String) expected.get("deliveredSum"))) == 0;
        boolean programmedMatches = programmed.compareTo(new BigDecimal((String) expected.get("programmedSum"))) == 0;
        boolean onlyDelivered = boluses.stream().allMatch(e -> e.insulinMeasure() == InsulinMeasure.DELIVERED
                && e.carbsGrams() == null);
        boolean carbCountMatches = carbs.size() == ((Number) expected.get("carbCount")).intValue();
        boolean carbsMatch = grams.compareTo(new BigDecimal((String) expected.get("carbSum"))) == 0;
        boolean carbsHaveNoInsulin = carbs.stream().allMatch(e -> e.insulinUnits() == null);
        boolean onlyTheseTypes = stored.size() == boluses.size() + carbs.size();
        boolean allCountable = stored.stream().allMatch(TreatmentEvent::countable);
        report("amounts: bolus count matches=%s, delivered insulin total matches=%s, programmed total matches=%s, "
                + "every bolus DELIVERED without carbs=%s", countMatches, insulinMatches, programmedMatches,
                onlyDelivered);
        report("amounts: carb entry count matches=%s, carb total matches=%s, carb entries without insulin=%s, "
                + "no other treatment types=%s, all countable=%s", carbCountMatches, carbsMatch, carbsHaveNoInsulin,
                onlyTheseTypes, allCountable);
        assertThat(List.of(countMatches, insulinMatches, programmedMatches, onlyDelivered, carbCountMatches,
                carbsMatch, carbsHaveNoInsulin, onlyTheseTypes, allCountable)).containsOnly(true);
    }

    private static BigDecimal sum(List<Double> values) {
        BigDecimal total = BigDecimal.ZERO;
        for (Double value : values) {
            if (value != null) {
                total = total.add(BigDecimal.valueOf(value));
            }
        }
        return total.setScale(4, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    @Test
    void theOwnersExportImportsCompletelyAndIdempotently() throws Exception {
        CareLinkEmulatorSupport emulator = new CareLinkEmulatorSupport();
        String uid = "it-real-export-" + UUID.randomUUID();
        try {
            byte[] bytes = Files.readAllBytes(Path.of(System.getenv("CARELINK_REAL_EXPORT")));
            String zone = System.getenv("CARELINK_REAL_TIMEZONE");
            report("file size: %d KB", bytes.length / 1024);

            long t0 = System.nanoTime();
            ImportResponse first = emulator.importer.importExport(uid, bytes, zone, false);
            long firstMs = (System.nanoTime() - t0) / 1_000_000;
            report("first import: result=%s in %d ms, devices=%d, zone=%s", first.result(), firstMs,
                    first.sources().size(), first.timeZone());
            report("  totals: %s", first.totals());
            for (Map.Entry<String, RecordCounts> kind : first.records().entrySet()) {
                report("  %-7s %s", kind.getKey(), counts(kind.getValue()));
            }
            report("  rows: total=%d imported=%d linked=%d", first.rows().total(), first.rows().imported(),
                    first.rows().linked());
            report("  rows unsupported: %s", first.rows().unsupported());
            report("  rows uncertain:   %s", first.rows().uncertain());
            report("  rows rejected:    %s", first.rows().rejected());
            report("  warnings: %s", first.warnings());
            report("  CGM observation span: %.1f days", first.observedFrom() == null ? 0.0
                    : Duration.between(first.observedFrom(), first.observedTo()).toMinutes() / 1440.0);

            t0 = System.nanoTime();
            ImportResponse second = emulator.importer.importExport(uid, bytes, zone, false);
            report("re-import: result=%s in %d ms, accepted=%d duplicate=%d failed=%d", second.result(),
                    (System.nanoTime() - t0) / 1_000_000, second.totals().accepted(), second.totals().duplicate(),
                    second.totals().failed());

            HistoryResponse lastDay = emulator.history.history(uid, first.observedTo().minus(Duration.ofHours(24)),
                    first.observedTo().plusSeconds(1));
            report("history, last 24 h of data: CGM=%d meter=%d treatments=%d uncertain=%s",
                    lastDay.readings().size(), lastDay.meterReadings().size(), lastDay.treatments().size(),
                    lastDay.uncertain());

            int accounted = first.rows().imported() + first.rows().linked()
                    + first.rows().unsupported().values().stream().mapToInt(Integer::intValue).sum()
                    + first.rows().uncertain().values().stream().mapToInt(Integer::intValue).sum()
                    + first.rows().rejected().values().stream().mapToInt(Integer::intValue).sum();
            report("every row accounted for: %s (%d of %d)", accounted == first.rows().total(), accounted,
                    first.rows().total());

            String expectedFile = System.getenv("CARELINK_REAL_EXPECTED");
            if (expectedFile != null && !expectedFile.isBlank()) {
                compareAmounts(emulator, uid, first, Path.of(expectedFile));
            }

            assertThat(first.result()).isEqualTo("SUCCEEDED");
            assertThat(first.totals().failed()).isZero();
            assertThat(accounted).isEqualTo(first.rows().total());
            assertThat(second.result()).isEqualTo("ALREADY_IMPORTED");
            assertThat(second.totals().accepted()).isZero();
        } finally {
            int deleted = emulator.deleteAll(uid);
            int remaining = emulator.remaining(uid);
            report("cleanup: %d emulator documents deleted, %d remaining", deleted, remaining);
            emulator.close();
        }
    }
}
