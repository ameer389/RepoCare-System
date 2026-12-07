package com.repocare.backend.glucose.meals;

import com.repocare.backend.glucose.analytics.AnalyticsPolicy;
import com.repocare.backend.glucose.analytics.CgmMetrics;
import com.repocare.backend.glucose.analytics.CgmMetrics.Sample;
import com.repocare.backend.glucose.analytics.PatternDetector;
import com.repocare.backend.glucose.analytics.PatternDetector.Episode;
import com.repocare.backend.glucose.analytics.PatternDetector.Kind;
import com.repocare.backend.glucose.model.GlucoseSource;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Deterministic four-hour response of one meal occurrence (shared/api-contracts/glucose-meals.md). Pure: no storage,
 * no clock. Only CGM samples of ONE selected source are used; nothing is interpolated or spliced across sources.
 * Measurement (what was observed) and context (what else may have happened) are reported separately.
 */
public final class MealResponseAnalyzer {

    /** Another intake near this meal. */
    public enum IntakeKind {
        /** Another meal log of the user (confirmed by the user). */
        CONFIRMED_MEAL,
        /** A recorded carbohydrate event not confirmed as any meal (may be a snack or a low treatment). */
        POSSIBLE_CARBS,
        /** An unlinked carbohydrate event so close to this meal that it may be this meal's own entry. */
        POSSIBLE_SAME_MEAL,
        /** Additional food the user reported for this meal ({@code at == null}: time unknown). */
        REPORTED_FOOD
    }

    public record Intake(Instant at, IntakeKind kind) {
    }

    /**
     * One source's countable CGM samples (chronological, distinct instants) and how far it could have observed.
     */
    public record Series(GlucoseSource source, List<Sample> samples, Instant observedThrough) {
    }

    public enum MeasurementStatus {
        /** No reading after the meal yet and the window is still open. */
        AWAITING_DATA,
        /** Some of the window is observed; the rest is pending. */
        PARTIAL,
        /** The whole window is observed with a baseline and enough coverage. */
        AVAILABLE,
        /** The window has ended but the data is not enough (see reasons). */
        INSUFFICIENT
    }

    public enum ContextStatus { NO_KNOWN_OVERLAP, KNOWN_OVERLAP, UNKNOWN_CONTEXT, USER_REPORTED_FACTORS }

    public enum MilestoneStatus { PENDING, AVAILABLE, MISSING }

    /** Why a milestone is not in the primary comparable group. */
    public enum Exclusion {
        PENDING, MISSING, NO_BASELINE, LOW_COVERAGE, PRIOR_INTAKE, REPORTED_FACTOR, UNKNOWN_CONTEXT,
        AFTER_NEXT_INTAKE
    }

    /** A real reading: its time, value and minutes from the meal time (negative before it). */
    public record Point(Instant at, double mgDl, double offsetMinutes) {
    }

    public record Milestone(int hour, Instant target, MilestoneStatus status, Point sample, Double deltaMgDl,
            Exclusion exclusion) {

        public boolean comparable() {
            return exclusion == null;
        }
    }

    /**
     * Observations over {@code [from, to)}.
     *
     * @param firstHighAt start of the first sustained high (above 250 for at least 15 min), or {@code null}
     * @param firstLowAt  start of the first sustained low (below 70 for at least 15 min), or {@code null}
     */
    public record Segment(Instant from, Instant to, double minutes, int readings, Point peak, Double peakDelta,
            Point low, Double lowDelta, double coveragePercent, int gapCount, double gapMinutes, Instant firstHighAt,
            Instant firstHighEnd, Instant firstLowAt, Instant firstLowEnd) {

        public boolean sustainedHigh() {
            return firstHighAt != null;
        }

        public boolean sustainedLow() {
            return firstLowAt != null;
        }
    }

    public record ExcludedSource(GlucoseSource source, int readings) {
    }

    /**
     * @param observedThrough how far the selected source could have observed (never after now)
     * @param usable          the observed part before the next known or possible intake, when one lies inside the
     *                        window; {@code null} otherwise ({@code full} is then the usable segment)
     * @param curve           the selected source's readings from 30 min before the meal to the observed end
     */
    public record Result(GlucoseSource source, List<ExcludedSource> excluded, Instant mealAt, Instant windowEnd,
            Instant observedThrough, MeasurementStatus measurement, List<String> measurementReasons, Point baseline,
            Double preTrendMgDl, List<Milestone> milestones, Segment full, Segment usable, Instant nextIntakeAt,
            IntakeKind nextIntakeKind, boolean priorIntake, boolean unknownTimeIntake, ContextStatus context,
            boolean userReportedNoAdditionalFood, boolean userReportedFactors, List<Point> curve, Duration cadence) {

        public boolean completeAndClean() {
            return measurement == MeasurementStatus.AVAILABLE
                    && milestones.stream().allMatch(Milestone::comparable);
        }
    }

    private final MealPolicy policy;
    private final CgmMetrics metrics = new CgmMetrics(AnalyticsPolicy.DEFAULT);
    private final PatternDetector detector = new PatternDetector(AnalyticsPolicy.DEFAULT);

    public MealResponseAnalyzer(MealPolicy policy) {
        this.policy = policy;
    }

    /**
     * @param mealAt   the user-confirmed meal time
     * @param now      the current time
     * @param series   every source's samples around the meal
     * @param intakes  other intakes from {@code mealAt - priorWindow} to the window end plus the milestone tolerance
     *                 (inclusive; this meal's own linked event excluded by the caller)
     * @param answer   the user's context answer for this meal, or {@code null}
     */
    public Result analyze(Instant mealAt, Instant now, List<Series> series, List<Intake> intakes,
            MealModels.ContextAnswer answer) {
        return analyze(mealAt, now, series, intakes, answer, false);
    }

    /**
     * As {@link #analyze(Instant, Instant, List, List, MealModels.ContextAnswer)}.
     *
     * @param contextIncomplete {@code true} when the caller could not load every other intake around the meal: the
     *                          context is then unknown (every milestone {@code UNKNOWN_CONTEXT}), never a verified
     *                          absence of intake
     */
    public Result analyze(Instant mealAt, Instant now, List<Series> series, List<Intake> intakes,
            MealModels.ContextAnswer answer, boolean contextIncomplete) {
        Instant windowEnd = mealAt.plus(policy.window());
        Series selected = select(series, mealAt, windowEnd);
        List<ExcludedSource> excluded = new ArrayList<>();
        for (Series other : series) {
            int count = count(other.samples(), mealAt.minus(policy.baselineTolerance()), windowEnd);
            if (other != selected && count > 0) {
                excluded.add(new ExcludedSource(other.source(), count));
            }
        }
        List<Sample> samples = selected == null ? List.of() : selected.samples();
        // Without any source nothing was observed; time still passes, so milestones become missing, not pending.
        Instant observed = selected == null ? now : min(selected.observedThrough(), now);
        if (observed.isBefore(mealAt)) {
            observed = mealAt;
        }
        Instant end = min(windowEnd, observed);
        Duration cadence = metrics.cadence(between(samples, mealAt.minus(policy.priorWindow()), end)).interval();

        // ---- context
        // The next intake is searched up to the window end plus the milestone tolerance: the +4h milestone may select
        // a reading up to that late, and such a reading must not be after another intake. The response itself (full
        // segment, peak) still ends at the window end.
        Instant searchEnd = windowEnd.plus(policy.milestoneTolerance());
        Instant next = null;
        IntakeKind nextKind = null;
        boolean prior = false;
        boolean knownOverlap = false;
        boolean unknown = false;
        // Ambiguity that affects the whole window (possible own entry, NOT_SURE, food at an unknown time).
        boolean ambiguous = false;
        boolean unknownTime = false;
        for (Intake intake : intakes) {
            Instant at = intake.at();
            if (intake.kind() == IntakeKind.POSSIBLE_SAME_MEAL) {
                unknown = true;
                ambiguous = true;
                continue;
            }
            if (at == null) {
                unknownTime = true;
                knownOverlap = true;
                continue;
            }
            if (intake.kind() == IntakeKind.REPORTED_FOOD) {
                at = at.minus(policy.approximateMargin());
            }
            boolean known = intake.kind() != IntakeKind.POSSIBLE_CARBS;
            if (!at.isAfter(mealAt) && at.isAfter(mealAt.minus(policy.priorWindow()))) {
                prior = true;
                knownOverlap |= known;
                unknown |= !known;
            } else if (at.isAfter(mealAt) && !at.isAfter(searchEnd)) {
                if (next == null || at.isBefore(next)) {
                    next = at;
                    nextKind = intake.kind();
                }
                if (at.isBefore(windowEnd)) {
                    knownOverlap |= known;
                    unknown |= !known;
                }
            }
        }
        boolean factors = answer == MealModels.ContextAnswer.OTHER_FACTOR;
        if (answer == MealModels.ContextAnswer.NOT_SURE || contextIncomplete) {
            unknown = true;
            ambiguous = true;
        }

        // ---- measurement
        Point baseline = closestAtOrBefore(samples, mealAt, policy.baselineTolerance(), mealAt);
        Double trend = null;
        if (baseline != null) {
            Point earlier = nearest(samples, baseline.at().minus(policy.trendOffset()), policy.milestoneTolerance(),
                    mealAt);
            if (earlier != null && earlier.at().isBefore(baseline.at())) {
                trend = baseline.mgDl() - earlier.mgDl();
            }
        }
        Segment full = segment(samples, mealAt, end, baseline, cadence);
        // The usable segment ends just before the next intake: a reading at that instant is never "unaffected".
        Segment usable = next != null && next.isBefore(end)
                ? segment(samples, mealAt, next.minusNanos(1), baseline, cadence) : null;

        List<Milestone> milestones = new ArrayList<>();
        int hours = (int) policy.window().toHours();
        for (int hour = 1; hour <= hours; hour++) {
            Instant target = mealAt.plus(Duration.ofHours(hour));
            milestones.add(milestone(hour, target, samples, observed, mealAt, baseline, cadence, prior, factors,
                    ambiguous || unknownTime, next));
        }
        if (next != null && !next.isBefore(windowEnd)) {
            // An intake at or just after the window end only matters when it excluded the +4h milestone.
            if (milestones.get(hours - 1).exclusion() == Exclusion.AFTER_NEXT_INTAKE) {
                knownOverlap |= nextKind != IntakeKind.POSSIBLE_CARBS;
                unknown |= nextKind == IntakeKind.POSSIBLE_CARBS;
            } else {
                next = null;
                nextKind = null;
            }
        }
        ContextStatus context = knownOverlap ? ContextStatus.KNOWN_OVERLAP
                : factors ? ContextStatus.USER_REPORTED_FACTORS
                : unknown ? ContextStatus.UNKNOWN_CONTEXT : ContextStatus.NO_KNOWN_OVERLAP;

        int after = count(samples, mealAt.plusNanos(1), end.plusNanos(1));
        List<String> reasons = new ArrayList<>();
        MeasurementStatus measurement;
        if (after == 0 && observed.isBefore(windowEnd)) {
            measurement = MeasurementStatus.AWAITING_DATA;
        } else if (observed.isBefore(windowEnd)) {
            measurement = MeasurementStatus.PARTIAL;
        } else {
            if (after == 0) {
                reasons.add("NO_READINGS");
            }
            if (baseline == null) {
                reasons.add("NO_BASELINE");
            }
            if (full.coveragePercent() < policy.minCoveragePercent()) {
                reasons.add("LOW_COVERAGE");
            }
            measurement = reasons.isEmpty() ? MeasurementStatus.AVAILABLE : MeasurementStatus.INSUFFICIENT;
        }
        List<Point> curve = new ArrayList<>();
        for (Sample sample : between(samples, mealAt.minus(policy.trendOffset()), end.plusNanos(1))) {
            curve.add(point(sample, mealAt));
        }
        return new Result(selected == null ? null : selected.source(), List.copyOf(excluded), mealAt, windowEnd,
                observed, measurement, List.copyOf(reasons), baseline, trend, List.copyOf(milestones), full, usable,
                next, nextKind, prior, unknownTime, context,
                answer == MealModels.ContextAnswer.NO_ADDITIONAL_FOOD, factors, List.copyOf(curve), cadence);
    }

    /** The source with the most readings in the window; ties: provider order, then source id. */
    private static Series select(List<Series> series, Instant mealAt, Instant windowEnd) {
        Series best = null;
        int bestCount = 0;
        List<Series> ordered = new ArrayList<>(series);
        ordered.sort(Comparator.comparing((Series s) -> s.source().provider())
                .thenComparing(s -> s.source().connectionId()));
        for (Series candidate : ordered) {
            int count = count(candidate.samples(), mealAt.minus(Duration.ofMinutes(15)), windowEnd);
            if (count > bestCount) {
                best = candidate;
                bestCount = count;
            }
        }
        return best;
    }

    private Milestone milestone(int hour, Instant target, List<Sample> samples, Instant observed, Instant mealAt,
            Point baseline, Duration cadence, boolean prior, boolean factors, boolean unknown, Instant next) {
        Duration tolerance = policy.milestoneTolerance();
        // A later, closer reading could still arrive: never pick a milestone before its whole tolerance is observed.
        if (observed.isBefore(target.plus(tolerance))) {
            return new Milestone(hour, target, MilestoneStatus.PENDING, null, null, Exclusion.PENDING);
        }
        Point sample = nearest(samples, target, tolerance, mealAt);
        if (sample == null) {
            return new Milestone(hour, target, MilestoneStatus.MISSING, null, null, Exclusion.MISSING);
        }
        Double delta = baseline == null ? null : sample.mgDl() - baseline.mgDl();
        Exclusion exclusion = null;
        double coverage = metrics.summarize(samples, mealAt, target, target, cadence).coverage().percent();
        if (baseline == null) {
            exclusion = Exclusion.NO_BASELINE;
        } else if (coverage < policy.minCoveragePercent()) {
            exclusion = Exclusion.LOW_COVERAGE;
        } else if (prior) {
            exclusion = Exclusion.PRIOR_INTAKE;
        } else if (factors) {
            exclusion = Exclusion.REPORTED_FACTOR;
        } else if (unknown) {
            exclusion = Exclusion.UNKNOWN_CONTEXT;
        } else if (next != null && (!target.isBefore(next) || !sample.at().isBefore(next))) {
            // A target or sample at or after the next intake is never treated as unaffected (boundaries included).
            exclusion = Exclusion.AFTER_NEXT_INTAKE;
        }
        return new Milestone(hour, target, MilestoneStatus.AVAILABLE, sample, delta, exclusion);
    }

    private Segment segment(List<Sample> samples, Instant from, Instant to, Point baseline, Duration cadence) {
        List<Sample> within = between(samples, from, to.plusNanos(1));
        Point peak = null;
        Point low = null;
        for (Sample sample : within) {
            if (peak == null || sample.mgDl() > peak.mgDl()) {
                peak = point(sample, from);
            }
            if (low == null || sample.mgDl() < low.mgDl()) {
                low = point(sample, from);
            }
        }
        CgmMetrics.Coverage coverage = metrics.summarize(samples, from, to, to, cadence).coverage();
        List<Episode> highs = detector.episodes(between(samples, from, to), Kind.HIGH, cadence);
        List<Episode> lows = detector.episodes(between(samples, from, to), Kind.LOW, cadence);
        Double base = baseline == null ? null : baseline.mgDl();
        return new Segment(from, to, Duration.between(from, to).toMillis() / 60000.0, within.size(), peak,
                peak == null || base == null ? null : peak.mgDl() - base, low,
                low == null || base == null ? null : low.mgDl() - base, coverage.percent(),
                coverage.gaps().size(), coverage.gapMinutes(),
                highs.isEmpty() ? null : highs.get(0).start(), highs.isEmpty() ? null : highs.get(0).end(),
                lows.isEmpty() ? null : lows.get(0).start(), lows.isEmpty() ? null : lows.get(0).end());
    }

    private static Point closestAtOrBefore(List<Sample> samples, Instant at, Duration tolerance, Instant mealAt) {
        Point best = null;
        for (Sample sample : samples) {
            if (sample.at().isAfter(at)) {
                break;
            }
            if (!sample.at().isBefore(at.minus(tolerance))) {
                best = point(sample, mealAt);
            }
        }
        return best;
    }

    /** The reading nearest to {@code target} within {@code tolerance}; a tie keeps the earlier reading. */
    private static Point nearest(List<Sample> samples, Instant target, Duration tolerance, Instant mealAt) {
        Sample best = null;
        long bestDistance = Long.MAX_VALUE;
        for (Sample sample : samples) {
            long distance = Math.abs(Duration.between(target, sample.at()).toMillis());
            if (distance <= tolerance.toMillis() && distance < bestDistance) {
                best = sample;
                bestDistance = distance;
            }
        }
        return best == null ? null : point(best, mealAt);
    }

    private static Point point(Sample sample, Instant mealAt) {
        return new Point(sample.at(), sample.mgDl(), Duration.between(mealAt, sample.at()).toMillis() / 60000.0);
    }

    static List<Sample> between(List<Sample> samples, Instant from, Instant to) {
        return samples.stream().filter(s -> !s.at().isBefore(from) && s.at().isBefore(to)).toList();
    }

    private static int count(List<Sample> samples, Instant from, Instant to) {
        return between(samples, from, to).size();
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
