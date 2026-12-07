package com.repocare.backend.glucose.ingest;

import static com.repocare.backend.glucose.GlucoseFixtures.CSV;
import static com.repocare.backend.glucose.GlucoseFixtures.NIGHTSCOUT;
import static com.repocare.backend.glucose.GlucoseFixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler.Fact;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler.Match;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler.ReconciledReading;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler.ReconciledTreatment;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class CrossSourceReconcilerTests {

    private static final Instant T = Instant.parse("2026-11-30T08:00:00Z");

    private final GlucoseNormalizer glucose = new GlucoseNormalizer(GlucoseValidationProperties.defaults());
    private final TreatmentNormalizer treatments = new TreatmentNormalizer(GlucoseValidationProperties.defaults());
    private final CrossSourceReconciler reconciler = new CrossSourceReconciler(CrossSourceReconciler.Policy.DEFAULT);

    private GlucoseReading reading(GlucoseSource source, String id, Instant at, double value) {
        return glucose.normalize(source, GlucoseFixtures.reading(id, at, value), NOW).value();
    }

    private TreatmentEvent event(GlucoseSource source, RawTreatmentRecord raw) {
        return treatments.normalize(source, List.of(raw), NOW).get(0).value();
    }

    private static RawTreatmentRecord mealBolus(String id, Instant at, double carbs, double units) {
        return new RawTreatmentRecord(id, TreatmentType.MEAL_BOLUS, "Meal Bolus",
                SourceTimestamp.ofEpochMillis(at.toEpochMilli()), null, carbs, units, InsulinMeasure.DELIVERED, null,
                List.of(), null);
    }

    private static double countedInsulin(List<ReconciledTreatment> results) {
        return results.stream().filter(r -> r.insulin() != null && r.insulin().counted())
                .mapToDouble(r -> r.event().insulinUnits()).sum();
    }

    private static double countedCarbs(List<ReconciledTreatment> results) {
        return results.stream().filter(r -> r.carbs() != null && r.carbs().counted())
                .mapToDouble(r -> r.event().carbsGrams()).sum();
    }

    @Nested
    class Readings {

        @Test
        void theSameReadingInBothSourcesIsCountedOnceAndBothAreKept() {
            GlucoseReading ns = reading(NIGHTSCOUT, "n1", T, 120);
            GlucoseReading csv = reading(CSV, "c1", T.plusSeconds(20), 120);

            List<ReconciledReading> results = reconciler.reconcileReadings(List.of(csv, ns));

            assertThat(results).hasSize(2).allMatch(r -> r.glucose().match() == Match.SAME_ACROSS_SOURCES);
            assertThat(results).filteredOn(r -> r.glucose().counted()).singleElement()
                    .satisfies(r -> assertThat(r.reading().source()).isEqualTo(NIGHTSCOUT));
        }

        @Test
        void aMeterValueIsNeverPairedWithACgmValueOfAnotherSource() {
            GlucoseReading cgm = reading(NIGHTSCOUT, "n1", T, 120);
            com.repocare.backend.glucose.normalize.RawGlucoseRecord raw = GlucoseFixtures.reading("c1", T.plusSeconds(10), 120);
            GlucoseReading meter = glucose.normalize(CSV, new com.repocare.backend.glucose.normalize.RawGlucoseRecord(
                    raw.sourceRecordId(), raw.value(), raw.unit(), raw.timestamp(), null, null,
                    com.repocare.backend.glucose.model.MeasurementType.METER, null), NOW).value();

            List<ReconciledReading> results = reconciler.reconcileReadings(List.of(cgm, meter));

            assertThat(results).hasSize(2).allMatch(r -> r.glucose().match() == Match.SINGLE_SOURCE)
                    .allMatch(r -> r.glucose().counted());
        }

        @Test
        void nearbyReadingsWithDifferentValuesAreAmbiguousNeverMergedAndNotConfirmed() {
            List<ReconciledReading> results = reconciler.reconcileReadings(List.of(
                    reading(NIGHTSCOUT, "n1", T, 120), reading(CSV, "c1", T.plusSeconds(30), 135)));

            assertThat(results).hasSize(2)
                    .allMatch(r -> r.glucose().match() == Match.AMBIGUOUS_ACROSS_SOURCES && !r.glucose().counted());
        }

        @Test
        void readingsBeyondTheToleranceOrFromOneSourceAreNeverPaired() {
            assertThat(reconciler.reconcileReadings(List.of(reading(NIGHTSCOUT, "n1", T, 120),
                    reading(CSV, "c1", T.plusSeconds(61), 120))))
                    .allMatch(r -> r.glucose().match() == Match.SINGLE_SOURCE && r.glucose().counted());
            assertThat(reconciler.reconcileReadings(List.of(reading(NIGHTSCOUT, "n1", T, 120),
                    reading(NIGHTSCOUT, "n2", T.plusSeconds(30), 120))))
                    .allMatch(r -> r.glucose().match() == Match.SINGLE_SOURCE && r.glucose().counted());
        }

        @Test
        void aReadingExcludedInItsOwnSourceIsNeverCountedOrPaired() {
            GlucoseReading conflicted = reading(CSV, "c1", T, 120).withConflict(reading(CSV, "c1", T, 140), NOW);
            List<ReconciledReading> results = reconciler.reconcileReadings(List.of(
                    reading(NIGHTSCOUT, "n1", T, 120), conflicted));

            assertThat(results).allMatch(r -> r.glucose().match() == Match.SINGLE_SOURCE);
            assertThat(results).filteredOn(r -> r.glucose().counted()).hasSize(1);
        }
    }

    @Nested
    class TreatmentsAreOneToOne {

        @Test
        void twoEqualBolusesInBothSourcesStayTwoDoses() {
            List<ReconciledTreatment> results = reconciler.reconcileTreatments(List.of(
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n1", T, 0.4, null)),
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n2", T.plusSeconds(30), 0.4, null)),
                    event(CSV, GlucoseFixtures.bolus(null, T.plusSeconds(2), 0.4, null)),
                    event(CSV, GlucoseFixtures.bolus(null, T.plusSeconds(32), 0.4, null))));

            assertThat(results).allMatch(r -> r.insulin().match() == Match.SAME_ACROSS_SOURCES);
            assertThat(countedInsulin(results)).isEqualTo(0.8);
            // Every counterpart is used exactly once.
            assertThat(results.stream().map(r -> r.insulin().counterpart()).toList()).doesNotHaveDuplicates();
        }

        @Test
        void aDoseMissingFromOneSourceIsStillCountedNotAbsorbedByItsNeighbour() {
            // Two real boluses 30 s apart in Nightscout; the CSV has only the first. Both doses must still count.
            List<ReconciledTreatment> results = reconciler.reconcileTreatments(List.of(
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n1", T, 0.4, null)),
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n2", T.plusSeconds(30), 0.4, null)),
                    event(CSV, GlucoseFixtures.bolus(null, T.plusSeconds(1), 0.4, null))));

            assertThat(countedInsulin(results)).isEqualTo(0.8);
            assertThat(results).filteredOn(r -> r.insulin().match() == Match.SINGLE_SOURCE).singleElement()
                    .satisfies(r -> assertThat(r.event().sourceRecordId()).isEqualTo("n2"));
        }

        @Test
        void eventsOfOneSourceAtTheSameTimeAreNeverPairedWithEachOther() {
            List<ReconciledTreatment> results = reconciler.reconcileTreatments(List.of(
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n1", T, 0.4, null)),
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n2", T, 0.4, null))));

            assertThat(results).allMatch(r -> r.insulin().match() == Match.SINGLE_SOURCE && r.insulin().counted());
        }

        @Test
        void equalTimestampsAloneNeverMakeTwoTreatmentsTheSameDose() {
            List<ReconciledTreatment> results = reconciler.reconcileTreatments(List.of(
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n1", T, 0.4, null)),
                    event(CSV, GlucoseFixtures.carbs(null, T, 30))));

            assertThat(results).allMatch(r -> (r.insulin() == null || r.insulin().match() == Match.SINGLE_SOURCE)
                    && (r.carbs() == null || r.carbs().match() == Match.SINGLE_SOURCE));
            assertThat(countedInsulin(results)).isEqualTo(0.4);
            assertThat(countedCarbs(results)).isEqualTo(30.0);
        }

        @Test
        void differentAmountsAreAmbiguousNotCollapsedAndOutsideConfirmedTotals() {
            List<ReconciledTreatment> results = reconciler.reconcileTreatments(List.of(
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n1", T, 2.0, null)),
                    event(CSV, GlucoseFixtures.bolus(null, T.plusSeconds(10), 2.5, null))));

            assertThat(results).hasSize(2).allMatch(r -> r.insulin().match() == Match.AMBIGUOUS_ACROSS_SOURCES
                    && !r.insulin().counted());
            assertThat(countedInsulin(results)).isZero();
        }

        @Test
        void equalAmountsPairBeforeACloserDifferentOne() {
            // CSV 0.5 U is closer in time, but the equal 0.4 U is the stronger evidence.
            List<ReconciledTreatment> results = reconciler.reconcileTreatments(List.of(
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n1", T, 0.4, null)),
                    event(CSV, GlucoseFixtures.bolus(null, T.plusSeconds(5), 0.5, null)),
                    event(CSV, GlucoseFixtures.bolus(null, T.plusSeconds(40), 0.4, null))));

            assertThat(countedInsulin(results)).isEqualTo(0.9);
            assertThat(results).filteredOn(r -> r.event().insulinUnits() == 0.5).singleElement()
                    .satisfies(r -> assertThat(r.insulin().match()).isEqualTo(Match.SINGLE_SOURCE));
        }

        @Test
        void aCombinedMealBolusMatchesSplitCsvRowsComponentByComponent() {
            // Nightscout: one meal bolus with 45 g and 4.5 U. CSV: a bolus row and a carbohydrate row.
            List<ReconciledTreatment> results = reconciler.reconcileTreatments(List.of(
                    event(NIGHTSCOUT, mealBolus("n1", T, 45, 4.5)),
                    event(CSV, GlucoseFixtures.bolus(null, T.plusSeconds(3), 4.5, null)),
                    event(CSV, GlucoseFixtures.carbs(null, T.plusSeconds(3), 45))));

            assertThat(countedInsulin(results)).isEqualTo(4.5);
            assertThat(countedCarbs(results)).isEqualTo(45.0);
            ReconciledTreatment meal = results.stream().filter(r -> NIGHTSCOUT.equals(r.event().source()))
                    .findFirst().orElseThrow();
            assertThat(meal.insulin().match()).isEqualTo(Match.SAME_ACROSS_SOURCES);
            assertThat(meal.carbs().match()).isEqualTo(Match.SAME_ACROSS_SOURCES);
            assertThat(meal.insulin().counted()).isTrue();
            assertThat(meal.carbs().counted()).isTrue();
        }

        @Test
        void theResultDoesNotDependOnInputOrder() {
            List<TreatmentEvent> events = new ArrayList<>(List.of(
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n1", T, 0.4, null)),
                    event(NIGHTSCOUT, GlucoseFixtures.bolus("n2", T.plusSeconds(30), 0.4, null)),
                    event(NIGHTSCOUT, mealBolus("n3", T.plusSeconds(200), 30, 3.0)),
                    event(CSV, GlucoseFixtures.bolus(null, T.plusSeconds(1), 0.4, null)),
                    event(CSV, GlucoseFixtures.bolus(null, T.plusSeconds(29), 0.5, null)),
                    event(CSV, GlucoseFixtures.carbs(null, T.plusSeconds(201), 30))));
            List<String> expected = summary(reconciler.reconcileTreatments(events));
            Random random = new Random(11);
            for (int i = 0; i < 20; i++) {
                Collections.shuffle(events, random);
                assertThat(summary(reconciler.reconcileTreatments(events))).isEqualTo(expected);
            }
        }

        private List<String> summary(List<ReconciledTreatment> results) {
            return results.stream().map(r -> r.event().recordKey() + ":" + describe(r.insulin()) + ":"
                    + describe(r.carbs())).toList();
        }

        private String describe(Fact fact) {
            return fact == null ? "-" : fact.match() + "/" + fact.counted() + "/" + Objects.toString(fact.counterpart());
        }
    }
}
