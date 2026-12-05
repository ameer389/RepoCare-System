package com.repocare.backend.glucose.analytics;

import com.repocare.backend.glucose.analytics.CgmMetrics.Sample;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Transparent, rule-based HISTORICAL pattern detection (not prediction). Product heuristics, all from
 * {@link AnalyticsPolicy} (docs/GLUCOSE_INTELLIGENCE_PHASE5.md §5):
 *
 * <ol>
 *   <li>Episode: consecutive readings beyond the threshold (low: below, high: above), where neighbouring readings are
 *       no further apart than the gap threshold. Excursions separated by less than {@code episodeMergeGap} of
 *       readings back across the threshold, with no data gap, are one episode. An episode counts only when it lasts at
 *       least {@code episodeMinDuration} (first reading to last reading plus one cadence). A data gap always ends an
 *       episode: nothing is bridged or extrapolated.</li>
 *   <li>Attribution: an episode belongs to the local time block and local date of its FIRST reading only, so one
 *       excursion crossing a block border (or midnight) is never counted twice.</li>
 *   <li>Eligibility: a day is eligible for a block when that block's coverage on that day reaches
 *       {@code blockMinCoverage}. Blocks with fewer than {@code minEligibleDays} eligible days have insufficient
 *       evidence.</li>
 *   <li>Recurrence: episodes on at least {@code minAffectedDays} distinct eligible days AND on at least
 *       {@code minAffectedShare} of the eligible days.</li>
 * </ol>
 */
public final class PatternDetector {

    public enum Kind { LOW, HIGH }

    public enum Status {
        /** At least one recurring pattern. */
        DETECTED,
        /** No pattern, and every block had enough eligible days to say so. */
        NONE_DETECTED,
        /** No pattern found, but at least one block lacked the evidence to rule one out. */
        INSUFFICIENT_EVIDENCE
    }

    public record Episode(Kind kind, Instant start, Instant end, double durationMinutes, double extremeMgDl) {
    }

    /**
     * @param onsets local onset date-times of the counted episodes, chronological
     */
    public record Finding(Kind kind, double thresholdMgDl, int blockStartHour, int blockEndHour, int eligibleDays,
            int affectedDays, int episodes, double affectedShare, double medianDurationMinutes,
            List<LocalDate> affectedDates, List<LocalDateTime> onsets) {
    }

    /**
     * @param eligibleDaysByBlock eligible days of each block, index = block number (block start hour / block hours);
     *                            lets a caller tell "not detected with enough evidence" from "insufficient evidence"
     */
    public record Result(Status status, int blocks, int blocksWithEvidence, List<Finding> findings,
            int lowEpisodes, int highEpisodes, List<Integer> eligibleDaysByBlock) {
    }

    private final AnalyticsPolicy policy;
    private final CgmMetrics metrics;

    public PatternDetector(AnalyticsPolicy policy) {
        this.policy = policy;
        this.metrics = new CgmMetrics(policy);
    }

    /** Episodes of one kind in chronological samples (distinct instants). */
    public List<Episode> episodes(List<Sample> samples, Kind kind, Duration cadence) {
        long gapMillis = metrics.gapThreshold(cadence).toMillis();
        long mergeMillis = policy.episodeMergeGap().toMillis();
        List<Episode> result = new ArrayList<>();
        Instant start = null;
        Instant last = null;
        double extreme = 0;
        Instant previous = null;
        for (Sample sample : samples) {
            boolean beyond = beyond(kind, sample.mgDl());
            boolean gap = previous != null && Duration.between(previous, sample.at()).toMillis() > gapMillis;
            if (start != null && (gap
                    || (!beyond && Duration.between(last, sample.at()).toMillis() >= mergeMillis))) {
                close(result, kind, start, last, extreme, cadence);
                start = null;
            }
            if (beyond) {
                if (start == null) {
                    start = sample.at();
                    extreme = sample.mgDl();
                } else {
                    extreme = kind == Kind.LOW ? Math.min(extreme, sample.mgDl()) : Math.max(extreme, sample.mgDl());
                }
                last = sample.at();
            }
            previous = sample.at();
        }
        if (start != null) {
            close(result, kind, start, last, extreme, cadence);
        }
        return result;
    }

    private void close(List<Episode> result, Kind kind, Instant start, Instant last, double extreme,
            Duration cadence) {
        Instant end = last.plus(cadence);
        Duration duration = Duration.between(start, end);
        if (duration.compareTo(policy.episodeMinDuration()) >= 0) {
            result.add(new Episode(kind, start, end, duration.toMillis() / 60000.0, extreme));
        }
    }

    private boolean beyond(Kind kind, double mgDl) {
        return kind == Kind.LOW ? mgDl < policy.lowEpisodeMgDl() : mgDl > policy.highEpisodeMgDl();
    }

    /**
     * @param samples    chronological CGM samples of the window
     * @param from       window start (inclusive)
     * @param measureEnd end of the observable part of the window
     */
    public Result detect(List<Sample> samples, Instant from, Instant measureEnd, ZoneId zone, Duration cadence) {
        List<Sample> window = samples.stream()
                .filter(s -> !s.at().isBefore(from) && s.at().isBefore(measureEnd)).toList();
        int blocks = 24 / policy.blockHours();
        // Eligible (date, block) pairs, from each block's coverage on each local day.
        Map<Integer, Set<LocalDate>> eligible = new HashMap<>();
        LocalDate first = from.atZone(zone).toLocalDate();
        LocalDate lastDate = measureEnd.minusNanos(1).atZone(zone).toLocalDate();
        for (LocalDate date = first; !date.isAfter(lastDate); date = date.plusDays(1)) {
            for (int block = 0; block < blocks; block++) {
                Instant blockStart = date.atTime(block * policy.blockHours(), 0).atZone(zone).toInstant();
                Instant blockEnd = block + 1 == blocks ? date.plusDays(1).atStartOfDay(zone).toInstant()
                        : date.atTime((block + 1) * policy.blockHours(), 0).atZone(zone).toInstant();
                // Only blocks entirely inside the observable window can be eligible.
                if (blockStart.isBefore(from) || blockEnd.isAfter(measureEnd)) {
                    continue;
                }
                double percent = metrics.summarize(window, blockStart, blockEnd, blockEnd, cadence)
                        .coverage().percent();
                if (percent >= policy.blockMinCoverage()) {
                    eligible.computeIfAbsent(block, b -> new HashSet<>()).add(date);
                }
            }
        }
        List<Finding> findings = new ArrayList<>();
        int lowEpisodes = 0;
        int highEpisodes = 0;
        for (Kind kind : Kind.values()) {
            List<Episode> episodes = episodes(window, kind, cadence);
            if (kind == Kind.LOW) {
                lowEpisodes = episodes.size();
            } else {
                highEpisodes = episodes.size();
            }
            Map<Integer, List<Episode>> byBlock = new TreeMap<>();
            for (Episode episode : episodes) {
                ZonedDateTime onset = episode.start().atZone(zone);
                byBlock.computeIfAbsent(onset.getHour() / policy.blockHours(), b -> new ArrayList<>()).add(episode);
            }
            for (Map.Entry<Integer, List<Episode>> entry : byBlock.entrySet()) {
                Set<LocalDate> days = eligible.getOrDefault(entry.getKey(), Set.of());
                if (days.size() < policy.minEligibleDays()) {
                    continue;
                }
                TreeSet<LocalDate> affected = new TreeSet<>();
                List<Episode> counted = new ArrayList<>();
                for (Episode episode : entry.getValue()) {
                    LocalDate date = episode.start().atZone(zone).toLocalDate();
                    if (days.contains(date)) {
                        affected.add(date);
                        counted.add(episode);
                    }
                }
                double share = (double) affected.size() / days.size();
                if (affected.size() >= policy.minAffectedDays() && share >= policy.minAffectedShare()) {
                    double[] durations = counted.stream().mapToDouble(Episode::durationMinutes).sorted().toArray();
                    double median = durations.length % 2 == 1 ? durations[durations.length / 2]
                            : (durations[durations.length / 2 - 1] + durations[durations.length / 2]) / 2;
                    int block = entry.getKey();
                    findings.add(new Finding(kind, kind == Kind.LOW ? policy.lowEpisodeMgDl()
                            : policy.highEpisodeMgDl(), block * policy.blockHours(),
                            (block + 1) * policy.blockHours(), days.size(), affected.size(), counted.size(), share,
                            median, List.copyOf(affected),
                            counted.stream().map(e -> e.start().atZone(zone).toLocalDateTime()).toList()));
                }
            }
        }
        // Deterministic order: lows first, then the most affected days, then the earliest block.
        findings.sort(Comparator.comparing(Finding::kind)
                .thenComparing(Comparator.comparingInt(Finding::affectedDays).reversed())
                .thenComparingInt(Finding::blockStartHour));
        int withEvidence = 0;
        List<Integer> eligibleByBlock = new ArrayList<>();
        for (int block = 0; block < blocks; block++) {
            int days = eligible.getOrDefault(block, Set.of()).size();
            eligibleByBlock.add(days);
            if (days >= policy.minEligibleDays()) {
                withEvidence++;
            }
        }
        Status status = !findings.isEmpty() ? Status.DETECTED
                : withEvidence == blocks ? Status.NONE_DETECTED : Status.INSUFFICIENT_EVIDENCE;
        return new Result(status, blocks, withEvidence, List.copyOf(findings), lowEpisodes, highEpisodes,
                List.copyOf(eligibleByBlock));
    }
}
