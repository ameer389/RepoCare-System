package com.repocare.backend.glucose.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.glucose.analytics.CgmMetrics.Sample;
import com.repocare.backend.glucose.analytics.PatternDetector.Episode;
import com.repocare.backend.glucose.analytics.PatternDetector.Finding;
import com.repocare.backend.glucose.analytics.PatternDetector.Kind;
import com.repocare.backend.glucose.analytics.PatternDetector.Result;
import com.repocare.backend.glucose.analytics.PatternDetector.Status;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/** Synthetic checks of rule-based recurrence detection. */
class PatternDetectorTests {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final LocalDate DAY0 = LocalDate.of(2026, 3, 1);
    private static final Duration FIVE = Duration.ofMinutes(5);
    private final PatternDetector detector = new PatternDetector(AnalyticsPolicy.DEFAULT);

    /** Five-minute readings over {@code days} days; {@code value(day, time)} returns mg/dL or {@code null} (no data). */
    private static List<Sample> series(int days, BiFunction<Integer, LocalTime, Double> value) {
        List<Sample> samples = new ArrayList<>();
        for (int day = 0; day < days; day++) {
            for (int slot = 0; slot < 288; slot++) {
                LocalTime time = LocalTime.MIDNIGHT.plusMinutes(5L * slot);
                Double mgDl = value.apply(day, time);
                if (mgDl != null) {
                    samples.add(new Sample(DAY0.plusDays(day).atTime(time).atZone(UTC).toInstant(), mgDl));
                }
            }
        }
        return samples;
    }

    private static boolean between(LocalTime time, String from, String toExclusive) {
        return !time.isBefore(LocalTime.parse(from)) && time.isBefore(LocalTime.parse(toExclusive));
    }

    private Result detect(List<Sample> samples, int days) {
        Instant from = DAY0.atStartOfDay(UTC).toInstant();
        return detector.detect(samples, from, DAY0.plusDays(days).atStartOfDay(UTC).toInstant(), UTC, FIVE);
    }

    @Test
    void aLowRecurringOnEnoughDaysInOneBlockIsDetectedWithItsEvidence() {
        List<Sample> samples = series(10, (day, time) ->
                (day == 1 || day == 3 || day == 5) && between(time, "03:00", "03:25") ? 60.0 : 120.0);

        Result result = detect(samples, 10);

        assertThat(result.status()).isEqualTo(Status.DETECTED);
        assertThat(result.findings()).hasSize(1);
        Finding finding = result.findings().get(0);
        assertThat(finding.kind()).isEqualTo(Kind.LOW);
        assertThat(finding.blockStartHour()).isEqualTo(3);
        assertThat(finding.blockEndHour()).isEqualTo(6);
        assertThat(finding.eligibleDays()).isEqualTo(10);
        assertThat(finding.affectedDays()).isEqualTo(3);
        assertThat(finding.affectedShare()).isEqualTo(0.3);
        assertThat(finding.episodes()).isEqualTo(3);
        assertThat(finding.medianDurationMinutes()).isEqualTo(25.0);
        assertThat(finding.affectedDates()).containsExactly(DAY0.plusDays(1), DAY0.plusDays(3), DAY0.plusDays(5));
        assertThat(finding.onsets()).first().isEqualTo(LocalDateTime.of(DAY0.plusDays(1), LocalTime.of(3, 0)));
        assertThat(result.lowEpisodes()).isEqualTo(3);
        assertThat(result.highEpisodes()).isZero();
    }

    @Test
    void episodesOnTooFewDaysOrTooSmallAShareAreNotAPattern() {
        // Two days: below the three-day minimum.
        Result twoDays = detect(series(10, (day, time) ->
                (day == 1 || day == 3) && between(time, "03:00", "03:25") ? 60.0 : 120.0), 10);
        assertThat(twoDays.findings()).isEmpty();
        assertThat(twoDays.status()).isEqualTo(Status.NONE_DETECTED);

        // Three of fourteen days: 21% is below the 25% share.
        Result smallShare = detect(series(14, (day, time) ->
                (day == 1 || day == 3 || day == 5) && between(time, "03:00", "03:25") ? 60.0 : 120.0), 14);
        assertThat(smallShare.findings()).isEmpty();
    }

    @Test
    void anEpisodeShorterThanTheMinimumIsIgnoredAndExactlyTheMinimumCounts() {
        List<Sample> tenMinutes = series(1, (day, time) -> between(time, "03:00", "03:10") ? 60.0 : 120.0);
        assertThat(detector.episodes(tenMinutes, Kind.LOW, FIVE)).isEmpty();

        List<Sample> fifteenMinutes = series(1, (day, time) -> between(time, "03:00", "03:15") ? 60.0 : 120.0);
        List<Episode> episodes = detector.episodes(fifteenMinutes, Kind.LOW, FIVE);
        assertThat(episodes).hasSize(1);
        assertThat(episodes.get(0).durationMinutes()).isEqualTo(15.0);
    }

    @Test
    void aBriefRecoveryWithoutAGapMergesIntoOneEpisode() {
        List<Sample> samples = series(1, (day, time) -> between(time, "03:00", "03:15")
                || between(time, "03:25", "03:40") ? 60.0 : 120.0);

        List<Episode> episodes = detector.episodes(samples, Kind.LOW, FIVE);

        assertThat(episodes).hasSize(1);
        assertThat(episodes.get(0).start()).isEqualTo(DAY0.atTime(3, 0).atZone(UTC).toInstant());
        assertThat(episodes.get(0).durationMinutes()).isEqualTo(40.0);
    }

    @Test
    void aDataGapAlwaysEndsAnEpisodeAndIsNeverBridged() {
        List<Sample> samples = series(1, (day, time) -> {
            if (between(time, "03:15", "03:45")) {
                return null;
            }
            return between(time, "03:00", "04:00") ? 60.0 : 120.0;
        });

        List<Episode> episodes = detector.episodes(samples, Kind.LOW, FIVE);

        assertThat(episodes).extracting(Episode::durationMinutes).containsExactly(15.0, 15.0);
    }

    @Test
    void anEpisodeCrossingABlockBorderIsCountedOnceInTheBlockWhereItStarts() {
        List<Sample> samples = series(10, (day, time) ->
                day % 2 == 0 && between(time, "05:30", "06:30") ? 300.0 : 120.0);

        Result result = detect(samples, 10);

        assertThat(result.findings()).hasSize(1);
        Finding finding = result.findings().get(0);
        assertThat(finding.kind()).isEqualTo(Kind.HIGH);
        assertThat(finding.blockStartHour()).isEqualTo(3);
        assertThat(finding.affectedDays()).isEqualTo(5);
        assertThat(result.highEpisodes()).isEqualTo(5);
    }

    @Test
    void aDayWithTooLittleDataInABlockIsNotEligibleThere() {
        List<Sample> samples = series(10, (day, time) -> {
            if (day == 0 && between(time, "03:00", "05:00")) {
                return null;
            }
            return (day == 1 || day == 3 || day == 5) && between(time, "03:00", "03:25") ? 60.0 : 120.0;
        });

        Finding finding = detect(samples, 10).findings().get(0);

        assertThat(finding.eligibleDays()).isEqualTo(9);
        assertThat(finding.affectedShare()).isEqualTo(3.0 / 9);
    }

    @Test
    void fewDaysAreInsufficientEvidenceNotAbsenceOfPatterns() {
        Result result = detect(series(3, (day, time) -> 120.0), 3);

        assertThat(result.status()).isEqualTo(Status.INSUFFICIENT_EVIDENCE);
        assertThat(result.blocksWithEvidence()).isZero();
        assertThat(result.blocks()).isEqualTo(8);
    }

    @Test
    void stableReadingsOverEnoughDaysAreNoneDetected() {
        Result result = detect(series(7, (day, time) -> 120.0), 7);

        assertThat(result.status()).isEqualTo(Status.NONE_DETECTED);
        assertThat(result.blocksWithEvidence()).isEqualTo(8);
        assertThat(result.findings()).isEmpty();
    }

    @Test
    void findingsAreOrderedLowsFirstThenByAffectedDays() {
        List<Sample> samples = series(10, (day, time) -> {
            if (day < 6 && between(time, "14:00", "14:30")) {
                return 300.0;
            }
            if (day < 3 && between(time, "20:00", "20:30")) {
                return 60.0;
            }
            if (day < 4 && between(time, "02:00", "02:30")) {
                return 300.0;
            }
            return 120.0;
        });

        List<Finding> findings = detect(samples, 10).findings();

        assertThat(findings).extracting(Finding::kind, Finding::blockStartHour)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(Kind.LOW, 18),
                        org.assertj.core.groups.Tuple.tuple(Kind.HIGH, 12),
                        org.assertj.core.groups.Tuple.tuple(Kind.HIGH, 0));
    }

    @Test
    void localTimeBlocksFollowTheZoneAcrossDaylightSaving() {
        ZoneId newYork = ZoneId.of("America/New_York");
        // 2026-03-08 is the US spring-forward day (23 hours). Lows at 07:00 local on three of seven days.
        LocalDate start = LocalDate.of(2026, 3, 5);
        List<Sample> samples = new ArrayList<>();
        Instant from = start.atStartOfDay(newYork).toInstant();
        Instant to = start.plusDays(7).atStartOfDay(newYork).toInstant();
        for (Instant t = from; t.isBefore(to); t = t.plus(FIVE)) {
            LocalDateTime local = LocalDateTime.ofInstant(t, newYork);
            int day = (int) java.time.temporal.ChronoUnit.DAYS.between(start, local.toLocalDate());
            boolean low = (day == 1 || day == 3 || day == 5) && between(local.toLocalTime(), "07:00", "07:30");
            samples.add(new Sample(t, low ? 60.0 : 120.0));
        }

        Result result = detector.detect(samples, from, to, newYork, FIVE);

        assertThat(result.findings()).hasSize(1);
        assertThat(result.findings().get(0).blockStartHour()).isEqualTo(6);
        assertThat(result.findings().get(0).eligibleDays()).isEqualTo(7);
        assertThat(result.findings().get(0).affectedDates()).contains(LocalDate.of(2026, 3, 8));
    }
}
