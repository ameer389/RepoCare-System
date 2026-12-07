package com.repocare.backend.glucose.carelink;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.ImportResponse;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.HistoryResponse;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.SourceSummary;
import com.repocare.backend.glucose.ingest.IngestionReport;
import com.repocare.backend.glucose.ingest.IngestionStatus;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * CareLink CSV import against the LOCAL Firestore emulator with SYNTHETIC exports: real transactions, real bucket
 * documents, re-import, and an import running at the same time as a Nightscout ingestion. Skipped unless
 * {@code FIRESTORE_EMULATOR_HOST} is set; outside {@code mvn test} by name. Every document written is deleted after
 * each test.
 * <pre>
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 ./mvnw test -Dtest=CareLinkCsvEmulatorIT
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "FIRESTORE_EMULATOR_HOST", matches = ".+")
class CareLinkCsvEmulatorIT {

    private static final String ZONE = "Asia/Riyadh";
    private static CareLinkEmulatorSupport emulator;

    private final String uid = "it-carelink-" + UUID.randomUUID();

    @BeforeAll
    static void connect() throws Exception {
        emulator = new CareLinkEmulatorSupport();
    }

    @AfterAll
    static void close() throws Exception {
        if (emulator != null) {
            emulator.close();
        }
    }

    @AfterEach
    void cleanUp() throws Exception {
        emulator.deleteAll(uid);
        assertThat(emulator.remaining(uid)).isZero();
    }

    private static void report(String format, Object... args) {
        System.out.println("CSV-IT " + String.format(format, args));
    }

    @Test
    void aSyntheticThirtyDayExportImportsOnceAndReImportsAsDuplicates() throws Exception {
        LocalDate firstDay = LocalDate.now(ZoneId.of(ZONE)).minusDays(31);
        CareLinkCsvFixtures.Export export = CareLinkCsvFixtures.month(firstDay.atStartOfDay(), 30);
        byte[] bytes = export.bytesWithBom();
        report("synthetic file: %d bytes, %d lines", bytes.length,
                new String(bytes, StandardCharsets.UTF_8).split("\r\n").length);

        long t0 = System.nanoTime();
        ImportResponse first = emulator.importer.importExport(uid, bytes, ZONE, false);
        long firstMs = (System.nanoTime() - t0) / 1_000_000;
        report("first import: result=%s in %d ms, totals=%s", first.result(), firstMs, first.totals());

        t0 = System.nanoTime();
        ImportResponse second = emulator.importer.importExport(uid, bytes, ZONE, false);
        long secondMs = (System.nanoTime() - t0) / 1_000_000;
        report("re-import: result=%s in %d ms, totals=%s", second.result(), secondMs, second.totals());

        assertThat(first.result()).isEqualTo("SUCCEEDED");
        assertThat(first.records().get("CGM").accepted()).isEqualTo(30 * 288);
        assertThat(first.records().get("INSULIN").accepted()).isEqualTo(90);
        assertThat(first.records().get("CARBS").accepted()).isEqualTo(90);
        assertThat(first.records().get("METER").accepted()).isEqualTo(30);
        assertThat(first.totals().failed()).isZero();
        assertThat(second.result()).isEqualTo("ALREADY_IMPORTED");
        assertThat(second.totals().accepted()).isZero();
        assertThat(second.totals().duplicate()).isEqualTo(first.totals().accepted());

        Instant from = first.observedFrom();
        t0 = System.nanoTime();
        HistoryResponse history = emulator.history.history(uid, from, from.plus(Duration.ofDays(31)));
        report("history read (31 days): %d CGM, %d meter, %d treatments in %d ms", history.readings().size(),
                history.meterReadings().size(), history.treatments().size(), (System.nanoTime() - t0) / 1_000_000);
        assertThat(history.readings()).hasSize(30 * 288);
        assertThat(history.meterReadings()).hasSize(30);
        assertThat(history.treatments()).hasSize(180);
        SourceSummary source = emulator.history.sources(uid).sources().get(0);
        assertThat(source.kind()).isEqualTo("IMPORT");
        assertThat(source.timeZone()).isEqualTo(ZONE);
        assertThat(source.readings().lastRun().status()).isEqualTo("SUCCEEDED");
    }

    @Test
    void anImportAndANightscoutIngestionOfTheSameUserCanRunAtTheSameTime() throws Exception {
        LocalDate firstDay = LocalDate.now(ZoneId.of(ZONE)).minusDays(10);
        byte[] bytes = CareLinkCsvFixtures.month(firstDay.atStartOfDay(), 7).bytes();
        Instant nightscoutStart = firstDay.atStartOfDay(ZoneId.of(ZONE)).toInstant();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<ImportResponse> csv = pool.submit(() -> emulator.importer.importExport(uid, bytes, ZONE, false));
            Future<IngestionReport> nightscout = pool.submit(() -> emulator.ingestion.ingestReadings(uid,
                    GlucoseFixtures.NIGHTSCOUT, GlucoseFixtures.fiveMinuteSeries(nightscoutStart, 7 * 288), null));

            ImportResponse imported = csv.get(10, TimeUnit.MINUTES);
            IngestionReport synced = nightscout.get(10, TimeUnit.MINUTES);
            report("parallel: csv=%s (%d accepted), nightscout=%s (%d accepted)", imported.result(),
                    imported.totals().accepted(), synced.status(), synced.summary().accepted());

            assertThat(imported.result()).isEqualTo("SUCCEEDED");
            assertThat(imported.records().get("CGM").accepted()).isEqualTo(7 * 288);
            assertThat(synced.status()).isEqualTo(IngestionStatus.SUCCEEDED);
            assertThat(synced.summary().accepted()).isEqualTo(7 * 288);
            assertThat(emulator.history.sources(uid).sources()).extracting(SourceSummary::provider)
                    .containsExactlyInAnyOrder("NIGHTSCOUT", "CARELINK_CSV");
        } finally {
            pool.shutdownNow();
        }
    }
}
