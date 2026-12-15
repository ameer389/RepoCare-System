package com.repocare.backend.ai.healthdata;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import com.repocare.backend.firebase.repository.InMemoryGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.InMemoryGlucoseSourceRepository;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.analytics.AnalyticsPolicy;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * CGM glucose answers through the real GlucoseAnalyticsService over synthetic in-memory records. Expected values are
 * worked out by hand. Now is 2026-12-15T09:00Z (12:00 Asia/Riyadh).
 */
class GlucoseChatAnswerTests {

    private static final ZoneId RIYADH = ZoneId.of("Asia/Riyadh");
    private static final Instant NOW = Instant.parse("2026-12-15T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String OWNER = "uid-owner";
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal(OWNER, null, null, true);
    private final InMemoryGlucoseRecordRepository records = new InMemoryGlucoseRecordRepository();
    private final InMemoryGlucoseSourceRepository sources = new InMemoryGlucoseSourceRepository();
    private final GlucoseIngestionService ingestion = new GlucoseIngestionService(
            new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
            new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, CLOCK);
    private final GlucoseAnalyticsService analytics = new GlucoseAnalyticsService(records, sources,
            AnalyticsPolicy.DEFAULT, CLOCK);
    private final HealthDataChatService service = new HealthDataChatService(null,
            new GlucoseChatRetriever(analytics, RIYADH), false, true, CLOCK, RIYADH);

    private static Instant riyadh(LocalDate date) {
        return date.atStartOfDay(RIYADH).toInstant();
    }

    /** Five-minute Nightscout readings from {@code start} up to (not including) now. */
    private void nightscout(String uid, Instant start, Function<Instant, Double> value) {
        List<RawGlucoseRecord> raws = new ArrayList<>();
        int i = 0;
        for (Instant at = start; at.isBefore(NOW); at = at.plus(Duration.ofMinutes(5)))
            raws.add(GlucoseFixtures.reading("ns-" + i++, at, value.apply(at)));
        ingestion.ingestReadings(uid, GlucoseFixtures.NIGHTSCOUT, raws, null);
    }

    private String ask(String question) {
        return service.answer(owner, question, List.of(), null, AnswerLanguage.EN).orElseThrow().text();
    }

    /** Alternating 100 / 200 mg/dL: mean 150, SD 50, CV 33.3%, half in range, half above, none below. */
    private void alternating(Instant start) {
        nightscout(OWNER, start, at -> (at.getEpochSecond() / 300) % 2 == 0 ? 100.0 : 200.0);
    }

    @Test
    void thirtyDayAnswerShowsTheAnalyticsNumbersAndGmiOnlyWhenRepresentative() {
        alternating(riyadh(LocalDate.of(2026, 11, 16)));
        String answer = ask("What was my average CGM glucose over the last 30 days?");
        // 29.5 observed days × 288 readings = 8,496. GMI = 3.31 + 0.02392 × 150 = 6.898 → 6.9%.
        assertThat(answer).contains("**Glucose (CGM) — Nightscout**",
                "the last 30 days (including today), 2026-11-16 to 2026-12-15 (Asia/Riyadh)",
                "• Readings: 8,496", "data sufficiency: representative", "• Average glucose: 150 mg/dL",
                "• Time in Range (TIR, 70–180 mg/dL): 50.0%", "• Time Above Range (TAR, above 180 mg/dL): 50.0%",
                "• Time Below Range (TBR, below 70 mg/dL): 0.0%", "• GMI: 6.9% (an estimate from CGM average glucose, "
                        + "not a laboratory HbA1c)", "• Variability (CV): 33.3%", "not a laboratory glucose test");
    }

    @Test
    void sevenDaysAreDescriptiveSoGmiIsWithheld() {
        alternating(riyadh(LocalDate.of(2026, 11, 16)));
        String answer = ask("What was my average glucose over the last seven days?");
        assertThat(answer).contains("2026-12-09 to 2026-12-15", "data sufficiency: limited (descriptive only)",
                "• Average glucose: 150 mg/dL", "• GMI: not shown because the data is not enough",
                "not a representative summary of the period (the period observed so far is shorter than 14 full days)")
                .doesNotContain("6.9%", "coverage is below");
    }

    @Test
    void lowCoverageIsTheStatedReasonOnlyWhenTheAnalyticsServiceGivesIt() {
        // Readings for the last 13.5 days only, in a 30-day window: coverage under 70%, period long enough.
        alternating(riyadh(LocalDate.of(2026, 12, 2)));
        String answer = ask("What was my average glucose over the last 30 days?");
        assertThat(answer).contains("data sufficiency: limited (descriptive only)",
                "not a representative summary of the period (sensor coverage is below 70%)")
                .doesNotContain("shorter than");
    }

    @Test
    void repeatedHighsAreReportedWithTheirTimeBlockAndNoCause() {
        // Every day 13:00–14:00 Riyadh at 280 mg/dL (above the 250 episode threshold), otherwise 120.
        nightscout(OWNER, riyadh(LocalDate.of(2026, 11, 30)), at -> {
            int hour = at.atZone(RIYADH).getHour();
            return hour == 13 ? 280.0 : 120.0;
        });
        String answer = service.answer(owner, "متى يتكرر ارتفاع السكر عندي؟", List.of(), null, AnswerLanguage.AR)
                .orElseThrow().text();
        // 14-day default 2026-12-02..2026-12-15; today's 12:00–15:00 block is not yet observed: 13 eligible days.
        assertThat(answer).contains("ارتفاع متكرر (أعلى من 250 mg/dL) يبدأ بين", "12:00–15:00", "في 13 من 13 أيام مؤهلة",
                "ولا يحدد سببها");
    }

    @Test
    void previousWeekComparisonUsesOneSourceAndShowsTheDifference() {
        // Before 2026-12-09 Riyadh: 120; from then on: 160. All in range.
        Instant switchAt = riyadh(LocalDate.of(2026, 12, 9));
        nightscout(OWNER, riyadh(LocalDate.of(2026, 12, 1)), at -> at.isBefore(switchAt) ? 120.0 : 160.0);
        String answer = ask("How has my glucose changed compared with the previous week?");
        assertThat(answer).contains("**Glucose comparison (CGM) — Nightscout**",
                "the last 7 days (including today), 2026-12-09 to 2026-12-15",
                "**Compared with:** the last 7 days (including today), 2026-12-02 to 2026-12-08",
                "• Average glucose: 160 mg/dL", "• Average glucose: 120 mg/dL", "average +40 mg/dL",
                "TIR 0.0 percentage points");
    }

    @Test
    void calendarWeekComparisonInProgressIsNotForced() {
        alternating(riyadh(LocalDate.of(2026, 12, 1)));
        String answer = ask("compare my CGM glucose this week with last week");
        assertThat(answer).startsWith("Glucose comparisons need two complete periods of the same length")
                .doesNotContain("mg/dL");
    }

    @Test
    void anotherUserGetsNoReadingsAndNoUserHasMissingDataShownAsZero() {
        alternating(riyadh(LocalDate.of(2026, 12, 1)));
        var other = new AuthenticatedFirebasePrincipal("uid-other", null, null, true);
        String answer = service.answer(other, "my average CGM glucose over the last 7 days", List.of(), null,
                AnswerLanguage.EN).orElseThrow().text();
        assertThat(answer).contains("No CGM readings from Nightscout or CareLink are stored for this period.")
                .doesNotContain("150", "0.0%", "Average glucose");
    }

    @Test
    void sourcesAreNeverCombined() {
        alternating(riyadh(LocalDate.of(2026, 12, 1)));
        List<RawGlucoseRecord> csv = new ArrayList<>();
        for (int i = 0; i < 12; i++)
            csv.add(GlucoseFixtures.csvReading("2026-12-10 0" + (i / 6) + ":" + (i % 6) + "0", "Asia/Riyadh", 300.0));
        ingestion.ingestReadings(OWNER, GlucoseFixtures.CSV, csv, null);
        String answer = ask("my average CGM glucose over the last 7 days");
        // The 300 mg/dL CSV readings are listed, not mixed in: the mean stays 150.
        assertThat(answer).contains("— Nightscout", "• Average glucose: 150 mg/dL",
                "Other sources with readings in this period were not combined: CareLink CSV (12 readings)");
    }

    @Test
    void labAndHbA1cQuestionsAreNotAnsweredHere() {
        assertThat(service.answer(owner, "What is my HbA1c?", List.of(), null, AnswerLanguage.EN)).isEmpty();
        assertThat(service.answer(owner, "my glucose in my latest lab report", List.of(), null, AnswerLanguage.EN)).isEmpty();
        assertThat(service.answer(owner, "What is my glucose?", List.of(), null, AnswerLanguage.EN)).isEmpty();
        // Google Health questions are not recognized while only the glucose flag is on.
        assertThat(service.answer(owner, "كم مشيت خطوة أمس؟", List.of(), null, AnswerLanguage.AR)).isEmpty();
    }

    @Test
    void explicitlyRequestedProviderSuppliesTheSummaryAndBothComparisonPeriods() {
        alternating(riyadh(LocalDate.of(2026, 12, 1)));
        var csv = List.of(GlucoseFixtures.csvReading("2026-12-03 06:00", "Asia/Riyadh", 200.0),
                GlucoseFixtures.csvReading("2026-12-10 06:00", "Asia/Riyadh", 240.0));
        ingestion.ingestReadings(OWNER, GlucoseFixtures.CSV, csv, null);

        assertThat(ask("my CareLink glucose last week")).contains("— CareLink CSV", "Average glucose: 240 mg/dL")
                .doesNotContain("— Nightscout", "150 mg/dL");
        assertThat(ask("my Nightscout glucose last week")).contains("— Nightscout", "Average glucose: 150 mg/dL")
                .doesNotContain("— CareLink CSV", "240 mg/dL");
        assertThat(ask("compare my CareLink glucose with the previous week"))
                .contains("— CareLink CSV", "Average glucose: 240 mg/dL", "Average glucose: 200 mg/dL", "+40 mg/dL");
    }

    @Test
    void anEmptyRequestedProviderDoesNotFallBackToTheOtherProvider() {
        alternating(riyadh(LocalDate.of(2026, 12, 1)));
        assertThat(ask("my CareLink glucose last week"))
                .contains("No CGM readings from CareLink CSV are stored for this period")
                .doesNotContain("Average glucose", "150 mg/dL");
    }
}
