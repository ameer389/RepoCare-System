package com.repocare.backend.glucose.ingest;

import static com.repocare.backend.glucose.GlucoseFixtures.CSV;
import static com.repocare.backend.glucose.GlucoseFixtures.NIGHTSCOUT;
import static com.repocare.backend.glucose.GlucoseFixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.QualityFlag;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class BucketMergerTests {

    private static final Instant T0 = Instant.parse("2026-11-30T06:00:00Z");
    private static final Instant LATER = NOW.plusSeconds(3600);

    private final GlucoseNormalizer glucose = new GlucoseNormalizer(GlucoseValidationProperties.defaults());
    private final TreatmentNormalizer treatments = new TreatmentNormalizer(GlucoseValidationProperties.defaults());

    private GlucoseReading reading(String id, int minute, double value, Instant modified) {
        return glucose.normalize(NIGHTSCOUT, GlucoseFixtures.reading(id, T0.plusSeconds(60L * minute), value,
                modified), NOW).value();
    }

    private GlucoseReading csv(String localTime, double value) {
        return glucose.normalize(CSV, GlucoseFixtures.csvReading(localTime, "UTC", value), NOW).value();
    }

    private List<TreatmentEvent> events(List<RawTreatmentRecord> raws) {
        return treatments.normalize(CSV, raws, NOW).stream().map(result -> result.value()).toList();
    }

    private static BucketMerger.Plan<GlucoseReading> merge(List<GlucoseReading> stored, List<GlucoseReading> in) {
        return BucketMerger.mergeReadings(stored, in, LATER, GlucoseBuckets.MAX_RECORDS);
    }

    @Nested
    class Identity {

        @Test
        void newRecordsAreAcceptedAndReMergingThemChangesNothing() {
            List<GlucoseReading> batch = List.of(reading("b", 10, 120, null), reading("a", 5, 110, null));
            BucketMerger.Plan<GlucoseReading> first = merge(List.of(), batch);
            BucketMerger.Plan<GlucoseReading> second = merge(first.records(), batch);

            assertThat(first.outcomes()).containsExactly(RecordOutcome.ACCEPTED, RecordOutcome.ACCEPTED);
            assertThat(first.changed()).isTrue();
            assertThat(first.records()).extracting(GlucoseReading::valueMgDl).containsExactly(110.0, 120.0);
            assertThat(second.outcomes()).containsOnly(RecordOutcome.DUPLICATE);
            assertThat(second.changed()).isFalse();
            assertThat(second.records()).isEqualTo(first.records());
        }

        @Test
        void aRepeatedRecordInsideOneBatchIsStoredOnce() {
            GlucoseReading once = reading("a", 5, 110, null);
            BucketMerger.Plan<GlucoseReading> plan = merge(List.of(), List.of(once, once));

            assertThat(plan.outcomes()).containsExactly(RecordOutcome.ACCEPTED, RecordOutcome.DUPLICATE);
            assertThat(plan.records()).hasSize(1);
        }
    }

    @Nested
    class Revisions {

        private final Instant v1 = Instant.parse("2026-11-30T07:00:00Z");
        private final Instant v2 = Instant.parse("2026-11-30T07:10:00Z");

        @Test
        void aNewerSourceRevisionReplacesTheContentAndKeepsFirstIngestion() {
            GlucoseReading stored = reading("a", 5, 110, v1);
            BucketMerger.Plan<GlucoseReading> plan = merge(List.of(stored), List.of(reading("a", 5, 115, v2)));

            GlucoseReading revised = plan.records().get(0);
            assertThat(plan.outcomes()).containsExactly(RecordOutcome.UPDATED);
            assertThat(revised.valueMgDl()).isEqualTo(115.0);
            assertThat(revised.sourceModifiedAt()).isEqualTo(v2);
            assertThat(revised.ingestedAt()).isEqualTo(stored.ingestedAt());
            assertThat(revised.revisedAt()).isEqualTo(LATER);
        }

        @Test
        void anOlderRevisionArrivingLateIsIgnored() {
            BucketMerger.Plan<GlucoseReading> plan = merge(List.of(reading("a", 5, 115, v2)),
                    List.of(reading("a", 5, 110, v1)));

            assertThat(plan.outcomes()).containsExactly(RecordOutcome.STALE);
            assertThat(plan.changed()).isFalse();
            assertThat(plan.records().get(0).valueMgDl()).isEqualTo(115.0);
        }

        @Test
        void outOfOrderArrivalsEndInTheSameStateAsInOrderOnes() {
            List<GlucoseReading> revisions = List.of(reading("a", 5, 110, v1), reading("a", 5, 115, v2),
                    reading("b", 10, 130, v1));
            List<GlucoseReading> reversed = new ArrayList<>(revisions);
            Collections.reverse(reversed);

            List<Double> inOrder = merge(List.of(), revisions).records().stream().map(GlucoseReading::valueMgDl)
                    .toList();
            List<Double> outOfOrder = merge(List.of(), reversed).records().stream().map(GlucoseReading::valueMgDl)
                    .toList();
            assertThat(outOfOrder).isEqualTo(inOrder).containsExactly(115.0, 130.0);
        }

        @Test
        void differentContentWithoutANewerRevisionIsAConflictAndNothingIsOverwritten() {
            GlucoseReading stored = csv("2026-11-30 08:00:00", 110);
            BucketMerger.Plan<GlucoseReading> plan = merge(List.of(stored), List.of(csv("2026-11-30 08:00:00", 150)));

            GlucoseReading kept = plan.records().get(0);
            assertThat(plan.outcomes()).containsExactly(RecordOutcome.CONFLICTING);
            assertThat(kept.valueMgDl()).isEqualTo(110.0);
            assertThat(kept.conflict().valueMgDl()).isEqualTo(150.0);
            assertThat(kept.qualityFlags()).contains(QualityFlag.REVISION_CONFLICT);
            assertThat(kept.countable()).isFalse();

            // The same conflicting input again records nothing new.
            BucketMerger.Plan<GlucoseReading> again = merge(plan.records(), List.of(csv("2026-11-30 08:00:00", 150)));
            assertThat(again.outcomes()).containsExactly(RecordOutcome.CONFLICTING);
            assertThat(again.changed()).isFalse();
        }

        @Test
        void equalModificationTimesWithDifferentContentAreAlsoAConflict() {
            BucketMerger.Plan<GlucoseReading> plan = merge(List.of(reading("a", 5, 110, v1)),
                    List.of(reading("a", 5, 111, v1)));
            assertThat(plan.outcomes()).containsExactly(RecordOutcome.CONFLICTING);
        }

        @Test
        void aLaterRevisionResolvesAConflict() {
            GlucoseReading conflicted = merge(List.of(reading("a", 5, 110, v1)), List.of(reading("a", 5, 111, v1)))
                    .records().get(0);
            GlucoseReading resolved = merge(List.of(conflicted), List.of(reading("a", 5, 112, v2))).records().get(0);

            assertThat(resolved.valueMgDl()).isEqualTo(112.0);
            assertThat(resolved.conflict()).isNull();
            assertThat(resolved.countable()).isTrue();
        }
    }

    @Nested
    class SameTimeReadings {

        @Test
        void twoIdsWithTheSameSecondAndValueCountOnce() {
            BucketMerger.Plan<GlucoseReading> plan = merge(List.of(),
                    List.of(reading("a", 5, 110, null), reading("b", 5, 110, null)));

            assertThat(plan.records()).hasSize(2);
            assertThat(plan.records().stream().filter(GlucoseReading::countable)).hasSize(1);
            assertThat(plan.records()).anyMatch(r -> r.qualityFlags().contains(QualityFlag.POSSIBLE_DUPLICATE));
        }

        @Test
        void twoIdsWithTheSameSecondAndDifferentValuesAreBothExcluded() {
            BucketMerger.Plan<GlucoseReading> plan = merge(List.of(),
                    List.of(reading("a", 5, 110, null), reading("b", 5, 180, null)));

            assertThat(plan.records()).hasSize(2).noneMatch(GlucoseReading::countable)
                    .allMatch(r -> r.qualityFlags().contains(QualityFlag.CONFLICTING_VALUES_AT_SAME_TIME));
        }

        @Test
        void derivedFlagsAreRecomputedWhenTheOtherRecordIsRevised() {
            Instant v1 = Instant.parse("2026-11-30T07:00:00Z");
            List<GlucoseReading> clash = merge(List.of(),
                    List.of(reading("a", 5, 110, v1), reading("b", 5, 180, v1))).records();
            // b's newer revision moves it to another minute: a is no longer in conflict.
            List<GlucoseReading> after = merge(clash, List.of(reading("b", 6, 180, v1.plusSeconds(60)))).records();

            assertThat(after).allMatch(GlucoseReading::countable).allMatch(r -> r.qualityFlags().isEmpty());
        }
    }

    @Nested
    class SameTimeTreatments {

        private final Instant at = Instant.parse("2026-11-30T07:30:00Z");

        @Test
        void distinctSourceIdsAtTheSameTimeAreDistinctEventsAndAllCount() {
            List<TreatmentEvent> two = treatments.normalize(NIGHTSCOUT, List.of(
                    GlucoseFixtures.bolus("ns-1", at, 0.4, null), GlucoseFixtures.bolus("ns-2", at, 0.4, null)), NOW)
                    .stream().map(result -> result.value()).toList();
            BucketMerger.Plan<TreatmentEvent> plan = BucketMerger.mergeTreatments(List.of(), two, LATER, 1000);

            assertThat(plan.records()).hasSize(2).allMatch(TreatmentEvent::countable)
                    .allMatch(e -> e.qualityFlags().contains(QualityFlag.SAME_TIME_DISTINCT_EVENT));
        }

        @Test
        void identicalFingerprintedRowsAreStoredButCountedOnce() {
            RawTreatmentRecord row = GlucoseFixtures.carbs(null, at, 20);
            BucketMerger.Plan<TreatmentEvent> plan = BucketMerger.mergeTreatments(List.of(), events(List.of(row, row)),
                    LATER, 1000);

            assertThat(plan.records()).hasSize(2);
            assertThat(plan.records().stream().filter(TreatmentEvent::countable)).hasSize(1);
            assertThat(plan.records()).anyMatch(e -> e.qualityFlags().contains(QualityFlag.POSSIBLE_DUPLICATE));
        }

        @Test
        void differingFingerprintedEventsAtTheSameTimeAreAmbiguousAndNotCounted() {
            BucketMerger.Plan<TreatmentEvent> plan = BucketMerger.mergeTreatments(List.of(), events(List.of(
                    GlucoseFixtures.carbs(null, at, 20), GlucoseFixtures.carbs(null, at, 35))), LATER, 1000);

            assertThat(plan.records()).hasSize(2).noneMatch(TreatmentEvent::countable)
                    .allMatch(e -> e.qualityFlags().contains(QualityFlag.AMBIGUOUS_IDENTITY));
        }

        @Test
        void differentTypesAtTheSameTimeDoNotInteract() {
            RawTreatmentRecord carbs = GlucoseFixtures.carbs(null, at, 20);
            RawTreatmentRecord bolus = new RawTreatmentRecord(null, TreatmentType.BOLUS, "Bolus",
                    SourceTimestamp.ofEpochMillis(at.toEpochMilli()), null, null, 2.0, null, null, List.of(), null);
            BucketMerger.Plan<TreatmentEvent> plan = BucketMerger.mergeTreatments(List.of(),
                    events(List.of(carbs, bolus)), LATER, 1000);

            assertThat(plan.records()).hasSize(2).allMatch(TreatmentEvent::countable);
        }
    }

    @Nested
    class CrossBucketRevisions {

        private final Instant v1 = Instant.parse("2026-11-30T07:00:00Z");
        private final Instant v2 = Instant.parse("2026-11-30T07:10:00Z");
        /** Bucket A is T0 (06:00-12:00); minute 400 falls in bucket B (12:00-18:00). */
        private final Instant bucketA = T0;
        private final Instant bucketB = T0.plus(GlucoseBuckets.SIZE);

        private BucketMerger.Plan<GlucoseReading> intoB(List<GlucoseReading> storedB, List<GlucoseReading> storedA,
                GlucoseReading incoming) {
            return BucketMerger.mergeReadings(storedB, java.util.Map.of(bucketA, storedA), List.of(incoming), LATER,
                    BucketMerger.Limits.count(GlucoseBuckets.MAX_RECORDS));
        }

        @Test
        void aNewerRevisionAtAnotherTimeMovesAndLeavesTheOldCopyAsHistory() {
            GlucoseReading old = reading("r", 5, 110, v1);
            BucketMerger.Plan<GlucoseReading> plan = intoB(List.of(), List.of(old), reading("r", 400, 112, v2));

            assertThat(plan.outcomes()).containsExactly(RecordOutcome.UPDATED);
            GlucoseReading active = plan.records().get(0);
            assertThat(active.valueMgDl()).isEqualTo(112.0);
            assertThat(active.ingestedAt()).isEqualTo(old.ingestedAt());
            assertThat(active.countable()).isTrue();
            GlucoseReading history = plan.changedOthers().get(bucketA).get(0);
            assertThat(history.valueMgDl()).isEqualTo(110.0);
            assertThat(history.sourceModifiedAt()).isEqualTo(v1);
            assertThat(history.qualityFlags()).contains(QualityFlag.SUPERSEDED_BY_REVISION);
            assertThat(history.countable()).isFalse();
        }

        @Test
        void anOlderRevisionAtAnotherTimeIsStaleAndChangesNothing() {
            BucketMerger.Plan<GlucoseReading> plan = intoB(List.of(), List.of(reading("r", 5, 110, v2)),
                    reading("r", 400, 112, v1));

            assertThat(plan.outcomes()).containsExactly(RecordOutcome.STALE);
            assertThat(plan.changed()).isFalse();
            assertThat(plan.changedOthers()).isEmpty();
        }

        @Test
        void anUnorderableRevisionAtAnotherTimeIsAConflictOnTheActiveCopy() {
            BucketMerger.Plan<GlucoseReading> plan = intoB(List.of(), List.of(reading("r", 5, 110, v1)),
                    reading("r", 400, 112, v1));

            assertThat(plan.outcomes()).containsExactly(RecordOutcome.CONFLICTING);
            assertThat(plan.records()).isEmpty();
            GlucoseReading active = plan.changedOthers().get(bucketA).get(0);
            assertThat(active.qualityFlags()).contains(QualityFlag.REVISION_CONFLICT);
            assertThat(active.conflict().observedAt()).isEqualTo(T0.plusSeconds(60L * 400));
        }

        @Test
        void aRecordMovingBackReplacesItsHistoryAndSupersedesTheOtherCopy() {
            GlucoseReading historyInA = reading("r", 5, 110, v1).superseded();
            GlucoseReading activeInB = reading("r", 400, 112, v2);
            BucketMerger.Plan<GlucoseReading> plan = BucketMerger.mergeReadings(List.of(historyInA),
                    java.util.Map.of(bucketB, List.of(activeInB)), List.of(reading("r", 5, 111,
                            v2.plusSeconds(60))), LATER, BucketMerger.Limits.count(GlucoseBuckets.MAX_RECORDS));

            assertThat(plan.outcomes()).containsExactly(RecordOutcome.UPDATED);
            assertThat(plan.records()).singleElement().satisfies(r -> {
                assertThat(r.valueMgDl()).isEqualTo(111.0);
                assertThat(r.countable()).isTrue();
            });
            assertThat(plan.changedOthers().get(bucketB)).singleElement()
                    .satisfies(r -> assertThat(r.isSuperseded()).isTrue());
        }

        @Test
        void onlySourceIdRecordsWithoutAnActiveCopyHereAreLookedUp() {
            GlucoseReading here = reading("here", 5, 110, v1);
            GlucoseReading history = reading("moved", 6, 110, v1).superseded();
            GlucoseReading fingerprint = csv("2026-11-30 07:00:00", 100);

            List<String> keys = BucketMerger.keysToLocate(List.of(here, history), List.of(here,
                    reading("moved", 7, 115, v2), reading("new", 8, 120, v2), fingerprint));

            assertThat(keys).containsExactly(reading("moved", 7, 115, v2).recordKey(),
                    reading("new", 8, 120, v2).recordKey());
        }

        @Test
        void theByteBudgetRejectsWhatWouldNotFit() {
            BucketMerger.Limits<GlucoseReading> tiny = new BucketMerger.Limits<>(1000, 250, record -> 100L);
            BucketMerger.Plan<GlucoseReading> plan = BucketMerger.mergeReadings(List.of(), java.util.Map.of(),
                    List.of(reading("a", 1, 100, null), reading("b", 2, 100, null), reading("c", 3, 100, null)),
                    LATER, tiny);

            assertThat(plan.outcomes()).containsExactly(RecordOutcome.ACCEPTED, RecordOutcome.ACCEPTED,
                    RecordOutcome.REJECTED);
        }
    }

    @Test
    void aFullBucketRejectsNewRecordsButStillAcceptsKnownOnes() {
        GlucoseReading a = reading("a", 5, 110, null);
        GlucoseReading b = reading("b", 10, 120, null);
        BucketMerger.Plan<GlucoseReading> plan = BucketMerger.mergeReadings(List.of(a), List.of(b, a), LATER, 1);

        assertThat(plan.outcomes()).containsExactly(RecordOutcome.REJECTED, RecordOutcome.DUPLICATE);
        assertThat(plan.records()).containsExactly(a);
    }

    @Test
    void latestPerKeyKeepsTheNewestRevisionAcrossBuckets() {
        Instant v1 = Instant.parse("2026-11-30T07:00:00Z");
        GlucoseReading old = reading("a", 5, 110, v1);
        GlucoseReading moved = reading("a", 400, 112, v1.plusSeconds(60));

        assertThat(BucketMerger.latestPerKey(List.of(moved, old))).containsExactly(moved);
    }

    @Test
    void rawReadingWithoutIdAtTheSameTimeAsAnotherCsvRowIsTheSameIdentity() {
        RawGlucoseRecord row = GlucoseFixtures.csvReading("2026-11-30 08:00:00", "UTC", 110);
        GlucoseReading a = glucose.normalize(CSV, row, NOW).value();
        GlucoseReading reimported = glucose.normalize(CSV, row, NOW.plusSeconds(86_400)).value();

        BucketMerger.Plan<GlucoseReading> plan = merge(List.of(a), List.of(reimported));
        assertThat(plan.outcomes()).containsExactly(RecordOutcome.DUPLICATE);
        assertThat(plan.changed()).isFalse();
    }
}
