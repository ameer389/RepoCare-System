package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument.LatestTrend;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The never-delete merge used for Medtronic glucose. Pure: no Firestore involved. */
class HealthSampleMergerTests {

    private static final Instant DAY = Instant.parse("2026-11-21T00:00:00Z");
    private static final String ID = "uid-1_MEDTRONIC_blood-glucose_2026112100";
    private static final DataProvenance CGM = new DataProvenance("MEDTRONIC_CARELINK", "NGP_BLE", "CGM");

    private static HealthSampleMerge.Point at(String time, double value) {
        return new HealthSampleMerge.Point(Instant.parse("2026-11-21T" + time + "Z"), value);
    }

    private static HealthSampleMerge merge(List<HealthSampleMerge.Point> points, LatestTrend trend) {
        return new HealthSampleMerge(ID, "uid-1", "MEDTRONIC", "blood-glucose", "mg/dL", "WEARABLE", DAY,
                DAY.plus(Duration.ofDays(1)), "P1D", points, false, CGM, trend, DAY.plusSeconds(86_000));
    }

    /** Applies a plan to an in-memory "database" and returns the stored parts. */
    private static List<HealthSampleBucketDocument> apply(List<HealthSampleBucketDocument> stored,
            HealthSampleMerger.Plan plan) {
        List<HealthSampleBucketDocument> result = new ArrayList<>(stored);
        for (String delete : plan.deletes()) {
            result.removeIf(bucket -> bucket.documentId().equals(delete));
        }
        for (HealthSampleBucketDocument write : plan.writes()) {
            result.removeIf(bucket -> bucket.documentId().equals(write.documentId()));
            result.add(write);
        }
        result.sort(java.util.Comparator.comparingInt(HealthSampleBucketDocument::part));
        return result;
    }

    private static List<Double> values(List<HealthSampleBucketDocument> parts) {
        return parts.stream().flatMap(part -> part.values().stream()).toList();
    }

    @Test
    void aFirstMergeWritesOneBucketWithAggregates() {
        HealthSampleMerger.Plan plan = HealthSampleMerger.plan(
                merge(List.of(at("10:00:00", 120), at("10:05:00", 130), at("10:10:00", 110)), null), List.of());

        assertThat(plan.result()).isEqualTo(new HealthSampleMerge.Result(3, 0, 0, 3));
        HealthSampleBucketDocument bucket = plan.writes().get(0);
        assertThat(bucket.documentId()).isEqualTo(ID);
        assertThat(bucket.offsetsSeconds()).containsExactly(36_000L, 36_300L, 36_600L);
        assertThat(bucket.values()).containsExactly(120.0, 130.0, 110.0);
        assertThat(bucket.pointCount()).isEqualTo(3);
        assertThat(bucket.min()).isEqualTo(110.0);
        assertThat(bucket.max()).isEqualTo(130.0);
        assertThat(bucket.avg()).isEqualTo(120.0);
        assertThat(bucket.sum()).as("glucose is not additive").isNull();
        assertThat(bucket.durationsSeconds()).isNull();
        assertThat(bucket.origins()).isNull();
        assertThat(bucket.provenance()).containsExactly(CGM);
        assertThat(plan.deletes()).isEmpty();
    }

    @Test
    void reMergingTheSamePointsWritesNothing() {
        List<HealthSampleMerge.Point> points = List.of(at("10:00:00", 120), at("10:05:00", 130));
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(merge(points, null), List.of()));

        HealthSampleMerger.Plan again = HealthSampleMerger.plan(merge(points, null), stored);

        assertThat(again.result()).isEqualTo(new HealthSampleMerge.Result(0, 0, 2, 2));
        assertThat(again.writes()).isEmpty();
        assertThat(again.deletes()).isEmpty();
    }

    @Test
    void aPartialWindowNeverDeletesEarlierReadings() {
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(merge(List.of(
                at("01:00:00", 100), at("01:05:00", 101), at("01:10:00", 102)), null), List.of()));

        // CareLink later returns only a short recent window that does not contain the earlier readings.
        List<HealthSampleBucketDocument> after = apply(stored, HealthSampleMerger.plan(
                merge(List.of(at("09:00:00", 150)), null), stored));

        assertThat(values(after)).containsExactly(100.0, 101.0, 102.0, 150.0);
        assertThat(after.get(0).pointCount()).isEqualTo(4);
    }

    @Test
    void overlappingWindowsDeduplicateAndCountCorrectly() {
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(merge(List.of(
                at("10:00:00", 120), at("10:05:00", 125)), null), List.of()));

        HealthSampleMerger.Plan plan = HealthSampleMerger.plan(merge(List.of(
                at("10:05:00", 125), at("10:10:00", 130)), null), stored);

        assertThat(plan.result()).isEqualTo(new HealthSampleMerge.Result(1, 0, 1, 3));
        assertThat(values(apply(stored, plan))).containsExactly(120.0, 125.0, 130.0);
    }

    @Test
    void aCorrectedValueReplacesOnlyItsOwnTimestamp() {
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(merge(List.of(
                at("10:00:00", 120), at("10:05:00", 125)), null), List.of()));

        HealthSampleMerger.Plan plan = HealthSampleMerger.plan(merge(List.of(at("10:05:00", 127)), null), stored);

        assertThat(plan.result()).isEqualTo(new HealthSampleMerge.Result(0, 1, 0, 2));
        List<HealthSampleBucketDocument> after = apply(stored, plan);
        assertThat(values(after)).containsExactly(120.0, 127.0);
        assertThat(after.get(0).max()).isEqualTo(127.0);
        assertThat(after.get(0).avg()).isEqualTo(123.5);
    }

    @Test
    void outOfOrderInputIsStoredInTimeOrder() {
        HealthSampleMerger.Plan plan = HealthSampleMerger.plan(merge(List.of(
                at("10:10:00", 130), at("10:00:00", 120), at("10:05:00", 125)), null), List.of());

        assertThat(plan.writes().get(0).offsetsSeconds()).isSorted();
        assertThat(plan.writes().get(0).values()).containsExactly(120.0, 125.0, 130.0);
    }

    @Test
    void anOlderLateArrivalIsInsertedWithoutDisturbingNewerData() {
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(merge(List.of(
                at("12:00:00", 140)), new LatestTrend(Instant.parse("2026-11-21T12:00:00Z"), "Flat")), List.of()));

        List<HealthSampleBucketDocument> after = apply(stored, HealthSampleMerger.plan(merge(List.of(
                at("08:00:00", 90)), null), stored));

        assertThat(values(after)).containsExactly(90.0, 140.0);
        assertThat(after.get(0).latestTrend()).as("the newest reading keeps its trend")
                .isEqualTo(new LatestTrend(Instant.parse("2026-11-21T12:00:00Z"), "Flat"));
    }

    @Test
    void aTrendIsOnlyKeptForTheNewestPoint() {
        Instant t1 = Instant.parse("2026-11-21T10:00:00Z");
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(
                merge(List.of(at("10:00:00", 120)), new LatestTrend(t1, "SingleUp")), List.of()));
        assertThat(stored.get(0).latestTrend()).isEqualTo(new LatestTrend(t1, "SingleUp"));

        // A newer reading without a reported trend: the old arrow must not be shown for it.
        List<HealthSampleBucketDocument> after = apply(stored, HealthSampleMerger.plan(
                merge(List.of(at("10:05:00", 125)), null), stored));
        assertThat(after.get(0).latestTrend()).isNull();

        // A trend that does not describe the newest point is ignored.
        HealthSampleMerger.Plan mismatched = HealthSampleMerger.plan(
                merge(List.of(at("09:00:00", 100)), new LatestTrend(Instant.parse("2026-11-21T09:00:00Z"), "Flat")),
                after);
        assertThat(apply(after, mismatched).get(0).latestTrend()).isNull();
    }

    @Test
    void aBucketBeyondMaxPointsIsSplitIntoParts() {
        List<HealthSampleMerge.Point> points = new ArrayList<>();
        for (int i = 0; i < HealthSampleBucketDocument.MAX_POINTS + 5; i++) {
            points.add(new HealthSampleMerge.Point(DAY.plusSeconds(i * 10L), 100 + (i % 50)));
        }

        HealthSampleMerger.Plan plan = HealthSampleMerger.plan(merge(points, null), List.of());

        assertThat(plan.writes()).hasSize(2);
        assertThat(plan.writes().get(0).documentId()).isEqualTo(ID);
        assertThat(plan.writes().get(1).documentId()).isEqualTo(ID + "_p2");
        assertThat(plan.writes().get(0).pointCount()).isEqualTo(HealthSampleBucketDocument.MAX_POINTS);
        assertThat(plan.writes().get(1).pointCount()).isEqualTo(5);
        assertThat(plan.result().total()).isEqualTo(HealthSampleBucketDocument.MAX_POINTS + 5);
    }

    @Test
    void storedPartsAreReadTogetherAndSurplusPartsRemoved() {
        // A legacy mis-split: two small parts that now fit in one.
        HealthSampleBucketDocument p1 = HealthSampleMerger.plan(merge(List.of(at("01:00:00", 100)), null), List.of())
                .writes().get(0);
        HealthSampleBucketDocument p2 = new HealthSampleBucketDocument(ID + "_p2", "uid-1", "MEDTRONIC",
                "blood-glucose", "mg/dL", "WEARABLE", DAY, DAY.plus(Duration.ofDays(1)), "P1D", null, 2,
                List.of(7_200L), List.of(110.0), null, null, 1, 110.0, 110.0, 110.0, null, List.of(), DAY, 1);

        HealthSampleMerger.Plan plan = HealthSampleMerger.plan(merge(List.of(at("03:00:00", 120)), null),
                List.of(p1, p2));

        assertThat(plan.writes()).hasSize(1);
        assertThat(plan.writes().get(0).values()).containsExactly(100.0, 110.0, 120.0);
        assertThat(plan.deletes()).containsExactly(ID + "_p2");
    }

    @Test
    void provenanceIsUnionedAndBounded() {
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(
                merge(List.of(at("10:00:00", 120)), null), List.of()));
        DataProvenance other = new DataProvenance("MEDTRONIC_CARELINK", "SIMPLERA", "CGM");
        HealthSampleMerge withOther = new HealthSampleMerge(ID, "uid-1", "MEDTRONIC", "blood-glucose", "mg/dL",
                "WEARABLE", DAY, DAY.plus(Duration.ofDays(1)), "P1D", List.of(at("10:00:00", 120)), false, other,
                null, DAY);

        HealthSampleMerger.Plan plan = HealthSampleMerger.plan(withOther, stored);

        assertThat(plan.writes().get(0).provenance()).containsExactly(CGM, other);
        assertThat(plan.result().changed()).isFalse();
    }

    @Test
    void anEmptyIncomingSetChangesNothing() {
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(
                merge(List.of(at("10:00:00", 120)), null), List.of()));

        HealthSampleMerger.Plan plan = HealthSampleMerger.plan(merge(List.of(), null), stored);

        assertThat(plan.writes()).isEmpty();
        assertThat(plan.deletes()).isEmpty();
        assertThat(plan.result().total()).isEqualTo(1);
    }

    @Test
    void mergesTargetingAnotherUserOrOutOfBucketPointsAreRefused() {
        HealthSampleMerge foreign = new HealthSampleMerge("uid-2_MEDTRONIC_blood-glucose_2026112100", "uid-1",
                "MEDTRONIC", "blood-glucose", "mg/dL", "WEARABLE", DAY, DAY.plus(Duration.ofDays(1)), "P1D",
                List.of(at("10:00:00", 120)), false, CGM, null, DAY);
        assertThatThrownBy(() -> HealthSampleMerger.plan(foreign, List.of()))
                .isInstanceOf(IllegalArgumentException.class);

        HealthSampleMerge nextDay = merge(List.of(new HealthSampleMerge.Point(DAY.plus(Duration.ofDays(1)), 120)),
                null);
        assertThatThrownBy(() -> HealthSampleMerger.plan(nextDay, List.of()))
                .isInstanceOf(IllegalArgumentException.class);

        HealthSampleMerge fractional = merge(List.of(new HealthSampleMerge.Point(DAY.plusMillis(1500), 120)), null);
        assertThatThrownBy(() -> HealthSampleMerger.plan(fractional, List.of()))
                .isInstanceOf(IllegalArgumentException.class);

        HealthSampleMerge notFinite = merge(List.of(at("10:00:00", Double.NaN)), null);
        assertThatThrownBy(() -> HealthSampleMerger.plan(notFinite, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- fetch ordering (CareLink provides no per-reading revision) ---------------------------------------------

    private static final Instant T1 = Instant.parse("2026-11-21T11:00:00Z");
    private static final Instant T2 = Instant.parse("2026-11-21T11:00:30Z");
    private static final Instant T3 = Instant.parse("2026-11-21T11:01:00Z");

    private static HealthSampleMerge fetchedAt(Instant fetchStart, List<HealthSampleMerge.Point> points,
            LatestTrend trend) {
        return new HealthSampleMerge(ID, "uid-1", "MEDTRONIC", "blood-glucose", "mg/dL", "WEARABLE", DAY,
                DAY.plus(Duration.ofDays(1)), "P1D", points, false, CGM, trend, fetchStart);
    }

    @Test
    void aStaleFetchCommittingLateNeverOverwritesANewerCorrection() {
        // Fetch B (started T2) saw CareLink's corrected 125 and committed first...
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(
                fetchedAt(T2, List.of(at("10:00:00", 125)), null), List.of()));

        // ...then fetch A (started T1, earlier) commits its pre-correction 120, plus a reading B did not have.
        HealthSampleMerger.Plan late = HealthSampleMerger.plan(
                fetchedAt(T1, List.of(at("10:00:00", 120), at("09:55:00", 119)), null), stored);

        assertThat(late.result()).isEqualTo(new HealthSampleMerge.Result(1, 0, 0, 2, 1));
        List<HealthSampleBucketDocument> after = apply(stored, late);
        assertThat(values(after)).containsExactly(119.0, 125.0);
        assertThat(after.get(0).syncedAt()).as("the bucket still remembers the newer fetch").isEqualTo(T2);
    }

    @Test
    void aNewerFetchStillCorrectsAValue() {
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(
                fetchedAt(T1, List.of(at("10:00:00", 120)), null), List.of()));

        HealthSampleMerger.Plan newer = HealthSampleMerger.plan(fetchedAt(T2, List.of(at("10:00:00", 125)), null),
                stored);

        assertThat(newer.result()).isEqualTo(new HealthSampleMerge.Result(0, 1, 0, 1, 0));
        assertThat(values(apply(stored, newer))).containsExactly(125.0);
    }

    @Test
    void aNewerFetchThatChangesNothingStillMakesLaterStaleFetchesRecognisable() {
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(
                fetchedAt(T1, List.of(at("10:00:00", 125)), null), List.of()));
        // T3 confirms 125: no reading changes, but the bucket records the newer fetch time.
        HealthSampleMerger.Plan confirm = HealthSampleMerger.plan(fetchedAt(T3, List.of(at("10:00:00", 125)), null),
                stored);
        assertThat(confirm.result().changed()).isFalse();
        stored = apply(stored, confirm);
        assertThat(stored.get(0).syncedAt()).isEqualTo(T3);

        // A fetch started at T2 (after T1, before T3) carrying an old value is now correctly treated as stale.
        HealthSampleMerger.Plan stale = HealthSampleMerger.plan(fetchedAt(T2, List.of(at("10:00:00", 118)), null),
                stored);

        assertThat(stale.result().staleSkipped()).isEqualTo(1);
        assertThat(stale.writes()).isEmpty();
        assertThat(values(stored)).containsExactly(125.0);
    }

    @Test
    void aStaleFetchNeverReplacesTheTrendANewerFetchReportedForTheSamePoint() {
        Instant reading = Instant.parse("2026-11-21T10:00:00Z");
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(
                fetchedAt(T2, List.of(at("10:00:00", 125)), new LatestTrend(reading, "SingleUp")), List.of()));

        HealthSampleMerger.Plan stale = HealthSampleMerger.plan(
                fetchedAt(T1, List.of(at("10:00:00", 125)), new LatestTrend(reading, "Flat")), stored);

        assertThat(apply(stored, stale).get(0).latestTrend()).isEqualTo(new LatestTrend(reading, "SingleUp"));
    }

    @Test
    void aStaleFetchMayStillDescribeANewestPointNoNewerFetchHasSeen() {
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(
                fetchedAt(T2, List.of(at("10:00:00", 125)), null), List.of()));
        Instant onlyInStale = Instant.parse("2026-11-21T10:05:00Z");

        List<HealthSampleBucketDocument> after = apply(stored, HealthSampleMerger.plan(
                fetchedAt(T1, List.of(at("10:05:00", 130)), new LatestTrend(onlyInStale, "Flat")), stored));

        assertThat(values(after)).containsExactly(125.0, 130.0);
        assertThat(after.get(0).latestTrend()).isEqualTo(new LatestTrend(onlyInStale, "Flat"));
    }

    @Test
    void anOlderReadingArrivingLaterKeepsTheNewestReadingsTrend() {
        Instant newest = Instant.parse("2026-11-21T10:00:00Z");
        List<HealthSampleBucketDocument> stored = apply(List.of(), HealthSampleMerger.plan(
                fetchedAt(T1, List.of(at("10:00:00", 125)), new LatestTrend(newest, "DoubleUp")), List.of()));

        // A later fetch whose newest reading is OLDER (CareLink lag) and carries its own trend.
        List<HealthSampleBucketDocument> after = apply(stored, HealthSampleMerger.plan(fetchedAt(T2,
                List.of(at("09:50:00", 110)), new LatestTrend(Instant.parse("2026-11-21T09:50:00Z"), "Flat")),
                stored));

        assertThat(after.get(0).latestTrend()).isEqualTo(new LatestTrend(newest, "DoubleUp"));
    }

    @Test
    void aStoredBucketOfAnotherSourceOrShapeIsNeverMergedInto() {
        HealthSampleBucketDocument googleHealth = new HealthSampleBucketDocument(ID, "uid-1", "GOOGLE_HEALTH",
                "blood-glucose", "mg/dL", "MANUAL", DAY, DAY.plus(Duration.ofDays(1)), "P1D", null, 1, List.of(0L),
                List.of(99.0), null, null, 1, 99.0, 99.0, 99.0, null, List.of(), DAY, 1);
        assertThatThrownBy(() -> HealthSampleMerger.plan(merge(List.of(at("10:00:00", 120)), null),
                List.of(googleHealth))).isInstanceOf(IllegalStateException.class);

        HealthSampleBucketDocument mixedOrigins = new HealthSampleBucketDocument(ID, "uid-1", "MEDTRONIC",
                "blood-glucose", "mg/dL", "MIXED", DAY, DAY.plus(Duration.ofDays(1)), "P1D", null, 1, List.of(0L),
                List.of(99.0), null, List.of("WEARABLE"), 1, 99.0, 99.0, 99.0, null, List.of(), DAY, 1);
        assertThatThrownBy(() -> HealthSampleMerger.plan(merge(List.of(at("10:00:00", 120)), null),
                List.of(mixedOrigins))).isInstanceOf(IllegalStateException.class);
    }
}
