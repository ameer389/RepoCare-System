package com.repocare.backend.glucose.analytics;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Deterministic CGM metrics over one half-open window {@code [from, to)} (docs/GLUCOSE_INTELLIGENCE_PHASE5.md §3).
 * Pure: no storage, no clock. All values are unrounded; clients round for display only.
 *
 * <ul>
 *   <li>Mean, population SD, CV = 100·SD/mean and GMI = 3.31 + 0.02392·mean are SAMPLE-based: each reading counts
 *       once. This is valid for regularly spaced CGM; {@link Cadence#regular()} says whether it held.</li>
 *   <li>Range percentages are reported twice: sample-based (share of readings) and time-weighted (each reading stands
 *       for the time until the next one, capped at one cadence, so a gap contributes nothing and denser readings do
 *       not count extra).</li>
 *   <li>Coverage counts distinct cadence slots that hold a reading, over the slots between {@code from} and
 *       {@code measureEnd} (the end of what could have been observed: never unobserved future time).</li>
 * </ul>
 */
public final class CgmMetrics {

    /** One CGM value. */
    public record Sample(Instant at, double mgDl) {
    }

    public enum Band {
        VERY_LOW, LOW, IN_RANGE, HIGH, VERY_HIGH;

        public static Band of(double mgDl) {
            if (mgDl < AnalyticsPolicy.VERY_LOW_BELOW) {
                return VERY_LOW;
            }
            if (mgDl < AnalyticsPolicy.LOW_BELOW) {
                return LOW;
            }
            if (mgDl <= AnalyticsPolicy.IN_RANGE_MAX) {
                return IN_RANGE;
            }
            if (mgDl <= AnalyticsPolicy.HIGH_MAX) {
                return HIGH;
            }
            return VERY_HIGH;
        }
    }

    /**
     * @param interval measured (median) interval between consecutive readings, or the default when not measurable
     * @param measured {@code false} when fewer than two readings exist
     * @param regular  at least 90% of the non-gap intervals are within 30 s of {@link #interval()}
     */
    public record Cadence(Duration interval, boolean measured, boolean regular) {
    }

    public record Gap(Instant from, Instant to, double minutes) {
    }

    public record Coverage(int expectedSlots, int filledSlots, double percent, double gapMinutes, List<Gap> gaps) {
    }

    /** @param readings sample count; {@code minutes} time-weighted duration in this band */
    public record BandShare(Band band, int readings, double samplePercent, double minutes, double timePercent) {
    }

    /**
     * Statistics of one window. Statistic fields are {@code null} without readings.
     *
     * @param measureEnd end of the observable part of the window ({@code <= to})
     */
    public record Summary(Instant from, Instant to, Instant measureEnd, int readings, Double meanMgDl, Double sdMgDl,
            Double cvPercent, Double gmiPercent, Double minMgDl, Double maxMgDl, Coverage coverage,
            List<BandShare> bands) {

        public BandShare band(Band band) {
            return bands.get(band.ordinal());
        }

        /** Sample-based time in range (70–180 mg/dL inclusive), percent. */
        public double tirPercent() {
            return band(Band.IN_RANGE).samplePercent();
        }

        public double tbrPercent() {
            return band(Band.VERY_LOW).samplePercent() + band(Band.LOW).samplePercent();
        }

        public double tarPercent() {
            return band(Band.HIGH).samplePercent() + band(Band.VERY_HIGH).samplePercent();
        }
    }

    private final AnalyticsPolicy policy;

    public CgmMetrics(AnalyticsPolicy policy) {
        this.policy = policy;
    }

    /** Median interval of consecutive distinct readings, clamped to 1–15 minutes. */
    public Cadence cadence(List<Sample> samples) {
        List<Long> intervals = new ArrayList<>();
        for (int i = 1; i < samples.size(); i++) {
            long seconds = Duration.between(samples.get(i - 1).at(), samples.get(i).at()).getSeconds();
            if (seconds > 0) {
                intervals.add(seconds);
            }
        }
        if (intervals.isEmpty()) {
            return new Cadence(policy.defaultCadence(), false, false);
        }
        long[] sorted = intervals.stream().mapToLong(Long::longValue).sorted().toArray();
        long median = sorted[(sorted.length - 1) / 2];
        long clamped = Math.max(60, Math.min(900, median));
        Duration interval = Duration.ofSeconds(clamped);
        long gapSeconds = gapThreshold(interval).getSeconds();
        int nonGap = 0;
        int onCadence = 0;
        for (long seconds : intervals) {
            if (seconds > gapSeconds) {
                continue;
            }
            nonGap++;
            if (Math.abs(seconds - clamped) <= 30) {
                onCadence++;
            }
        }
        boolean regular = nonGap > 0 && onCadence >= 0.9 * nonGap;
        return new Cadence(interval, true, regular);
    }

    /** An interval longer than this is a gap: the larger of the policy threshold and three cadences. */
    public Duration gapThreshold(Duration cadence) {
        Duration three = cadence.multipliedBy(3);
        return three.compareTo(policy.gapThreshold()) > 0 ? three : policy.gapThreshold();
    }

    /**
     * @param samples    chronological, distinct instants (only those in {@code [from, to)} are used)
     * @param measureEnd end of the observable window part; clamped to {@code [from, to]}
     * @param cadence    the cadence to measure coverage and time weights with
     */
    public Summary summarize(List<Sample> samples, Instant from, Instant to, Instant measureEnd, Duration cadence) {
        Instant end = measureEnd.isBefore(from) ? from : measureEnd.isAfter(to) ? to : measureEnd;
        List<Sample> window = new ArrayList<>();
        for (Sample sample : samples) {
            if (!sample.at().isBefore(from) && sample.at().isBefore(to)) {
                window.add(sample);
            }
        }
        long cadenceMillis = cadence.toMillis();
        int n = window.size();
        int[] counts = new int[Band.values().length];
        double[] millis = new double[Band.values().length];
        double sum = 0;
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            Sample sample = window.get(i);
            Band band = Band.of(sample.mgDl());
            counts[band.ordinal()]++;
            Instant next = i + 1 < n ? window.get(i + 1).at() : to;
            millis[band.ordinal()] += Math.min(cadenceMillis, Duration.between(sample.at(), next).toMillis());
            sum += sample.mgDl();
            min = Math.min(min, sample.mgDl());
            max = Math.max(max, sample.mgDl());
        }
        double totalMillis = Arrays.stream(millis).sum();
        List<BandShare> bands = new ArrayList<>();
        for (Band band : Band.values()) {
            bands.add(new BandShare(band, counts[band.ordinal()], n == 0 ? 0 : 100.0 * counts[band.ordinal()] / n,
                    millis[band.ordinal()] / 60000.0,
                    totalMillis == 0 ? 0 : 100.0 * millis[band.ordinal()] / totalMillis));
        }
        Coverage coverage = coverage(window, from, end, cadence);
        if (n == 0) {
            return new Summary(from, to, end, 0, null, null, null, null, null, null, coverage, List.copyOf(bands));
        }
        double mean = sum / n;
        double squares = 0;
        for (Sample sample : window) {
            squares += (sample.mgDl() - mean) * (sample.mgDl() - mean);
        }
        double sd = Math.sqrt(squares / n);
        return new Summary(from, to, end, n, mean, sd, 100.0 * sd / mean, gmi(mean), min, max, coverage,
                List.copyOf(bands));
    }

    /** Glucose Management Indicator, percent (Bergenstal et al. 2018), from mean glucose in mg/dL. */
    public static double gmi(double meanMgDl) {
        return 3.31 + 0.02392 * meanMgDl;
    }

    private Coverage coverage(List<Sample> window, Instant from, Instant end, Duration cadence) {
        long cadenceMillis = cadence.toMillis();
        long span = Duration.between(from, end).toMillis();
        int expected = (int) ((span + cadenceMillis - 1) / cadenceMillis);
        Set<Long> slots = new HashSet<>();
        for (Sample sample : window) {
            if (sample.at().isBefore(end)) {
                slots.add(Duration.between(from, sample.at()).toMillis() / cadenceMillis);
            }
        }
        long gapMillis = gapThreshold(cadence).toMillis();
        List<Gap> gaps = new ArrayList<>();
        // Points: the window start, every reading, the measure end. An interval longer than the threshold is a gap.
        Instant previous = from;
        for (Sample sample : window) {
            if (!sample.at().isBefore(end)) {
                break;
            }
            if (Duration.between(previous, sample.at()).toMillis() > gapMillis) {
                gaps.add(gap(previous, sample.at()));
            }
            previous = sample.at();
        }
        if (Duration.between(previous, end).toMillis() > gapMillis) {
            gaps.add(gap(previous, end));
        }
        double gapMinutes = gaps.stream().mapToDouble(Gap::minutes).sum();
        int filled = Math.min(slots.size(), expected);
        return new Coverage(expected, filled, expected == 0 ? 0 : 100.0 * filled / expected, gapMinutes,
                List.copyOf(gaps));
    }

    private static Gap gap(Instant from, Instant to) {
        return new Gap(from, to, Duration.between(from, to).toMillis() / 60000.0);
    }
}
