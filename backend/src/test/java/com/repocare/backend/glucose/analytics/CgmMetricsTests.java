package com.repocare.backend.glucose.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.repocare.backend.glucose.analytics.CgmMetrics.Band;
import com.repocare.backend.glucose.analytics.CgmMetrics.Cadence;
import com.repocare.backend.glucose.analytics.CgmMetrics.Gap;
import com.repocare.backend.glucose.analytics.CgmMetrics.Sample;
import com.repocare.backend.glucose.analytics.CgmMetrics.Summary;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Exact synthetic checks of the pure CGM metrics. */
class CgmMetricsTests {

    private static final Instant T0 = Instant.parse("2026-03-01T00:00:00Z");
    private static final Duration FIVE = Duration.ofMinutes(5);
    private final CgmMetrics metrics = new CgmMetrics(AnalyticsPolicy.DEFAULT);

    private static Sample at(long minutes, double mgDl) {
        return new Sample(T0.plus(Duration.ofMinutes(minutes)), mgDl);
    }

    private static Instant minute(long minutes) {
        return T0.plus(Duration.ofMinutes(minutes));
    }

    @Test
    void bandBoundariesAreDisjointAndFollowTheConsensus() {
        assertThat(Band.of(53.9)).isEqualTo(Band.VERY_LOW);
        assertThat(Band.of(54)).isEqualTo(Band.LOW);
        assertThat(Band.of(69.9)).isEqualTo(Band.LOW);
        assertThat(Band.of(70)).isEqualTo(Band.IN_RANGE);
        assertThat(Band.of(180)).isEqualTo(Band.IN_RANGE);
        assertThat(Band.of(180.1)).isEqualTo(Band.HIGH);
        assertThat(Band.of(250)).isEqualTo(Band.HIGH);
        assertThat(Band.of(250.1)).isEqualTo(Band.VERY_HIGH);
    }

    @Test
    void exactStatisticsUsePopulationSdAndTheGmiFormula() {
        List<Sample> samples = List.of(at(0, 100), at(5, 200));
        Summary summary = metrics.summarize(samples, minute(0), minute(10), minute(10), FIVE);

        assertThat(summary.readings()).isEqualTo(2);
        assertThat(summary.meanMgDl()).isEqualTo(150.0);
        assertThat(summary.sdMgDl()).isEqualTo(50.0);
        assertThat(summary.cvPercent()).isCloseTo(100.0 / 3, within(1e-12));
        assertThat(summary.gmiPercent()).isCloseTo(3.31 + 0.02392 * 150, within(1e-12));
        assertThat(CgmMetrics.gmi(154)).isCloseTo(6.99368, within(1e-12));
        assertThat(summary.minMgDl()).isEqualTo(100.0);
        assertThat(summary.maxMgDl()).isEqualTo(200.0);
    }

    @Test
    void everyBoundaryValueLandsInExactlyOneRange() {
        double[] values = {53, 54, 69, 70, 180, 181, 250, 251};
        List<Sample> samples = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            samples.add(at(5L * i, values[i]));
        }
        Summary summary = metrics.summarize(samples, minute(0), minute(40), minute(40), FIVE);

        assertThat(summary.bands()).extracting(CgmMetrics.BandShare::readings).containsExactly(1, 2, 2, 2, 1);
        assertThat(summary.tirPercent()).isEqualTo(25.0);
        assertThat(summary.tbrPercent()).isEqualTo(37.5);
        assertThat(summary.tarPercent()).isEqualTo(37.5);
        assertThat(summary.bands()).extracting(CgmMetrics.BandShare::samplePercent).containsExactly(12.5, 25.0,
                25.0, 25.0, 12.5);
    }

    @Test
    void timeWeightingCapsEachReadingAtOneCadenceSoDenseReadingsDoNotCountExtra() {
        // Five low readings one minute apart, then one high reading: 5/6 of samples but half of the time.
        List<Sample> samples = List.of(at(0, 60), at(1, 60), at(2, 60), at(3, 60), at(4, 60), at(5, 200));
        Summary summary = metrics.summarize(samples, minute(0), minute(10), minute(10), FIVE);

        assertThat(summary.band(Band.LOW).samplePercent()).isCloseTo(500.0 / 6, within(1e-12));
        assertThat(summary.band(Band.LOW).minutes()).isEqualTo(5.0);
        assertThat(summary.band(Band.HIGH).minutes()).isEqualTo(5.0);
        assertThat(summary.band(Band.LOW).timePercent()).isEqualTo(50.0);
        assertThat(summary.band(Band.HIGH).timePercent()).isEqualTo(50.0);
    }

    @Test
    void aGapContributesNoTimeAndIsReported() {
        List<Sample> samples = List.of(at(0, 100), at(5, 100), at(10, 100), at(40, 100), at(45, 100),
                at(50, 100), at(55, 100));
        Summary summary = metrics.summarize(samples, minute(0), minute(60), minute(60), FIVE);

        assertThat(summary.coverage().expectedSlots()).isEqualTo(12);
        assertThat(summary.coverage().filledSlots()).isEqualTo(7);
        assertThat(summary.coverage().percent()).isCloseTo(700.0 / 12, within(1e-12));
        assertThat(summary.coverage().gaps()).containsExactly(new Gap(minute(10), minute(40), 30.0));
        assertThat(summary.band(Band.IN_RANGE).minutes()).isEqualTo(35.0);
    }

    @Test
    void anIntervalOfExactlyTheThresholdIsNotAGap() {
        List<Sample> samples = List.of(at(0, 100), at(15, 100), at(31, 100));
        Summary summary = metrics.summarize(samples, minute(0), minute(35), minute(35), FIVE);

        assertThat(summary.coverage().gaps()).containsExactly(new Gap(minute(15), minute(31), 16.0));
    }

    @Test
    void leadingAndTrailingMissingDataAreGapsButUnobservedTimeIsNotCounted() {
        List<Sample> samples = List.of(at(20, 100), at(25, 100), at(30, 100));
        // The window is two hours but observation ended at 60 minutes: only 12 slots are expected.
        Summary summary = metrics.summarize(samples, minute(0), minute(120), minute(60), FIVE);

        assertThat(summary.measureEnd()).isEqualTo(minute(60));
        assertThat(summary.coverage().expectedSlots()).isEqualTo(12);
        assertThat(summary.coverage().filledSlots()).isEqualTo(3);
        assertThat(summary.coverage().gaps()).containsExactly(new Gap(minute(0), minute(20), 20.0),
                new Gap(minute(30), minute(60), 30.0));
        assertThat(summary.coverage().gapMinutes()).isEqualTo(50.0);
    }

    @Test
    void zeroReadingsGiveNoStatisticsAndOneReadingGivesZeroSpread() {
        Summary none = metrics.summarize(List.of(), minute(0), minute(60), minute(60), FIVE);
        assertThat(none.readings()).isZero();
        assertThat(none.meanMgDl()).isNull();
        assertThat(none.gmiPercent()).isNull();
        assertThat(none.coverage().percent()).isZero();
        assertThat(none.coverage().gaps()).containsExactly(new Gap(minute(0), minute(60), 60.0));
        assertThat(none.bands()).allSatisfy(b -> assertThat(b.samplePercent()).isZero());

        Summary one = metrics.summarize(List.of(at(0, 123)), minute(0), minute(60), minute(60), FIVE);
        assertThat(one.meanMgDl()).isEqualTo(123.0);
        assertThat(one.sdMgDl()).isZero();
        assertThat(one.cvPercent()).isZero();
        assertThat(metrics.cadence(List.of(at(0, 123))).measured()).isFalse();
    }

    @Test
    void theWindowIsHalfOpen() {
        List<Sample> samples = List.of(at(-1, 400), at(0, 100), at(55, 100), at(60, 400));
        Summary summary = metrics.summarize(samples, minute(0), minute(60), minute(60), FIVE);

        assertThat(summary.readings()).isEqualTo(2);
        assertThat(summary.maxMgDl()).isEqualTo(100.0);
    }

    @Test
    void cadenceIsTheMedianIntervalAndIrregularSpacingIsFlagged() {
        List<Sample> regular = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            regular.add(at(5L * i, 100));
        }
        Cadence five = metrics.cadence(regular);
        assertThat(five.interval()).isEqualTo(FIVE);
        assertThat(five.measured()).isTrue();
        assertThat(five.regular()).isTrue();

        List<Sample> irregular = new ArrayList<>();
        long t = 0;
        for (int i = 0; i < 20; i++) {
            irregular.add(at(t, 100));
            t += i % 2 == 0 ? 1 : 9;
        }
        assertThat(metrics.cadence(irregular).regular()).isFalse();

        List<Sample> oneMinute = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            oneMinute.add(at(i, 100));
        }
        assertThat(metrics.cadence(oneMinute).interval()).isEqualTo(Duration.ofMinutes(1));
        assertThat(metrics.gapThreshold(Duration.ofMinutes(10))).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    void policyBlocksMustDivideTheDay() {
        assertThatThrownBy(() -> new AnalyticsPolicy(FIVE, Duration.ofMinutes(15), 14, 70, Duration.ofMinutes(15),
                Duration.ofMinutes(15), 250, 70, 5, 70, 5, 3, 0.25)).isInstanceOf(IllegalArgumentException.class);
    }
}
