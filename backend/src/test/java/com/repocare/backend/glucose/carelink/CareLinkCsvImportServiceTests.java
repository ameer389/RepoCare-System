package com.repocare.backend.glucose.carelink;

import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.PATIENT_MARKER;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.SERIAL;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.sensor;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.wizard;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.firebase.repository.InMemoryGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.InMemoryGlucoseSourceRepository;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.carelink.CareLinkCsvException.Kind;
import com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.Export;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.ImportResponse;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.QualityFlag;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class CareLinkCsvImportServiceTests {

    private static final String UID = "user-a";
    private static final String OTHER_UID = "user-b";
    private static final String RIYADH = "Asia/Riyadh";
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final LocalDateTime DAY0 = LocalDateTime.of(2026, 10, 1, 0, 0);
    private static final Instant FAR_PAST = Instant.parse("2026-09-01T00:00:00Z");

    private final InMemoryGlucoseRecordRepository records = new InMemoryGlucoseRecordRepository();
    private final InMemoryGlucoseSourceRepository sources = new InMemoryGlucoseSourceRepository();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final GlucoseIngestionService ingestion = new GlucoseIngestionService(
            new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
            new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);
    private final CareLinkCsvImportService service = new CareLinkCsvImportService(CareLinkCsvProperties.defaults(),
            ingestion, records, sources, clock);

    private ImportResponse importCsv(String uid, Export export) {
        return service.importExport(uid, export.bytes(), RIYADH, false);
    }

    private GlucoseSource source(String uid) {
        return CareLinkCsvImportService.source(uid, SERIAL);
    }

    private List<GlucoseReading> readings(String uid) {
        return records.findReadings(uid, source(uid), FAR_PAST, NOW);
    }

    private List<TreatmentEvent> treatments(String uid) {
        return records.findTreatments(uid, source(uid), FAR_PAST, NOW);
    }

    @Test
    void aMonthIsStoredAsOnePseudonymousCareLinkSourceWithoutACheckpoint(CapturedOutput output) {
        ImportResponse response = importCsv(UID, CareLinkCsvFixtures.month(DAY0, 30));

        assertThat(response.result()).isEqualTo("SUCCEEDED");
        assertThat(response.records().get("CGM").accepted()).isEqualTo(30 * 288);
        assertThat(response.records().get("METER").accepted()).isEqualTo(30);
        assertThat(response.records().get("INSULIN").accepted()).isEqualTo(90);
        assertThat(response.records().get("CARBS").accepted()).isEqualTo(90);
        assertThat(response.totals().failed()).isZero();
        assertThat(response.totals().rejected()).isZero();
        assertThat(response.rows().linked()).isEqualTo(90);
        assertThat(response.rows().unsupported()).containsEntry("AGGREGATED_DAILY_INSULIN", 30)
                .containsEntry("BASAL", 30).containsEntry("ALERT", 30);
        assertThat(response.insulinComplete()).isFalse();
        assertThat(response.timeZone()).isEqualTo(RIYADH);
        assertThat(response.observedFrom()).isEqualTo(Instant.parse("2026-09-30T21:00:00Z"));
        assertThat(response.observedTo()).isEqualTo(Instant.parse("2026-10-30T20:55:00Z"));

        assertThat(response.sources()).singleElement().satisfies(source -> {
            assertThat(source.provider()).isEqualTo("CARELINK_CSV");
            assertThat(source.sourceId()).matches("d[0-9a-f]{24}").doesNotContain(SERIAL.toLowerCase());
            assertThat(source.deviceModel()).isEqualTo(CareLinkCsvFixtures.MODEL);
        });
        GlucoseSourceDocument document = sources.find(UID, source(UID)).orElseThrow();
        assertThat(document.state(GlucoseCollection.READINGS).checkpointVersion()).isZero();
        assertThat(document.state(GlucoseCollection.READINGS).watermark()).isNull();
        assertThat(document.state(GlucoseCollection.READINGS).lastSuccessAt()).isEqualTo(NOW);
        assertThat(readings(UID)).allSatisfy(reading -> {
            assertThat(reading.originalTimeZone()).isEqualTo(RIYADH);
            assertThat(reading.sourceRecordId()).isNull();
        });
        // Nothing identifying or clinical is logged.
        assertThat(output.getAll()).doesNotContain(SERIAL).doesNotContain(PATIENT_MARKER);
    }

    @Test
    void importingTheSameExportAgainAddsNothing() {
        Export export = CareLinkCsvFixtures.month(DAY0, 3);
        importCsv(UID, export);
        int stored = readings(UID).size();

        ImportResponse again = importCsv(UID, export);

        assertThat(again.result()).isEqualTo("ALREADY_IMPORTED");
        assertThat(again.totals().accepted()).isZero();
        assertThat(again.totals().duplicate()).isEqualTo(3 * 288 + 3 + 9 + 9);
        assertThat(readings(UID)).hasSize(stored);
    }

    @Test
    void anOverlappingLaterExportAddsOnlyTheNewDays() {
        importCsv(UID, CareLinkCsvFixtures.month(DAY0, 5));

        ImportResponse later = importCsv(UID, CareLinkCsvFixtures.month(DAY0.plusDays(3), 5));

        assertThat(later.records().get("CGM").duplicate()).isEqualTo(2 * 288);
        assertThat(later.records().get("CGM").accepted()).isEqualTo(3 * 288);
        assertThat(readings(UID)).hasSize(8 * 288 + 8);
        assertThat(treatments(UID)).hasSize(8 * 6);
    }

    @Test
    void anEditedValueForTheSameMomentIsAConflictNotASecondReading() {
        LocalDateTime t = DAY0.plusHours(10);
        importCsv(UID, new Export().sensorSection(List.of(sensor(t, 120), sensor(t.plusMinutes(5), 125))));

        ImportResponse edited = importCsv(UID, new Export().sensorSection(List.of(sensor(t, 180),
                sensor(t.plusMinutes(5), 125))));

        assertThat(edited.records().get("CGM").conflicting()).isEqualTo(1);
        assertThat(edited.totals().uncertain()).isEqualTo(1);
        List<GlucoseReading> stored = readings(UID);
        assertThat(stored).hasSize(2);
        assertThat(stored.get(0).valueMgDl()).isEqualTo(120.0);          // the stored value is kept ...
        assertThat(stored.get(0).qualityFlags()).contains(QualityFlag.REVISION_CONFLICT);  // ... but no longer counted
    }

    @Test
    void identicalEntriesInTheSameSecondKeepStableOrdinalsAcrossImports() {
        LocalDateTime t = DAY0.plusHours(12);
        Export export = new Export().pump(List.of(wizard(t, "30", "Delivered"), wizard(t, "30", "Delivered"),
                sensor(t, 100)));

        ImportResponse first = importCsv(UID, export);
        ImportResponse second = importCsv(UID, export);

        assertThat(first.records().get("CARBS").accepted()).isEqualTo(2);
        assertThat(second.records().get("CARBS").duplicate()).isEqualTo(2);
        List<TreatmentEvent> stored = treatments(UID);
        assertThat(stored).hasSize(2);
        // Same second, same content, no source ids: only one counts (canonical duplicate rule).
        assertThat(stored.stream().filter(TreatmentEvent::countable)).hasSize(1);
    }

    @Test
    void eachUserGetsTheirOwnSourceForTheSameDevice() {
        Export export = new Export().sensorSection(List.of(sensor(DAY0, 100)));
        importCsv(UID, export);
        importCsv(OTHER_UID, export);

        assertThat(source(UID)).isNotEqualTo(source(OTHER_UID));
        assertThat(readings(UID)).hasSize(1);
        assertThat(records.findReadings(OTHER_UID, source(UID), FAR_PAST, NOW)).isEmpty();
        assertThat(sources.findAll(OTHER_UID)).extracting(GlucoseSourceDocument::source)
                .containsExactly(source(OTHER_UID));
    }

    @Test
    void nightscoutDataAndCheckpointsAreNotTouched() {
        ingestion.ingestReadings(UID, GlucoseFixtures.NIGHTSCOUT, GlucoseFixtures.fiveMinuteSeries(
                Instant.parse("2026-10-01T00:00:00Z"), 24), null);
        GlucoseSourceDocument before = sources.find(UID, GlucoseFixtures.NIGHTSCOUT).orElseThrow();
        List<GlucoseReading> nightscoutBefore = records.findReadings(UID, GlucoseFixtures.NIGHTSCOUT, FAR_PAST, NOW);

        importCsv(UID, CareLinkCsvFixtures.month(DAY0, 2));

        assertThat(sources.find(UID, GlucoseFixtures.NIGHTSCOUT)).contains(before);
        assertThat(records.findReadings(UID, GlucoseFixtures.NIGHTSCOUT, FAR_PAST, NOW)).isEqualTo(nightscoutBefore);
    }

    @Test
    void aStorageFailureIsReportedAsPartialAndTheSameFileCanBeRetried() {
        Export export = CareLinkCsvFixtures.month(DAY0, 2);
        Instant failing = GlucoseBuckets.start(Instant.parse("2026-10-01T03:00:00Z"));
        records.failingBuckets.add(failing);

        ImportResponse failed = importCsv(UID, export);

        assertThat(failed.result()).isEqualTo("PARTIAL_FAILURE");
        assertThat(failed.totals().failed()).isPositive();
        int missing = failed.totals().failed();

        records.failingBuckets.clear();
        ImportResponse retried = importCsv(UID, export);

        assertThat(retried.result()).isEqualTo("SUCCEEDED");
        assertThat(retried.totals().accepted()).isEqualTo(missing);
        assertThat(readings(UID)).hasSize(2 * 288 + 2);
    }

    @Test
    void theTimeZoneMustBeAConfirmedRegionAndStayTheSameUnlessAChangeIsConfirmed() {
        Export export = new Export().sensorSection(List.of(sensor(DAY0.plusHours(8), 100)));
        for (String zone : new String[] {null, " ", "UTC", "+03:00", "GMT+3", "Etc/GMT-3", "Mars/Olympus",
                "asia/riyadh"}) {
            assertThatThrownBy(() -> service.importExport(UID, export.bytes(), zone, false))
                    .as(String.valueOf(zone)).isInstanceOfSatisfying(CareLinkCsvException.class, e ->
                            assertThat(e.kind()).isIn(Kind.MISSING_TIMEZONE, Kind.INVALID_TIMEZONE));
        }
        importCsv(UID, export);

        assertThatThrownBy(() -> service.importExport(UID, export.bytes(), "Europe/London", false))
                .isInstanceOfSatisfying(CareLinkCsvException.class, e -> {
                    assertThat(e.kind()).isEqualTo(Kind.TIMEZONE_MISMATCH);
                    assertThat(e.previousTimeZone()).isEqualTo(RIYADH);
                });
        assertThat(service.importExport(UID, export.bytes(), "Europe/London", true).result()).isEqualTo("SUCCEEDED");
    }

    @Test
    void aSkippedDaylightSavingTimeIsRejectedNeverShifted() {
        LocalDateTime skipped = LocalDateTime.of(2026, 3, 8, 2, 30);   // does not exist in New York
        ImportResponse response = service.importExport(UID, new Export().sensorSection(List.of(sensor(skipped, 100),
                sensor(skipped.plusHours(2), 110))).bytes(), "America/New_York", false);

        assertThat(response.records().get("CGM").accepted()).isEqualTo(1);
        assertThat(response.records().get("CGM").rejectionReasons()).containsEntry("NONEXISTENT_LOCAL_TIME", 1);
    }

    @Test
    void aSecondImportOfTheSameUserWhileOneRunsIsRefused() {
        Export export = CareLinkCsvFixtures.month(DAY0, 1);
        AtomicReference<Kind> nested = new AtomicReference<>();
        records.beforeWrite = merge -> {
            if (nested.get() == null) {
                try {
                    importCsv(UID, export);
                    nested.set(null);
                } catch (CareLinkCsvException refused) {
                    nested.set(refused.kind());
                }
            }
        };

        importCsv(UID, export);

        assertThat(nested.get()).isEqualTo(Kind.IMPORT_IN_PROGRESS);
        records.beforeWrite = merge -> { };
        assertThat(importCsv(UID, export).result()).isEqualTo("ALREADY_IMPORTED");   // the guard was released
    }

    @Test
    void nothingIsStoredWhenTheFileIsRefused() {
        assertThatThrownBy(() -> importCsv(UID, new Export().pump(List.of(
                CareLinkCsvFixtures.row(DAY0, "New Device Time", "2026/10/01 01:00:00"), sensor(DAY0, 100)))))
                .isInstanceOf(CareLinkCsvException.class);

        assertThat(sources.findAll(UID)).isEmpty();
        assertThat(records.writes).isZero();
    }

    @Test
    void theSourceIdIsStableAndScopedToTheUser() {
        assertThat(CareLinkCsvImportService.source(UID, SERIAL)).isEqualTo(CareLinkCsvImportService.source(UID,
                SERIAL));
        assertThat(CareLinkCsvImportService.source(UID, SERIAL).provider()).isEqualTo(GlucoseProvider.CARELINK_CSV);
        assertThat(CareLinkCsvImportService.source(UID, SERIAL)).isNotEqualTo(CareLinkCsvImportService.source(UID,
                CareLinkCsvFixtures.OTHER_SERIAL));
    }
}
