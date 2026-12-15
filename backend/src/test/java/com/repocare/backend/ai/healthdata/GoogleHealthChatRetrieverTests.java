package com.repocare.backend.ai.healthdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.repocare.backend.ai.healthdata.GoogleHealthChatRetriever.SleepPhase;
import com.repocare.backend.ai.healthdata.HealthChatPeriod.Range;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.Metric;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.PeriodKind;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.SleepStage;
import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import com.repocare.backend.firebase.document.HealthSessionDocument.Stage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Google Health numbers over synthetic stored data, through the real HealthDataReadService. Every expected value is
 * worked out by hand in the comments, independently of the code under test. Today is 2026-12-15 (Asia/Riyadh, UTC+3).
 */
class GoogleHealthChatRetrieverTests {

    private static final ZoneId RIYADH = ZoneId.of("Asia/Riyadh");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-15T09:00:00Z"), ZoneOffset.UTC);
    private static final String OWNER = "uid-owner";
    private static final String OTHER = "uid-other";
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal(OWNER, null, null, true);
    private final GoogleHealthTestStore store = new GoogleHealthTestStore();
    private final GoogleHealthChatRetriever retriever = new GoogleHealthChatRetriever(store.readService(CLOCK), RIYADH);
    private final HealthDataAnswerFormatter en = new HealthDataAnswerFormatter(RIYADH, TODAY, AnswerLanguage.EN);
    private final HealthDataAnswerFormatter ar = new HealthDataAnswerFormatter(RIYADH, TODAY, AnswerLanguage.AR);

    private static Range range(PeriodKind kind, int days) {
        return HealthChatPeriod.resolve(new HealthChatQuestion.Period(kind, days, false, true), TODAY);
    }

    private static Instant at(String utc) {
        return Instant.parse(utc);
    }

    @BeforeEach
    void data() {
        // ---- heart rate, last 7 days = [2026-12-08T21:00Z, 2026-12-15T21:00Z) ----
        store.heartRateBucket(OWNER, at("2026-12-10T05:00:00Z"), at("2026-12-10T06:00:00Z"), 60, 60.0, 85.0, 70.0, 4200.0);
        store.heartRateBucket(OWNER, at("2026-12-12T15:00:00Z"), at("2026-12-12T16:00:00Z"), 10, 90.0, 130.0, 100.0, 1000.0);
        // No stored sum: avg × count = 80 × 30 = 2400.
        store.heartRateBucket(OWNER, at("2026-12-14T08:00:00Z"), at("2026-12-14T09:00:00Z"), 30, 72.0, 95.0, 80.0, null);
        // Neither sum nor average: left out, never guessed.
        store.heartRateBucket(OWNER, at("2026-12-14T10:00:00Z"), at("2026-12-14T11:00:00Z"), 5, null, null, null, null);
        // Straddles the range start (21:00Z): only the point at 21:10Z (58 bpm) is inside; 200 bpm at 20:40Z is not.
        store.heartRatePoints(OWNER, at("2026-12-08T20:30:00Z"), at("2026-12-08T21:30:00Z"), List.of(600L, 2400L),
                List.of(200.0, 58.0));
        store.heartRateBucket(OWNER, at("2026-12-01T05:00:00Z"), at("2026-12-01T06:00:00Z"), 50, 40.0, 180.0, 150.0, 7500.0);
        store.heartRateBucket(OTHER, at("2026-12-11T05:00:00Z"), at("2026-12-11T06:00:00Z"), 1000, 30.0, 200.0, 200.0, 200000.0);

        // ---- sleep ----
        // Last night: 23:40 → 07:05 Riyadh, wake date 2026-12-15. In bed 445 min, asleep 412.
        store.sleep(OWNER, at("2026-12-14T20:40:00Z"), at("2026-12-15T04:05:00Z"), Map.of("minutesAsleep", 412.0,
                "stage_deep_minutes", 70.0, "stage_light_minutes", 230.0, "stage_rem_minutes", 92.0,
                "stage_awake_minutes", 33.0), Map.of("mainSleep", "true"), List.of());
        // The same night recorded again (overlaps, fewer details): counted once.
        store.sleep(OWNER, at("2026-12-14T20:45:00Z"), at("2026-12-15T04:00:00Z"), Map.of("minutesAsleep", 400.0),
                Map.of(), List.of());
        // Wake date 2026-12-14: 00:00 → 06:30 Riyadh, in bed 390; no stored summary; stages 60+200+80 asleep, 30 awake.
        store.sleep(OWNER, at("2026-12-13T21:00:00Z"), at("2026-12-14T03:30:00Z"), Map.of(), Map.of(), List.of(
                new Stage("DEEP", 0, 3600), new Stage("LIGHT", 3600, 12000), new Stage("REM", 15600, 4800),
                new Stage("AWAKE", 20400, 1800)));
        // A 25-minute nap on 2026-12-14.
        store.sleep(OWNER, at("2026-12-14T11:00:00Z"), at("2026-12-14T11:25:00Z"), Map.of(), Map.of("nap", "true"),
                List.of());
        // Wake date 2026-12-12: in bed 420 min, nothing else stored, so time asleep is unknown (not zero).
        store.sleep(OWNER, at("2026-12-11T20:00:00Z"), at("2026-12-12T03:00:00Z"), Map.of(), Map.of(), List.of());
        store.sleep(OTHER, at("2026-12-14T19:00:00Z"), at("2026-12-15T05:00:00Z"), Map.of("minutesAsleep", 600.0),
                Map.of(), List.of());

        // ---- daily ----
        store.daily(OWNER, "steps", LocalDate.of(2026, 12, 9), 8000.0);
        store.daily(OWNER, "steps", LocalDate.of(2026, 12, 10), 6500.0);
        store.daily(OWNER, "steps", LocalDate.of(2026, 12, 12), null);
        store.daily(OWNER, "steps", LocalDate.of(2026, 12, 14), 10234.0);
        store.daily(OWNER, "steps", LocalDate.of(2026, 12, 15), 4000.0);
        store.daily(OTHER, "steps", LocalDate.of(2026, 12, 11), 99999.0);
        store.daily(OWNER, "distance", LocalDate.of(2026, 12, 14), 5234.5);
        store.daily(OWNER, "active_minutes", LocalDate.of(2026, 12, 15), 45.0);
        store.exercise(OWNER, at("2026-12-15T04:30:00Z"), at("2026-12-15T05:10:00Z"));
        store.exercise(OWNER, at("2026-12-15T04:35:00Z"), at("2026-12-15T05:05:00Z"));
    }

    @Test
    void weeklyHeartRateIsSampleWeightedAndHandlesPartialAndIncompleteBuckets() {
        var hr = retriever.heartRate(owner, range(PeriodKind.ROLLING, 7));
        // 60 + 10 + 30 + 1 readings; 4200 + 1000 + 2400 + 58 = 7658 bpm·readings.
        assertThat(hr.readings()).isEqualTo(101);
        assertThat(hr.average()).isCloseTo(7658.0 / 101, within(1e-9));
        assertThat(hr.min()).isEqualTo(58.0);
        assertThat(hr.max()).isEqualTo(130.0);
        assertThat(hr.daysWithData()).isEqualTo(4);
        assertThat(hr.partialBuckets()).isEqualTo(1);
        assertThat(hr.unusableBuckets()).isEqualTo(1);
        assertThat(store.queriedUids).containsOnly(OWNER);

        String answer = en.heartRate(hr, null, false);
        // 7658 / 101 = 75.82 → 76; not the unweighted mean of bucket averages (83).
        assertThat(answer).contains("**Heart rate — Google Health**",
                "**Period:** the last 7 days (including today), 2026-12-09 to 2026-12-15 (Asia/Riyadh)",
                "• Average heart rate: 76 bpm (weighted over 101 readings)",
                "• Lowest: 58 bpm · Highest: 130 bpm", "• Days with readings: 4 of 7",
                "not RepoCare Band readings").doesNotContain("83 bpm", "200");
    }

    @Test
    void noHeartRateReadingsIsSaidNotShownAsZero() {
        var hr = retriever.heartRate(owner, range(PeriodKind.TODAY, 1));
        assertThat(hr.readings()).isZero();
        assertThat(hr.average()).isNull();
        assertThat(en.heartRate(hr, null, false)).contains("No Google Health heart-rate readings are stored")
                .doesNotContain(" 0 bpm");
    }

    @Test
    void lastNightIsTheOvernightSessionThatEndedTodayCountedOnce() {
        var sleep = retriever.sleep(owner, range(PeriodKind.LAST_NIGHT, 1));
        assertThat(sleep.mainNights()).hasSize(1);
        var night = sleep.mainNights().get(0);
        assertThat(night.wakeDate()).isEqualTo(TODAY);
        assertThat(night.asleep()).isEqualTo(412);
        assertThat(night.inBed()).isEqualTo(445);
        assertThat(night.phase(SleepPhase.DEEP)).isEqualTo(70);
        assertThat(sleep.duplicatesRemoved()).isEqualTo(1);

        String answer = en.sleep(sleep, null, SleepStage.DEEP, false);
        assertThat(answer).contains("**Sleep — Google Health**",
                "last night — sleep that ended on the morning of 2026-12-15 (Asia/Riyadh)",
                "• Main sleep: 23:40 → 07:05", "• Deep sleep: 1 h 10 min",
                "• Time asleep: 6 h 52 min (time in bed: 7 h 25 min)",
                "• Stages: deep 1 h 10 min · light 3 h 50 min · REM 1 h 32 min · awake 33 min",
                "Overlapping duplicate sessions were counted once (1)").doesNotContain("10 h");
    }

    @Test
    void yesterdayIsTheSleepThatEndedYesterdayWithStagesFromTheStageListAndNapsApart() {
        var sleep = retriever.sleep(owner, range(PeriodKind.YESTERDAY, 1));
        var night = sleep.mainNights().get(0);
        // 60 + 200 + 80 minutes asleep (awake excluded); in bed 390.
        assertThat(night.asleep()).isEqualTo(340);
        assertThat(night.inBed()).isEqualTo(390);
        assertThat(sleep.nights().get(0).naps()).hasSize(1);

        String answer = en.sleep(sleep, null, null, false);
        assertThat(answer).contains("yesterday — sleep that ended on 2026-12-14", "• Time asleep: 5 h 40 min",
                "• Naps: 1 (total 25 min, not included in main sleep)",
                "For the sleep that ended this morning, ask about \"last night\"");
        assertThat(ar.sleep(sleep, null, null, false)).contains("أمس — النوم الذي انتهى يوم", "5 س 40 د",
                "قيلولات: 1");
    }

    @Test
    void weeklySleepAveragesOnlyNightsWithKnownValuesAndListsMissingNights() {
        var sleep = retriever.sleep(owner, range(PeriodKind.ROLLING, 7));
        assertThat(sleep.mainNights()).extracting(GoogleHealthChatRetriever.SleepNight::wakeDate).containsExactly(
                LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 14), TODAY);
        assertThat(sleep.mainNights().get(0).asleep()).isNull();

        String answer = en.sleep(sleep, null, null, false);
        // Asleep: (340 + 412) / 2 = 376 → 6 h 16 min. In bed: (420 + 390 + 445) / 3 = 418.3 → 6 h 58 min.
        // Deep: (60 + 70) / 2 = 65 → 1 h 5 min.
        assertThat(answer).contains("• Nights with main sleep stored: 3 of 7",
                "• Average time asleep: 6 h 16 min per night (2 nights)", "• Average time in bed: 6 h 58 min",
                "deep 1 h 5 min", "• Nights without stored main sleep: 2026-12-09, 2026-12-10, 2026-12-11, 2026-12-13",
                ", by wake-up date");
    }

    @Test
    void comparisonWithoutDataInOnePeriodGivesNoInventedDifference() {
        Range thisWeek = range(PeriodKind.THIS_WEEK, 1);
        var a = retriever.sleep(owner, thisWeek);
        var b = retriever.sleep(owner, HealthChatPeriod.previous(thisWeek));
        String answer = en.sleep(a, b, null, false);
        assertThat(answer).contains("this calendar week (from Sunday), 2026-12-13 to today 2026-12-15",
                "**Compared with:** last calendar week, Sunday 2026-12-06 to Saturday 2026-12-12",
                "The difference can't be calculated");
    }

    @Test
    void dailyStepsSkipMissingDaysAndOtherUsers() {
        var steps = retriever.daily(owner, "steps", range(PeriodKind.ROLLING, 7));
        assertThat(steps.daysWithData()).isEqualTo(4);
        // 8000 + 6500 + 10234 + 4000 = 28734; / 4 = 7183.5 → 7,184 (half up).
        assertThat(steps.total()).isEqualTo(28734.0);
        String answer = en.daily(Metric.STEPS, steps, null, false);
        assertThat(answer).contains("• Total: 28,734 steps", "• Daily average: 7,184 steps (over days with data)",
                "• Lowest day: 4,000 steps · Highest day: 10,234 steps", "• Days with data: 4 of 7",
                "• Days without stored data: 2026-12-11, 2026-12-12, 2026-12-13",
                "Today's numbers may change until the next sync").doesNotContain("99,999", " 0 steps");
        assertThat(store.queriedUids).containsOnly(OWNER);
    }

    @Test
    void singleDayValuesAndUnits() {
        assertThat(en.daily(Metric.STEPS, retriever.daily(owner, "steps", range(PeriodKind.YESTERDAY, 1)), null, false))
                .contains("• Steps: 10,234 steps").doesNotContain("may change");
        // 5234.5 m = 5.2345 km → 5.23 km.
        assertThat(en.daily(Metric.DISTANCE, retriever.daily(owner, "distance", range(PeriodKind.YESTERDAY, 1)), null,
                false)).contains("• Distance: 5.23 km");
        assertThat(ar.daily(Metric.STEPS, retriever.daily(owner, "steps", range(PeriodKind.YESTERDAY, 1)), null, false))
                .contains("الخطوات: 10,234 خطوة");
    }

    @Test
    void activityCountsOverlappingExerciseOnce() {
        var activity = retriever.activity(owner, range(PeriodKind.TODAY, 1));
        assertThat(activity.exerciseSessions()).isEqualTo(1);
        assertThat(activity.exerciseMinutes()).isEqualTo(40);
        assertThat(en.activity(activity, null, false)).contains("• Active minutes: 45 min",
                "• Exercise sessions recorded: 1 (total 40 min)");
    }

    @Test
    void anotherUserSeesNoneOfTheOwnersData() {
        var other = new AuthenticatedFirebasePrincipal(OTHER, null, null, true);
        var steps = retriever.daily(other, "steps", range(PeriodKind.ROLLING, 7));
        assertThat(steps.days()).extracting(GoogleHealthChatRetriever.DayValue::value).containsExactly(99999.0);
        var sleep = retriever.sleep(other, range(PeriodKind.LAST_NIGHT, 1));
        assertThat(sleep.mainNights()).singleElement().satisfies(n -> assertThat(n.asleep()).isEqualTo(600));
        var hr = retriever.heartRate(other, range(PeriodKind.ROLLING, 7));
        assertThat(hr.readings()).isEqualTo(1000);
        assertThat(store.queriedUids).containsOnly(OTHER);
    }
}
