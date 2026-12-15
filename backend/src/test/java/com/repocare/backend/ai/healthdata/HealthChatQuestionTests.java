package com.repocare.backend.ai.healthdata;

import static org.assertj.core.api.Assertions.assertThat;
import static com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.SourceMode.CARELINK_CSV;
import static com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.SourceMode.NIGHTSCOUT;

import com.repocare.backend.ai.healthdata.HealthChatQuestion.Clarification;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.Metric;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.Parsed;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.PeriodKind;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.SleepStage;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/** Local, deterministic recognition of Google Health and CGM glucose questions (Arabic and English). */
class HealthChatQuestionTests {

    private static Optional<Parsed> parse(String question) {
        return HealthChatQuestion.parse(question, List.of(), true, true);
    }

    private static Parsed answered(String question) {
        var parsed = parse(question);
        assertThat(parsed).as(question).isPresent();
        assertThat(parsed.get().clarification()).as(question).isEqualTo(Clarification.NONE);
        return parsed.get();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "كيف كان نومي أمس؟|SLEEP|YESTERDAY|1|false",
            "كم متوسط نومي آخر أسبوع؟|SLEEP|ROLLING|7|false",
            "كم ساعة نمت نوم عميق؟|SLEEP|LAST_NIGHT|1|false",
            "كيف كان نومي البارحة؟|SLEEP|LAST_NIGHT|1|false",
            "كم متوسط نبضي خلال الأسبوع؟|HEART_RATE|ROLLING|7|false",
            "كم مشيت خطوة أمس؟|STEPS|YESTERDAY|1|false",
            "قارن نومي هذا الأسبوع بالأسبوع السابق.|SLEEP|THIS_WEEK|1|true",
            "كم نسبة Time in Range عندي؟|GLUCOSE_SUMMARY|ROLLING|14|false",
            "متى يتكرر ارتفاع السكر عندي؟|GLUCOSE_PATTERNS|ROLLING|14|false",
            "What was my average glucose over the last seven days?|GLUCOSE_SUMMARY|ROLLING|7|false",
            "How has my glucose changed compared with the previous week?|GLUCOSE_SUMMARY|ROLLING|7|true",
            "How many steps did I take today?|STEPS|TODAY|1|false",
            "What was my resting heart rate last week?|RESTING_HEART_RATE|LAST_WEEK|1|false",
            "My HRV over the last 14 days|HRV|ROLLING|14|false",
            "my average blood oxygen this week|SPO2|THIS_WEEK|1|false",
            "How far did I walk yesterday?|DISTANCE|YESTERDAY|1|false",
            "How many active calories did I burn today?|ACTIVE_CALORIES|TODAY|1|false",
            "كم سعرة حرقت اليوم؟|TOTAL_CALORIES|TODAY|1|false",
            "كم دقيقة نشاط عندي آخر 30 يوم؟|ACTIVITY|ROLLING|30|false",
            "my average heart rate in the past 30 days|HEART_RATE|ROLLING|30|false",
            "my sleep in the last 3 days|SLEEP|ROLLING|3|false",
    })
    void supportedQuestionsAreRecognized(String question, Metric metric, PeriodKind kind, int days, boolean compare) {
        var parsed = answered(question);
        assertThat(parsed.metric()).isEqualTo(metric);
        assertThat(parsed.period().kind()).isEqualTo(kind);
        if (kind == PeriodKind.ROLLING) assertThat(parsed.period().days()).isEqualTo(days);
        assertThat(parsed.period().compare()).isEqualTo(compare);
    }

    @Test
    void deepSleepFocusAndDefaultPeriodAreKept() {
        var parsed = answered("كم ساعة نمت نوم عميق؟");
        assertThat(parsed.stage()).isEqualTo(SleepStage.DEEP);
        assertThat(parsed.period().stated()).isFalse();
    }

    @Test
    void calendarAndRollingWeeksAreDistinguished() {
        assertThat(answered("my sleep this week").period().kind()).isEqualTo(PeriodKind.THIS_WEEK);
        assertThat(answered("my sleep last week").period().kind()).isEqualTo(PeriodKind.LAST_WEEK);
        assertThat(answered("نومي الأسبوع الماضي").period().kind()).isEqualTo(PeriodKind.LAST_WEEK);
        assertThat(answered("my sleep over the last week").period().kind()).isEqualTo(PeriodKind.ROLLING);
        assertThat(answered("my sleep in the past week").period().kind()).isEqualTo(PeriodKind.ROLLING);
        assertThat(answered("نومي آخر أسبوع").period().kind()).isEqualTo(PeriodKind.ROLLING);
    }

    /** Explicit band questions, bare band-style readings, lab glucose and general education keep their route. */
    @ParameterizedTest
    @ValueSource(strings = {
            "What is my heart rate?",
            "كم نبضي؟",
            "my band heart rate this week",
            "متوسط نبضي من السوار هذا الأسبوع",
            "show my band readings",
            "my oxygen level",
            "What is my glucose?",
            "كم السكر عندي؟",
            "my fasting glucose last week",
            "glucose in my latest lab report",
            "What is my HbA1c?",
            "السكر التراكمي في آخر تحليل",
            "What is a normal resting heart rate?",
            "how many hours of sleep do adults need",
            "what is time in range?",
            "What is deep sleep?",
            "Is my sleep enough?",
            "Explain my latest report",
            "What is LDL?",
            "What is the weather today?",
            "hello",
    })
    void otherQuestionsKeepTheirExistingRoute(String question) {
        assertThat(parse(question)).as(question).isEmpty();
    }

    @Test
    void bothBandAndGoogleHealthNamedIsAClarification() {
        assertThat(parse("compare my band and google heart rate this week").orElseThrow().clarification())
                .isEqualTo(Clarification.BAND_OR_GOOGLE_HEALTH);
    }

    @Test
    void glucoseWithAPeriodButNoCgmTermAsksLabOrCgm() {
        assertThat(parse("my glucose last week").orElseThrow().clarification()).isEqualTo(Clarification.LAB_OR_CGM);
        assertThat(parse("السكر عندي أمس").orElseThrow().clarification()).isEqualTo(Clarification.LAB_OR_CGM);
        // A CGM word removes the ambiguity.
        assertThat(answered("my CGM glucose last week").metric()).isEqualTo(Metric.GLUCOSE_SUMMARY);
        assertThat(answered("متوسط السكر من الحساس أمس").metric()).isEqualTo(Metric.GLUCOSE_SUMMARY);
    }

    @Test
    void unsupportedPeriodsAndSeveralMetricsAreClarifications() {
        assertThat(parse("my sleep last year").orElseThrow().clarification()).isEqualTo(Clarification.UNSUPPORTED_PERIOD);
        assertThat(parse("my steps in the last 90 days").orElseThrow().clarification())
                .isEqualTo(Clarification.UNSUPPORTED_PERIOD);
        assertThat(parse("كم مشيت هذا الشهر").orElseThrow().clarification()).isEqualTo(Clarification.UNSUPPORTED_PERIOD);
        assertThat(parse("my steps the day before yesterday").orElseThrow().clarification())
                .isEqualTo(Clarification.UNSUPPORTED_PERIOD);
        assertThat(parse("كم مشيت أول أمس").orElseThrow().clarification()).isEqualTo(Clarification.UNSUPPORTED_PERIOD);
        assertThat(parse("my sleep and steps yesterday").orElseThrow().clarification())
                .isEqualTo(Clarification.MULTIPLE_METRICS);
        assertThat(parse("my glucose from google health this week").orElseThrow().clarification())
                .isEqualTo(Clarification.GOOGLE_HEALTH_GLUCOSE);
    }

    @Test
    void hypertensionIsNotAGlucoseWordAndFoodIsNotAYear() {
        assertThat(parse("my hypertension")).isEmpty();
        assertThat(answered("كم سعرة حرقت اليوم بعد الطعام؟").metric()).isEqualTo(Metric.TOTAL_CALORIES);
    }

    @Test
    void followUpsBorrowTheMetricOrPeriodOfTheRestrictedConversation() {
        List<String> prior = List.of("كم نمت أمس؟");
        var period = HealthChatQuestion.parse("وآخر 7 أيام؟", prior, true, true).orElseThrow();
        assertThat(period.metric()).isEqualTo(Metric.SLEEP);
        assertThat(period.period().kind()).isEqualTo(PeriodKind.ROLLING);
        assertThat(period.followUp()).isTrue();

        var metric = HealthChatQuestion.parse("والخطوات؟", prior, true, true).orElseThrow();
        assertThat(metric.metric()).isEqualTo(Metric.STEPS);
        assertThat(metric.period().kind()).isEqualTo(PeriodKind.YESTERDAY);

        var heart = HealthChatQuestion.parse("and my heart rate?", List.of("my sleep last week"), true, true).orElseThrow();
        assertThat(heart.metric()).isEqualTo(Metric.HEART_RATE);
        assertThat(heart.period().kind()).isEqualTo(PeriodKind.LAST_WEEK);

        var compare = HealthChatQuestion.parse("compare it with the previous week",
                List.of("my average glucose over the last 7 days"), true, true).orElseThrow();
        assertThat(compare.metric()).isEqualTo(Metric.GLUCOSE_SUMMARY);
        assertThat(compare.period().compare()).isTrue();
    }

    @Test
    void followUpsNeedARestrictedTurnAndKeepBandAndLabWording() {
        assertThat(HealthChatQuestion.parse("وأمس؟", List.of(), true, true)).isEmpty();
        assertThat(HealthChatQuestion.parse("and my band?", List.of("my sleep yesterday"), true, true)).isEmpty();
        assertThat(HealthChatQuestion.parse("and in the lab report?", List.of("my average glucose last week"), true,
                true)).isEmpty();
        assertThat(HealthChatQuestion.parse("why?", List.of("my sleep yesterday"), true, true)).isEmpty();
        assertThat(HealthChatQuestion.parse("What caused my headache yesterday?", List.of("my sleep yesterday"),
                true, true)).isEmpty();
    }

    @Test
    void namedCgmProviderSurvivesADatedFollowUpAndCanBeChanged() {
        assertThat(answered("متوسط السكر من كير لينك هذا الأسبوع").glucoseSource()).isEqualTo(CARELINK_CSV);
        var prior = List.of("my Nightscout glucose last week");
        assertThat(HealthChatQuestion.parse("وآخر أسبوع؟", prior, true, true).orElseThrow().glucoseSource())
                .isEqualTo(NIGHTSCOUT);
        var switched = HealthChatQuestion.parse("and CareLink?", prior, true, true).orElseThrow();
        assertThat(switched.glucoseSource()).isEqualTo(CARELINK_CSV);
        assertThat(switched.period().kind()).isEqualTo(PeriodKind.LAST_WEEK);
    }

    @Test
    void eachFlagGatesItsOwnDomainOnly() {
        assertThat(HealthChatQuestion.parse("كم مشيت خطوة أمس؟", List.of(), false, true)).isEmpty();
        assertThat(HealthChatQuestion.parse("كم مشيت خطوة أمس؟", List.of(), true, false)).isPresent();
        assertThat(HealthChatQuestion.parse("What was my average glucose over the last seven days?", List.of(), true,
                false)).isEmpty();
        assertThat(HealthChatQuestion.parse("What was my average glucose over the last seven days?", List.of(), false,
                true)).isPresent();
        assertThat(HealthChatQuestion.parse("كم مشيت خطوة أمس؟", List.of(), false, false)).isEmpty();
    }
}
