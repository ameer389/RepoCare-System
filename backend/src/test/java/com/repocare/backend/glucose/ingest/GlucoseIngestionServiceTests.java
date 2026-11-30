package com.repocare.backend.glucose.ingest;

import static com.repocare.backend.glucose.GlucoseFixtures.CSV;
import static com.repocare.backend.glucose.GlucoseFixtures.NIGHTSCOUT;
import static com.repocare.backend.glucose.GlucoseFixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.firebase.repository.InMemoryGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.InMemoryGlucoseSourceRepository;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.QualityFlag;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import java.util.stream.IntStream;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import com.repocare.backend.glucose.normalize.RejectionReason;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class GlucoseIngestionServiceTests {

    private static final String UID = "user-a";
    private static final String OTHER_UID = "user-b";
    /** 30 days ending just before NOW. */
    private static final Instant START = NOW.minus(Duration.ofDays(30));
    private static final int THIRTY_DAYS_OF_FIVE_MINUTES = 30 * 24 * 12;

    private final InMemoryGlucoseRecordRepository records = new InMemoryGlucoseRecordRepository();
    private final InMemoryGlucoseSourceRepository sources = new InMemoryGlucoseSourceRepository();
    private final GlucoseIngestionService service = new GlucoseIngestionService(
            new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
            new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private List<GlucoseReading> storedReadings(String uid, Instant from, Instant to) {
        return records.findReadings(uid, NIGHTSCOUT, from, to);
    }

    @Nested
    class ThirtyDayDataset {

        private final List<RawGlucoseRecord> month = GlucoseFixtures.fiveMinuteSeries(START,
                THIRTY_DAYS_OF_FIVE_MINUTES);

        @Test
        void eightThousandSixHundredFortyReadingsAreStoredInOneHundredTwentyBuckets() {
            IngestionReport report = service.ingestReadings(UID, NIGHTSCOUT, month, null);

            assertThat(month).hasSize(8_640);
            assertThat(report.status()).isEqualTo(IngestionStatus.SUCCEEDED);
            assertThat(report.summary().accepted()).isEqualTo(8_640);
            assertThat(report.summary().rejected()).isZero();
            assertThat(records.readingDocuments).hasSize(120);
            assertThat(report.summary().coverageFrom()).isEqualTo(START);
            assertThat(report.summary().coverageTo()).isEqualTo(START.plus(Duration.ofMinutes(5L * 8_639)));
        }

        @Test
        void reIngestingTheWholeMonthIsANoOp() {
            service.ingestReadings(UID, NIGHTSCOUT, month, null);
            int writesAfterFirst = records.writes;

            IngestionReport again = service.ingestReadings(UID, NIGHTSCOUT, month, null);

            assertThat(again.summary().duplicate()).isEqualTo(8_640);
            assertThat(again.summary().accepted()).isZero();
            assertThat(records.writes).isEqualTo(writesAfterFirst);
        }

        @Test
        void theMonthReadsBackChronologicallyWithBoundedDocumentReads() {
            List<RawGlucoseRecord> shuffled = new ArrayList<>(month);
            Collections.shuffle(shuffled, new java.util.Random(7));
            service.ingestReadings(UID, NIGHTSCOUT, shuffled, null);

            records.documentReads = 0;
            List<GlucoseReading> all = storedReadings(UID, START, NOW);
            assertThat(all).hasSize(8_640);
            assertThat(all).isSortedAccordingTo(java.util.Comparator.comparing(GlucoseReading::observedAt));
            assertThat(records.documentReads).isEqualTo(120);   // 30 days = exactly 120 six-hour buckets, by ID

            List<GlucoseReading> oneDay = storedReadings(UID, START.plus(Duration.ofDays(10)),
                    START.plus(Duration.ofDays(11)));
            assertThat(oneDay).hasSize(288);
            assertThat(oneDay.get(0).observedAt()).isEqualTo(START.plus(Duration.ofDays(10)));
        }

        @Test
        void readsLongerThanNinetyTwoDaysAreRefused() {
            assertThatThrownBy(() -> storedReadings(UID, NOW.minus(Duration.ofDays(93)), NOW))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storedReadings(UID, NOW, NOW)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class OverlapAndOrder {

        @Test
        void overlappingWindowsAddOnlyTheNewReadings() {
            List<RawGlucoseRecord> day = GlucoseFixtures.fiveMinuteSeries(START, 288);
            service.ingestReadings(UID, NIGHTSCOUT, day.subList(0, 200), null);

            IngestionReport overlap = service.ingestReadings(UID, NIGHTSCOUT, day.subList(150, 288), null);

            assertThat(overlap.summary().duplicate()).isEqualTo(50);
            assertThat(overlap.summary().accepted()).isEqualTo(88);
            assertThat(storedReadings(UID, START, START.plus(Duration.ofDays(1)))).hasSize(288);
        }

        @Test
        void revisionsAreAppliedInModificationOrderWhateverOrderTheyArriveIn() {
            Instant at = START.plus(Duration.ofHours(1));
            RawGlucoseRecord v1 = GlucoseFixtures.reading("r", at, 100, Instant.parse("2026-11-01T01:00:00Z"));
            RawGlucoseRecord v2 = GlucoseFixtures.reading("r", at, 104, Instant.parse("2026-11-01T01:05:00Z"));

            IngestionReport newerFirst = service.ingestReadings(UID, NIGHTSCOUT, List.of(v2), null);
            IngestionReport olderLater = service.ingestReadings(UID, NIGHTSCOUT, List.of(v1), null);

            assertThat(newerFirst.records().get(0).outcome()).isEqualTo(RecordOutcome.ACCEPTED);
            assertThat(olderLater.records().get(0).outcome()).isEqualTo(RecordOutcome.STALE);
            assertThat(storedReadings(UID, START, NOW)).singleElement()
                    .satisfies(reading -> assertThat(reading.valueMgDl()).isEqualTo(104.0));
        }

    }

    @Nested
    class CrossWindowRevisions {

        /** 17:58, two minutes before a bucket boundary; the revision moves the reading to 18:02 (next bucket). */
        private final Instant before = START.plus(Duration.ofHours(5)).plus(Duration.ofMinutes(58));
        private final Instant after = before.plusSeconds(240);
        private final Instant v1 = Instant.parse("2026-11-01T01:00:00Z");
        private final Instant v2 = Instant.parse("2026-11-01T01:05:00Z");
        private final Instant oldWindow = GlucoseBuckets.start(before);
        private final Instant newWindow = GlucoseBuckets.start(after);

        private void moveOnce() {
            service.ingestReadings(UID, NIGHTSCOUT, List.of(GlucoseFixtures.reading("r", before, 100, v1)), null);
            service.ingestReadings(UID, NIGHTSCOUT, List.of(GlucoseFixtures.reading("r", after, 104, v2)), null);
        }

        private List<GlucoseReading> window(Instant start) {
            return storedReadings(UID, start, start.plus(GlucoseBuckets.SIZE));
        }

        @Test
        void theOldWindowAloneShowsOnlyHistoryNeverAnActiveOutdatedReading() {
            moveOnce();

            assertThat(window(oldWindow)).singleElement().satisfies(history -> {
                assertThat(history.valueMgDl()).isEqualTo(100.0);
                assertThat(history.sourceModifiedAt()).isEqualTo(v1);
                assertThat(history.qualityFlags()).contains(QualityFlag.SUPERSEDED_BY_REVISION);
                assertThat(history.countable()).isFalse();
            });
        }

        @Test
        void theNewWindowAloneShowsTheActiveRevision() {
            moveOnce();

            assertThat(window(newWindow)).singleElement().satisfies(active -> {
                assertThat(active.valueMgDl()).isEqualTo(104.0);
                assertThat(active.observedAt()).isEqualTo(after);
                assertThat(active.countable()).isTrue();
            });
        }

        @Test
        void aCombinedWindowShowsTheRecordOnceAsTheActiveRevision() {
            moveOnce();

            assertThat(storedReadings(UID, oldWindow, newWindow.plus(GlucoseBuckets.SIZE))).singleElement()
                    .satisfies(active -> {
                        assertThat(active.observedAt()).isEqualTo(after);
                        assertThat(active.countable()).isTrue();
                    });
        }

        @Test
        void lateOldRevisionsAndReplaysAfterAMoveChangeNothing() {
            moveOnce();
            int writes = records.writes;

            IngestionReport late = service.ingestReadings(UID, NIGHTSCOUT,
                    List.of(GlucoseFixtures.reading("r", before, 100, v1)), null);
            IngestionReport replay = service.ingestReadings(UID, NIGHTSCOUT,
                    List.of(GlucoseFixtures.reading("r", after, 104, v2)), null);

            assertThat(late.records().get(0).outcome()).isEqualTo(RecordOutcome.STALE);
            assertThat(replay.records().get(0).outcome()).isEqualTo(RecordOutcome.DUPLICATE);
            assertThat(records.writes).isEqualTo(writes);
            assertThat(window(oldWindow)).noneMatch(GlucoseReading::countable);
        }

        @Test
        void aRecordMovedAcrossDaysAndBackHasExactlyOneActiveCopy() {
            Instant farAway = before.plus(Duration.ofDays(20));
            service.ingestReadings(UID, NIGHTSCOUT, List.of(GlucoseFixtures.reading("r", before, 100, v1)), null);
            service.ingestReadings(UID, NIGHTSCOUT, List.of(GlucoseFixtures.reading("r", farAway, 104, v2)), null);
            service.ingestReadings(UID, NIGHTSCOUT, List.of(GlucoseFixtures.reading("r", after, 106,
                    v2.plusSeconds(60))), null);

            assertThat(storedReadings(UID, START, NOW)).singleElement()
                    .satisfies(r -> assertThat(r.valueMgDl()).isEqualTo(106.0));
            assertThat(window(GlucoseBuckets.start(farAway))).singleElement()
                    .satisfies(r -> assertThat(r.countable()).isFalse());
            assertThat(window(oldWindow)).singleElement().satisfies(r -> assertThat(r.countable()).isFalse());
            assertThat(window(newWindow)).singleElement().satisfies(r -> assertThat(r.countable()).isTrue());
        }

        @Test
        void treatmentsThatMoveAreHandledTheSameWay() {
            service.ingestTreatments(UID, NIGHTSCOUT, List.of(GlucoseFixtures.bolus("t", before, 2.0, v1)), null);
            service.ingestTreatments(UID, NIGHTSCOUT, List.of(GlucoseFixtures.bolus("t", after, 2.0, v2)), null);

            assertThat(records.findTreatments(UID, NIGHTSCOUT, oldWindow, oldWindow.plus(GlucoseBuckets.SIZE)))
                    .singleElement().satisfies(r -> assertThat(r.countable()).isFalse());
            assertThat(records.findTreatments(UID, NIGHTSCOUT, oldWindow, newWindow.plus(GlucoseBuckets.SIZE)))
                    .singleElement().satisfies(r -> {
                        assertThat(r.occurredAt()).isEqualTo(after);
                        assertThat(r.countable()).isTrue();
                    });
        }
    }

    @Nested
    class DenseBuckets {

        private final Instant bucket = GlucoseBuckets.start(START.plus(Duration.ofDays(4)));

        @Test
        void theRecordCountCapRejectsTheOverflowExplicitly() {
            List<RawTreatmentRecord> dense = new ArrayList<>();
            for (int i = 0; i < 1_001; i++) {
                dense.add(GlucoseFixtures.carbs("c-" + i, bucket.plusSeconds(10L * i), 1));
            }

            IngestionReport report = service.ingestTreatments(UID, NIGHTSCOUT, dense, null);

            assertThat(report.summary().accepted()).isEqualTo(1_000);
            assertThat(report.summary().rejectionReasons()).containsEntry("BUCKET_CAPACITY", 1);
            assertThat(records.findTreatments(UID, NIGHTSCOUT, bucket, bucket.plus(GlucoseBuckets.SIZE)))
                    .hasSize(1_000);
        }

        @Test
        void largeRecordsAreStoppedByTheByteBudgetAndTheDocumentStaysUnderTheLimit() {
            List<ClassificationEvidence> evidence = IntStream.range(0, 16)
                    .mapToObj(i -> new ClassificationEvidence("f".repeat(120) + i, "v".repeat(128))).toList();
            DataProvenance provenance = new DataProvenance("p".repeat(128), "d".repeat(128), "m".repeat(128));
            List<RawTreatmentRecord> dense = new ArrayList<>();
            for (int i = 0; i < 1_000; i++) {
                dense.add(new RawTreatmentRecord("i".repeat(100) + i, TreatmentType.BOLUS, "L".repeat(64),
                        SourceTimestamp.ofEpochMillis(bucket.plusSeconds(20L * i).toEpochMilli()), null, 10.0, 1.0,
                        InsulinMeasure.DELIVERED, 1.5, evidence, provenance));
            }

            IngestionReport report = service.ingestTreatments(UID, NIGHTSCOUT, dense, null);

            assertThat(report.summary().accepted()).isPositive().isLessThan(1_000);
            assertThat(report.summary().accepted() + report.summary().rejected()).isEqualTo(1_000);
            assertThat(report.summary().rejectionReasons()).containsOnlyKeys("BUCKET_CAPACITY");
            String documentId = GlucoseBuckets.documentId(UID, NIGHTSCOUT, bucket);
            assertThat(InMemoryGlucoseRecordRepository.size("glucoseTreatments", documentId,
                    records.treatmentDocuments.get(documentId))).isLessThanOrEqualTo(GlucoseBuckets.MAX_DOCUMENT_BYTES);
            // Re-sending the same batch adds nothing and does not grow the document.
            assertThat(service.ingestTreatments(UID, NIGHTSCOUT, dense, null).summary().accepted()).isZero();
        }
    }

    @Nested
    class Validation {

        @Test
        void eachRecordGetsAnExplicitOutcomeAndRejectionsAreCountedByReason() {
            Instant at = START.plus(Duration.ofHours(2));
            List<RawGlucoseRecord> input = new ArrayList<>();
            input.add(GlucoseFixtures.reading("ok", at, 120));
            input.add(GlucoseFixtures.reading("code", at.plusSeconds(300), 5));
            input.add(null);
            input.add(GlucoseFixtures.csvReading("2026-11-01 08:00:00", null, 120));

            IngestionReport report = service.ingestReadings(UID, NIGHTSCOUT, input, null);

            assertThat(report.records()).extracting(IngestionReport.RecordResult::outcome).containsExactly(
                    RecordOutcome.ACCEPTED, RecordOutcome.REJECTED, RecordOutcome.REJECTED, RecordOutcome.REJECTED);
            assertThat(report.records()).extracting(IngestionReport.RecordResult::rejection).containsExactly(null,
                    RejectionReason.DEVICE_ERROR_CODE, RejectionReason.MISSING_RECORD,
                    RejectionReason.MISSING_TIMEZONE);
            assertThat(report.summary().rejectionReasons()).containsEntry("DEVICE_ERROR_CODE", 1)
                    .containsEntry("MISSING_RECORD", 1).containsEntry("MISSING_TIMEZONE", 1);
            // Rejections are not storage failures.
            assertThat(report.status()).isEqualTo(IngestionStatus.SUCCEEDED);
        }
    }

    @Nested
    class FailuresAndCheckpoints {

        private final List<RawGlucoseRecord> twoDays = GlucoseFixtures.fiveMinuteSeries(START, 576);
        private final Instant failing = START.plus(Duration.ofHours(12));

        @Test
        void aFailedBucketHoldsTheCheckpointAndARetryFillsOnlyTheGap() {
            records.failingBuckets.add(failing);
            Instant watermark = Instant.parse("2026-11-02T00:00:00Z");

            IngestionReport failed = service.ingestReadings(UID, NIGHTSCOUT, twoDays,
                    new CheckpointAdvance(0, watermark));

            assertThat(failed.status()).isEqualTo(IngestionStatus.PARTIAL_FAILURE);
            assertThat(failed.summary().failed()).isEqualTo(72);
            assertThat(failed.summary().failedBuckets()).isEqualTo(1);
            assertThat(failed.checkpoint()).isEqualTo(CheckpointStatus.HELD_AFTER_FAILURE);
            assertThat(sourceState().watermark()).isNull();
            assertThat(sourceState().lastRun().status()).isEqualTo(IngestionStatus.PARTIAL_FAILURE);
            assertThat(storedReadings(UID, START, NOW)).hasSize(576 - 72);

            records.failingBuckets.clear();
            IngestionReport retry = service.ingestReadings(UID, NIGHTSCOUT, twoDays,
                    new CheckpointAdvance(0, watermark));

            assertThat(retry.status()).isEqualTo(IngestionStatus.SUCCEEDED);
            assertThat(retry.summary().accepted()).isEqualTo(72);
            assertThat(retry.summary().duplicate()).isEqualTo(576 - 72);
            assertThat(retry.checkpoint()).isEqualTo(CheckpointStatus.ADVANCED);
            assertThat(sourceState().watermark()).isEqualTo(watermark);
            assertThat(sourceState().checkpointVersion()).isEqualTo(1);
            assertThat(storedReadings(UID, START, NOW)).hasSize(576);
        }

        @Test
        void everyBucketFailingIsAFailedRun() {
            List<RawGlucoseRecord> oneBucket = GlucoseFixtures.fiveMinuteSeries(failing, 10);
            records.failingBuckets.add(failing);

            assertThat(service.ingestReadings(UID, NIGHTSCOUT, oneBucket, null).status())
                    .isEqualTo(IngestionStatus.FAILED);
        }

        @Test
        void aStaleCheckpointVersionOrAnOlderWatermarkNeverMovesTheCheckpoint() {
            Instant first = Instant.parse("2026-11-02T00:00:00Z");
            service.ingestReadings(UID, NIGHTSCOUT, twoDays.subList(0, 10), new CheckpointAdvance(0, first));

            // A concurrent run that read version 0 before the first one committed.
            IngestionReport stale = service.ingestReadings(UID, NIGHTSCOUT, twoDays.subList(10, 20),
                    new CheckpointAdvance(0, first.plusSeconds(60)));
            IngestionReport backwards = service.ingestReadings(UID, NIGHTSCOUT, twoDays.subList(20, 30),
                    new CheckpointAdvance(1, first.minusSeconds(60)));
            IngestionReport next = service.ingestReadings(UID, NIGHTSCOUT, twoDays.subList(30, 40),
                    new CheckpointAdvance(1, first.plusSeconds(120)));

            assertThat(stale.checkpoint()).isEqualTo(CheckpointStatus.REJECTED_STALE_VERSION);
            assertThat(backwards.checkpoint()).isEqualTo(CheckpointStatus.REJECTED_REGRESSION);
            assertThat(next.checkpoint()).isEqualTo(CheckpointStatus.ADVANCED);
            assertThat(sourceState().watermark()).isEqualTo(first.plusSeconds(120));
            assertThat(sourceState().checkpointVersion()).isEqualTo(2);
            // The records of the rejected-checkpoint runs were still stored.
            assertThat(storedReadings(UID, START, NOW)).hasSize(40);
        }

        @Test
        void aRunSummaryThatCannotBeSavedNeverMovesTheCheckpointButKeepsTheRecords() {
            sources.failRecordRun = true;

            IngestionReport report = service.ingestReadings(UID, NIGHTSCOUT, twoDays.subList(0, 5),
                    new CheckpointAdvance(0, NOW));

            assertThat(report.checkpoint()).isEqualTo(CheckpointStatus.NOT_RECORDED);
            assertThat(sources.find(UID, NIGHTSCOUT)).isEmpty();
            assertThat(storedReadings(UID, START, NOW)).hasSize(5);
        }

        @Test
        void coverageWidensAcrossRuns() {
            service.ingestReadings(UID, NIGHTSCOUT, twoDays.subList(100, 110), null);
            service.ingestReadings(UID, NIGHTSCOUT, twoDays.subList(0, 5), null);

            assertThat(sourceState().coverageFrom()).isEqualTo(START);
            assertThat(sourceState().coverageTo()).isEqualTo(START.plus(Duration.ofMinutes(5L * 109)));
        }

        private GlucoseSourceDocument.CollectionState sourceState() {
            return sources.find(UID, NIGHTSCOUT).orElseThrow().state(GlucoseCollection.READINGS);
        }
    }

    @Nested
    class Isolation {

        @Test
        void twoUsersWithTheSameSourceAndRecordIdsNeverSeeEachOthersData() {
            List<RawGlucoseRecord> series = GlucoseFixtures.fiveMinuteSeries(START, 20);
            service.ingestReadings(UID, NIGHTSCOUT, series, null);
            IngestionReport other = service.ingestReadings(OTHER_UID, NIGHTSCOUT, series, null);

            // Same source ids, but the other user's records are new for them, not duplicates of user A's.
            assertThat(other.summary().accepted()).isEqualTo(20);
            assertThat(storedReadings(UID, START, NOW)).hasSize(20);
            assertThat(storedReadings(OTHER_UID, START, NOW)).hasSize(20);
            assertThat(records.readingDocuments.keySet()).allMatch(id -> id.startsWith(UID + "_")
                    || id.startsWith(OTHER_UID + "_"));
            assertThat(sources.findAll(UID)).singleElement()
                    .satisfies(source -> assertThat(source.uid()).isEqualTo(UID));
        }

        @Test
        void aDocumentOwnedBySomeoneElseIsNeverMergedInto() {
            List<RawGlucoseRecord> series = GlucoseFixtures.fiveMinuteSeries(START, 3);
            service.ingestReadings(UID, NIGHTSCOUT, series, null);
            // Simulate a corrupted document at user B's bucket id that claims to belong to user A.
            String id = GlucoseBuckets.documentId(OTHER_UID, NIGHTSCOUT, GlucoseBuckets.start(START));
            records.readingDocuments.put(id, records.readingDocuments.values().iterator().next());

            IngestionReport report = service.ingestReadings(OTHER_UID, NIGHTSCOUT, series, null);

            assertThat(report.status()).isEqualTo(IngestionStatus.FAILED);
            assertThat(storedReadings(OTHER_UID, START, NOW)).isEmpty();
        }

        @Test
        void invalidUserIdsAreRefused() {
            assertThatThrownBy(() -> service.ingestReadings("a/b", NIGHTSCOUT,
                    GlucoseFixtures.fiveMinuteSeries(START, 1), null)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class CsvAndTreatments {

        @Test
        void reImportingTheSameCsvChangesNothingAndAnEditedValueIsAConflict() {
            List<RawGlucoseRecord> csv = List.of(
                    GlucoseFixtures.csvReading("2026-11-01 08:00:00", "Asia/Riyadh", 110),
                    GlucoseFixtures.csvReading("2026-11-01 08:05:00", "Asia/Riyadh", 115));
            service.ingestReadings(UID, CSV, csv, null);

            IngestionReport again = service.ingestReadings(UID, CSV, csv, null);
            IngestionReport edited = service.ingestReadings(UID, CSV,
                    List.of(GlucoseFixtures.csvReading("2026-11-01 08:00:00", "Asia/Riyadh", 190)), null);

            assertThat(again.summary().duplicate()).isEqualTo(2);
            assertThat(edited.summary().conflicting()).isEqualTo(1);
            List<GlucoseReading> stored = records.findReadings(UID, CSV, START, NOW);
            assertThat(stored).hasSize(2);
            assertThat(stored.get(0).valueMgDl()).isEqualTo(110.0);
            assertThat(stored.get(0).countable()).isFalse();
            assertThat(stored.get(1).countable()).isTrue();
        }

        @Test
        void treatmentsKeepMissingVersusZeroAndDistinctSameTimeEventsThroughStorage() {
            Instant at = START.plus(Duration.ofDays(3));
            List<RawTreatmentRecord> input = List.of(
                    GlucoseFixtures.bolus("t-1", at, 0.4, null),
                    GlucoseFixtures.bolus("t-2", at, 0.4, null),
                    GlucoseFixtures.carbs("t-3", at.plusSeconds(60), 0));

            IngestionReport report = service.ingestTreatments(UID, NIGHTSCOUT, input, null);
            IngestionReport replay = service.ingestTreatments(UID, NIGHTSCOUT, input, null);
            List<TreatmentEvent> stored = records.findTreatments(UID, NIGHTSCOUT, START, NOW);

            assertThat(report.summary().accepted()).isEqualTo(3);
            assertThat(replay.summary().duplicate()).isEqualTo(3);
            assertThat(stored).hasSize(3).allMatch(TreatmentEvent::countable);
            TreatmentEvent zeroCarbs = stored.get(2);
            assertThat(zeroCarbs.carbsGrams()).isZero();
            assertThat(zeroCarbs.insulinUnits()).isNull();
            assertThat(stored.get(0).carbsGrams()).isNull();
            assertThat(stored.get(0).bolusInitiation()).isEqualTo(com.repocare.backend.glucose.model
                    .BolusInitiation.AUTOMATIC);
            assertThat(sources.find(UID, NIGHTSCOUT).orElseThrow().state(GlucoseCollection.TREATMENTS).lastRun()
                    .duplicate()).isEqualTo(3);
        }

        @Test
        void historicalCsvDataFromAYearAgoIsStored() {
            IngestionReport report = service.ingestReadings(UID, CSV, List.of(
                    GlucoseFixtures.csvReading("2025-11-15 22:10:00", "Asia/Riyadh", 140)), null);

            assertThat(report.summary().accepted()).isEqualTo(1);
            assertThat(records.findReadings(UID, CSV, Instant.parse("2025-11-15T00:00:00Z"),
                    Instant.parse("2025-11-16T00:00:00Z"))).hasSize(1);
        }
    }
}
