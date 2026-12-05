package com.repocare.backend.glucose.meals;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.glucose.analytics.CgmMetrics.Sample;
import com.repocare.backend.glucose.meals.MealModels.ContextAnswer;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.ContextStatus;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Exclusion;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Intake;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.IntakeKind;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.MeasurementStatus;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Milestone;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.MilestoneStatus;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Result;
import com.repocare.backend.glucose.meals.MealResponseAnalyzer.Series;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseSource;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

/** Exact synthetic checks of the four-hour response. All values are synthetic. */
class MealResponseAnalyzerTests {

    private static final Instant T0 = Instant.parse("2026-03-01T12:00:00Z");
    private static final GlucoseSource NS = new GlucoseSource(GlucoseProvider.NIGHTSCOUT, "site-1");
    private static final GlucoseSource CSV = new GlucoseSource(GlucoseProvider.CARELINK_CSV, "csv-1");
    private final MealResponseAnalyzer analyzer = new MealResponseAnalyzer(MealPolicy.DEFAULT);

    /** 120 before the meal, +1 mg/dL per minute to 210 at 90 min, then -0.5 per minute (135 at 240 min). */
    private static double curve(int minute) {
        if (minute <= 0) {
            return 120;
        }
        return minute <= 90 ? 120 + minute : 210 - (minute - 90) * 0.5;
    }

    private static Instant at(long minutes) {
        return T0.plus(Duration.ofMinutes(minutes));
    }

    /** Five-minute samples from {@code fromMinute} to {@code toMinute} inclusive; {@code null} values are gaps. */
    private static List<Sample> samples(int fromMinute, int toMinute, IntFunction<Double> value) {
        List<Sample> samples = new ArrayList<>();
        for (int m = fromMinute; m <= toMinute; m += 5) {
            Double v = value.apply(m);
            if (v != null) {
                samples.add(new Sample(at(m), v));
            }
        }
        return samples;
    }

    private static Series series(GlucoseSource source, List<Sample> samples, Instant observed) {
        return new Series(source, samples, observed);
    }

    private Result analyze(List<Sample> samples, Instant now, List<Intake> intakes, ContextAnswer answer) {
        return analyzer.analyze(T0, now, List.of(series(NS, samples, now)), intakes, answer);
    }

    private Result complete(List<Intake> intakes, ContextAnswer answer) {
        return analyze(samples(-60, 300, m -> curve(m)), at(300), intakes, answer);
    }

    @Test
    void exactBaselineMilestonesPeakAndDeltas() {
        Result result = complete(List.of(), null);

        assertThat(result.measurement()).isEqualTo(MeasurementStatus.AVAILABLE);
        assertThat(result.source()).isEqualTo(NS);
        assertThat(result.baseline().mgDl()).isEqualTo(120.0);
        assertThat(result.baseline().offsetMinutes()).isZero();
        assertThat(result.milestones()).extracting(m -> m.sample().mgDl()).containsExactly(180.0, 195.0, 165.0,
                135.0);
        assertThat(result.milestones()).extracting(Milestone::deltaMgDl).containsExactly(60.0, 75.0, 45.0, 15.0);
        assertThat(result.milestones()).allSatisfy(m -> assertThat(m.comparable()).isTrue());
        assertThat(result.full().peak().mgDl()).isEqualTo(210.0);
        assertThat(result.full().peak().offsetMinutes()).isEqualTo(90.0);
        assertThat(result.full().peakDelta()).isEqualTo(90.0);
        assertThat(result.full().low().mgDl()).isEqualTo(120.0);
        assertThat(result.full().coveragePercent()).isEqualTo(100.0);
        assertThat(result.preTrendMgDl()).isEqualTo(0.0);
        assertThat(result.context()).isEqualTo(ContextStatus.NO_KNOWN_OVERLAP);
        assertThat(result.userReportedNoAdditionalFood()).isFalse();
        assertThat(result.usable()).isNull();
        assertThat(result.completeAndClean()).isTrue();
    }

    @Test
    void toleranceEdgesAreInclusiveAndNothingOutsideIsUsed() {
        List<Sample> samples = List.of(new Sample(at(-15), 100), new Sample(at(70), 150),
                new Sample(T0.plus(Duration.ofMinutes(130)).plusSeconds(1), 160));
        Result result = analyze(samples, at(300), List.of(), null);

        assertThat(result.baseline().mgDl()).isEqualTo(100.0);
        assertThat(result.baseline().offsetMinutes()).isEqualTo(-15.0);
        assertThat(result.milestones().get(0).status()).isEqualTo(MilestoneStatus.AVAILABLE);
        assertThat(result.milestones().get(0).sample().offsetMinutes()).isEqualTo(70.0);
        assertThat(result.milestones().get(1).status()).isEqualTo(MilestoneStatus.MISSING);

        Result noBaseline = analyze(List.of(new Sample(at(-15).minusSeconds(1), 100), new Sample(at(60), 150)),
                at(300), List.of(), null);
        assertThat(noBaseline.baseline()).isNull();
        assertThat(noBaseline.milestones().get(0).exclusion()).isEqualTo(Exclusion.NO_BASELINE);
        assertThat(noBaseline.measurementReasons()).contains("NO_BASELINE", "LOW_COVERAGE");
    }

    @Test
    void theNearestReadingWinsAndATieKeepsTheEarlierOne() {
        List<Sample> samples = new ArrayList<>(samples(-10, 50, m -> 120.0));
        samples.add(new Sample(at(57), 140));
        samples.add(new Sample(at(63), 160));
        Result result = analyze(samples, at(300), List.of(), null);
        assertThat(result.milestones().get(0).sample().mgDl()).isEqualTo(140.0);
    }

    @Test
    void anOpenWindowIsPartialAndFutureMilestonesStayPending() {
        Result result = analyze(samples(-60, 90, m -> curve(m)), at(90), List.of(), null);

        assertThat(result.measurement()).isEqualTo(MeasurementStatus.PARTIAL);
        assertThat(result.milestones()).extracting(Milestone::status).containsExactly(MilestoneStatus.AVAILABLE,
                MilestoneStatus.PENDING, MilestoneStatus.PENDING, MilestoneStatus.PENDING);

        // Observed to 65 min: a closer +1h reading could still come, so +1h is pending, not substituted.
        Result early = analyze(samples(-60, 65, m -> curve(m)), at(65), List.of(), null);
        assertThat(early.milestones().get(0).status()).isEqualTo(MilestoneStatus.PENDING);

        Result awaiting = analyze(samples(-60, 0, m -> curve(m)), at(20), List.of(), null);
        assertThat(awaiting.measurement()).isEqualTo(MeasurementStatus.AWAITING_DATA);
        assertThat(awaiting.baseline().mgDl()).isEqualTo(120.0);
    }

    @Test
    void aCompletedWindowWithLittleDataIsInsufficientWithoutInventingValues() {
        Result result = analyze(samples(-60, 60, m -> curve(m)), at(300), List.of(), null);

        assertThat(result.measurement()).isEqualTo(MeasurementStatus.INSUFFICIENT);
        assertThat(result.measurementReasons()).containsExactly("LOW_COVERAGE");
        assertThat(result.milestones().get(0).status()).isEqualTo(MilestoneStatus.AVAILABLE);
        assertThat(result.milestones().subList(1, 4)).allSatisfy(m -> {
            assertThat(m.status()).isEqualTo(MilestoneStatus.MISSING);
            assertThat(m.sample()).isNull();
        });

        Result nothing = analyze(List.of(), at(300), List.of(), null);
        assertThat(nothing.source()).isNull();
        assertThat(nothing.measurement()).isEqualTo(MeasurementStatus.INSUFFICIENT);
    }

    @Test
    void aGapAroundAMilestoneMakesItMissingAndNotInterpolated() {
        Result result = analyze(samples(-60, 300, m -> m > 100 && m < 140 ? null : curve(m)), at(300), List.of(),
                null);
        assertThat(result.milestones().get(1).status()).isEqualTo(MilestoneStatus.MISSING);
        assertThat(result.full().gapCount()).isEqualTo(1);
    }

    @Test
    void aNextMealAtTwoHoursKeepsOnlyTheFirstHourComparable() {
        Result result = complete(List.of(new Intake(at(120), IntakeKind.CONFIRMED_MEAL)), null);

        assertThat(result.context()).isEqualTo(ContextStatus.KNOWN_OVERLAP);
        assertThat(result.nextIntakeAt()).isEqualTo(at(120));
        assertThat(result.milestones()).extracting(Milestone::exclusion).containsExactly(null,
                Exclusion.AFTER_NEXT_INTAKE, Exclusion.AFTER_NEXT_INTAKE, Exclusion.AFTER_NEXT_INTAKE);
        // Every measurement is still shown.
        assertThat(result.milestones()).allSatisfy(m -> assertThat(m.sample()).isNotNull());
        assertThat(result.full().peak().mgDl()).isEqualTo(210.0);
        // The usable segment ends before the next intake: its own peak, labelled with its duration.
        assertThat(result.usable().peak().mgDl()).isEqualTo(210.0);
        assertThat(result.usable().minutes()).isLessThan(120.0);
        assertThat(result.completeAndClean()).isFalse();
    }

    @Test
    void aPeakAfterAnOverlapIsNeverTheIsolatedPeak() {
        Result result = complete(List.of(new Intake(at(60), IntakeKind.CONFIRMED_MEAL)), null);
        assertThat(result.full().peak().mgDl()).isEqualTo(210.0);
        assertThat(result.usable().peak().mgDl()).isEqualTo(175.0);
        assertThat(result.usable().peak().offsetMinutes()).isEqualTo(55.0);
        // A reading exactly at the next intake is not part of the usable segment.
        assertThat(result.usable().readings()).isEqualTo(12);
    }

    @Test
    void boundariesAtTheNextIntakeAreConservative() {
        // Next intake just after the +2h target: comparable only because target and sample are before it.
        Result after = complete(List.of(new Intake(at(121), IntakeKind.CONFIRMED_MEAL)), null);
        assertThat(after.milestones().get(1).comparable()).isTrue();

        // Next intake just before the target: excluded.
        Result before = complete(List.of(new Intake(at(119), IntakeKind.CONFIRMED_MEAL)), null);
        assertThat(before.milestones().get(1).exclusion()).isEqualTo(Exclusion.AFTER_NEXT_INTAKE);

        // Target before the next intake, but the only nearby reading is after it: excluded.
        List<Sample> samples = samples(-60, 300, m -> m >= 110 && m <= 120 ? null : curve(m));
        samples = new ArrayList<>(samples);
        samples.add(new Sample(at(124), 190));
        samples.sort((a, b) -> a.at().compareTo(b.at()));
        Result sampleAfter = analyze(samples, at(300), List.of(new Intake(at(122), IntakeKind.CONFIRMED_MEAL)),
                null);
        assertThat(sampleAfter.milestones().get(1).sample().offsetMinutes()).isEqualTo(124.0);
        assertThat(sampleAfter.milestones().get(1).exclusion()).isEqualTo(Exclusion.AFTER_NEXT_INTAKE);
    }

    /** Five-minute samples with no reading from +3h50 to +4h05: the +4h milestone selects the +4h10 reading. */
    private static List<Sample> lateFourHourSample() {
        return samples(-60, 300, m -> m >= 230 && m <= 245 ? null : curve(m));
    }

    @Test
    void anIntakeExactlyAtFourHoursExcludesTheFourHourMilestone() {
        for (IntakeKind kind : List.of(IntakeKind.CONFIRMED_MEAL, IntakeKind.POSSIBLE_CARBS)) {
            Result result = complete(List.of(new Intake(at(240), kind)), null);

            assertThat(result.milestones()).extracting(Milestone::exclusion).containsExactly(null, null, null,
                    Exclusion.AFTER_NEXT_INTAKE);
            assertThat(result.milestones().get(3).sample().offsetMinutes()).isEqualTo(240.0);
            assertThat(result.nextIntakeAt()).isEqualTo(at(240));
            assertThat(result.nextIntakeKind()).isEqualTo(kind);
            assertThat(result.context()).isEqualTo(kind == IntakeKind.CONFIRMED_MEAL ? ContextStatus.KNOWN_OVERLAP
                    : ContextStatus.UNKNOWN_CONTEXT);
            assertThat(result.completeAndClean()).isFalse();
            // The four-hour response itself is unchanged: no usable cut, same peak.
            assertThat(result.usable()).isNull();
            assertThat(result.full().to()).isEqualTo(at(240));
            assertThat(result.full().peak().mgDl()).isEqualTo(210.0);
        }
    }

    @Test
    void anIntakeInsideTheToleranceExcludesASampleSelectedAfterIt() {
        for (IntakeKind kind : List.of(IntakeKind.CONFIRMED_MEAL, IntakeKind.POSSIBLE_CARBS)) {
            Result result = analyze(lateFourHourSample(), at(300), List.of(new Intake(at(245), kind)), null);

            Milestone fourHours = result.milestones().get(3);
            assertThat(fourHours.target()).isEqualTo(at(240));
            assertThat(fourHours.sample().offsetMinutes()).isEqualTo(250.0);
            assertThat(fourHours.exclusion()).isEqualTo(Exclusion.AFTER_NEXT_INTAKE);
            assertThat(result.milestones().subList(0, 3)).allSatisfy(m -> assertThat(m.comparable()).isTrue());
            assertThat(result.nextIntakeAt()).isEqualTo(at(245));
            assertThat(result.context()).isEqualTo(kind == IntakeKind.CONFIRMED_MEAL ? ContextStatus.KNOWN_OVERLAP
                    : ContextStatus.UNKNOWN_CONTEXT);
            assertThat(result.completeAndClean()).isFalse();
            assertThat(result.full().to()).isEqualTo(at(240));
        }
    }

    @Test
    void anIntakeAfterTheSelectedSampleLeavesTheWindowClean() {
        for (IntakeKind kind : List.of(IntakeKind.CONFIRMED_MEAL, IntakeKind.POSSIBLE_CARBS)) {
            // Sample at +4h00, intake at +4h05: the target and its sample are both before the intake.
            Result early = complete(List.of(new Intake(at(245), kind)), null);
            assertThat(early.milestones()).allSatisfy(m -> assertThat(m.comparable()).isTrue());
            assertThat(early.context()).isEqualTo(ContextStatus.NO_KNOWN_OVERLAP);
            assertThat(early.nextIntakeAt()).isNull();
            assertThat(early.completeAndClean()).isTrue();

            // Sample at +4h10, intake one second later: still clean.
            Result late = analyze(lateFourHourSample(), at(300),
                    List.of(new Intake(at(250).plusSeconds(1), kind)), null);
            assertThat(late.milestones().get(3).sample().offsetMinutes()).isEqualTo(250.0);
            assertThat(late.milestones()).allSatisfy(m -> assertThat(m.comparable()).isTrue());
            assertThat(late.context()).isEqualTo(ContextStatus.NO_KNOWN_OVERLAP);
            assertThat(late.completeAndClean()).isTrue();
        }
        // At the tolerance edge itself the selected +4h10 sample is at the intake: excluded.
        Result edge = analyze(lateFourHourSample(), at(300),
                List.of(new Intake(at(250), IntakeKind.CONFIRMED_MEAL)), null);
        assertThat(edge.milestones().get(3).exclusion()).isEqualTo(Exclusion.AFTER_NEXT_INTAKE);
    }

    @Test
    void incompleteContextIsUnknownNeverAVerifiedAbsence() {
        Result result = analyzer.analyze(T0, at(300), List.of(series(NS, samples(-60, 300, m -> curve(m)),
                at(300))), List.of(), null, true);
        assertThat(result.measurement()).isEqualTo(MeasurementStatus.AVAILABLE);
        assertThat(result.context()).isEqualTo(ContextStatus.UNKNOWN_CONTEXT);
        assertThat(result.milestones()).allSatisfy(m -> assertThat(m.exclusion()).isEqualTo(
                Exclusion.UNKNOWN_CONTEXT));
        assertThat(result.completeAndClean()).isFalse();
    }

    @Test
    void anEarlierMealMarksEveryMilestoneAsPriorIntake() {
        Result result = complete(List.of(new Intake(at(-120), IntakeKind.CONFIRMED_MEAL)), null);
        assertThat(result.priorIntake()).isTrue();
        assertThat(result.context()).isEqualTo(ContextStatus.KNOWN_OVERLAP);
        assertThat(result.milestones()).allSatisfy(m -> assertThat(m.exclusion()).isEqualTo(
                Exclusion.PRIOR_INTAKE));

        Result possible = complete(List.of(new Intake(at(-120), IntakeKind.POSSIBLE_CARBS)), null);
        assertThat(possible.context()).isEqualTo(ContextStatus.UNKNOWN_CONTEXT);
        assertThat(possible.milestones()).allSatisfy(m -> assertThat(m.comparable()).isFalse());

        Result old = complete(List.of(new Intake(at(-241), IntakeKind.CONFIRMED_MEAL)), null);
        assertThat(old.priorIntake()).isFalse();
        assertThat(old.completeAndClean()).isTrue();
    }

    @Test
    void anUnconfirmedCarbEntryIsAPossibleIntakeNotAConfirmedMeal() {
        Result result = complete(List.of(new Intake(at(170), IntakeKind.POSSIBLE_CARBS)), null);
        assertThat(result.context()).isEqualTo(ContextStatus.UNKNOWN_CONTEXT);
        assertThat(result.nextIntakeKind()).isEqualTo(IntakeKind.POSSIBLE_CARBS);
        assertThat(result.milestones()).extracting(Milestone::comparable).containsExactly(true, true, false,
                false);

        Result sameMeal = complete(List.of(new Intake(at(-3), IntakeKind.POSSIBLE_SAME_MEAL)), null);
        assertThat(sameMeal.context()).isEqualTo(ContextStatus.UNKNOWN_CONTEXT);
        assertThat(sameMeal.priorIntake()).isFalse();
        assertThat(sameMeal.milestones()).allSatisfy(m -> assertThat(m.exclusion()).isEqualTo(
                Exclusion.UNKNOWN_CONTEXT));
    }

    @Test
    void reportedAdditionalFoodWithAnApproximateOrUnknownTime() {
        // Reported at +2h: treated as approximate (30 min earlier), so +2h is no longer comparable.
        Result timed = complete(List.of(new Intake(at(120), IntakeKind.REPORTED_FOOD)),
                ContextAnswer.ADDITIONAL_FOOD);
        assertThat(timed.nextIntakeAt()).isEqualTo(at(90));
        assertThat(timed.milestones()).extracting(Milestone::comparable).containsExactly(true, false, false, false);

        Result unknown = complete(List.of(new Intake(null, IntakeKind.REPORTED_FOOD)),
                ContextAnswer.ADDITIONAL_FOOD);
        assertThat(unknown.unknownTimeIntake()).isTrue();
        assertThat(unknown.context()).isEqualTo(ContextStatus.KNOWN_OVERLAP);
        assertThat(unknown.milestones()).allSatisfy(m -> assertThat(m.exclusion()).isEqualTo(
                Exclusion.UNKNOWN_CONTEXT));
    }

    @Test
    void answersAreKeptApart() {
        Result none = complete(List.of(), ContextAnswer.NO_ADDITIONAL_FOOD);
        assertThat(none.userReportedNoAdditionalFood()).isTrue();
        assertThat(none.context()).isEqualTo(ContextStatus.NO_KNOWN_OVERLAP);
        assertThat(none.completeAndClean()).isTrue();

        Result factor = complete(List.of(), ContextAnswer.OTHER_FACTOR);
        assertThat(factor.context()).isEqualTo(ContextStatus.USER_REPORTED_FACTORS);
        assertThat(factor.userReportedNoAdditionalFood()).isFalse();
        assertThat(factor.milestones()).allSatisfy(m -> assertThat(m.exclusion()).isEqualTo(
                Exclusion.REPORTED_FACTOR));

        Result unsure = complete(List.of(), ContextAnswer.NOT_SURE);
        assertThat(unsure.context()).isEqualTo(ContextStatus.UNKNOWN_CONTEXT);

        // "No additional food" does not hide a recorded overlap.
        Result overlap = complete(List.of(new Intake(at(150), IntakeKind.CONFIRMED_MEAL)),
                ContextAnswer.NO_ADDITIONAL_FOOD);
        assertThat(overlap.context()).isEqualTo(ContextStatus.KNOWN_OVERLAP);
    }

    @Test
    void oneSourceIsSelectedAndNeverSpliced() {
        List<Sample> csv = samples(-60, 300, m -> curve(m));
        List<Sample> ns = samples(-60, 120, m -> 400.0);
        Result result = analyzer.analyze(T0, at(300), List.of(series(NS, ns, at(300)), series(CSV, csv, at(300))),
                List.of(), null);

        assertThat(result.source()).isEqualTo(CSV);
        assertThat(result.excluded()).singleElement().satisfies(e -> {
            assertThat(e.source()).isEqualTo(NS);
            assertThat(e.readings()).isEqualTo(28);
        });
        assertThat(result.curve()).allSatisfy(p -> assertThat(p.mgDl()).isLessThan(400.0));

        // Equal counts: the provider order decides (Nightscout first).
        Result tie = analyzer.analyze(T0, at(300), List.of(series(CSV, csv, at(300)),
                series(NS, samples(-60, 300, m -> 100.0), at(300))), List.of(), null);
        assertThat(tie.source()).isEqualTo(NS);
    }

    @Test
    void sustainedHighsAndLowsUseThePhase5Rule() {
        Result high = analyze(samples(-60, 300, m -> m >= 60 && m < 80 ? 280.0 : 150.0), at(300), List.of(), null);
        assertThat(high.full().sustainedHigh()).isTrue();
        assertThat(high.full().firstHighAt()).isEqualTo(at(60));

        Result brief = analyze(samples(-60, 300, m -> m >= 60 && m < 70 ? 280.0 : 150.0), at(300), List.of(),
                null);
        assertThat(brief.full().sustainedHigh()).isFalse();

        Result low = analyze(samples(-60, 300, m -> m >= 200 && m < 220 ? 60.0 : 150.0), at(300), List.of(), null);
        assertThat(low.full().sustainedLow()).isTrue();
        assertThat(low.full().sustainedHigh()).isFalse();
    }

    @Test
    void milestonesAreElapsedHoursNotClockHours() {
        // 2026-03-08 06:30Z is 01:30 in New York, 30 minutes before the spring-forward change.
        Instant t0 = Instant.parse("2026-03-08T06:30:00Z");
        List<Sample> samples = new ArrayList<>();
        for (int m = -60; m <= 300; m += 5) {
            samples.add(new Sample(t0.plus(Duration.ofMinutes(m)), 140));
        }
        Result result = analyzer.analyze(t0, t0.plus(Duration.ofHours(5)), List.of(series(NS, samples,
                t0.plus(Duration.ofHours(5)))), List.of(), null);
        assertThat(result.milestones()).extracting(Milestone::target).containsExactly(
                Instant.parse("2026-03-08T07:30:00Z"), Instant.parse("2026-03-08T08:30:00Z"),
                Instant.parse("2026-03-08T09:30:00Z"), Instant.parse("2026-03-08T10:30:00Z"));
        assertThat(result.windowEnd()).isEqualTo(Instant.parse("2026-03-08T10:30:00Z"));
    }
}
