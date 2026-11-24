package com.repocare.backend.ai.chat;

import static com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.AR;
import static com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.EN;
import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.SourceProjection;
import com.repocare.backend.ai.response.SourceProjection.AlertItem;
import com.repocare.backend.ai.response.SourceProjection.BandReading;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PersonalSourceFormatterTests {
    private static final Instant NOW = Instant.parse("2026-11-24T09:00:00Z");
    private final PersonalSourceFormatter formatter = new PersonalSourceFormatter(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void englishBandReadingsUseFixedNamesRelativeTimesNoteAndFooter() {
        String answer = formatter.answer(band(EN, List.of("heartRate")), "EXPLANATION");
        assertThat(answer).isEqualTo("""
                **Your latest band readings**

                - Heart rate: 75 bpm (5 minutes ago) — within the usual adult resting range (60–100 bpm)
                - Blood oxygen (SpO2): 97% (3 hours ago) — within the usual range (95–100%)
                - Wrist temperature: 33.5 °C (on 21 Nov 2026) — not classified; wrist temperature varies with the environment

                Your newest heart-rate reading looked unreliable and was not used.

                EXPLANATION

                _Informational only, not a diagnosis. Discuss your results with your doctor._""");
    }

    @Test
    void arabicBandReadingsAreLocalizedAndIsolateValues() {
        String answer = formatter.answer(band(AR, List.of("spo2", "bodyTemperature")), null);
        assertThat(answer).startsWith("**آخر قراءات السوار**")
                .contains("- معدل النبض: ⁦75 bpm⁩ (قبل 5 دقائق)",
                        "- نسبة الأكسجين في الدم: ⁦97%⁩ (قبل 3 ساعات)",
                        "- حرارة الرسغ: ⁦33.5 °C⁩ (بتاريخ ⁦2026-11-21⁩)",
                        "بدت أحدث قراءة لنسبة الأكسجين في الدم غير موثوقة ولم تُستخدم.",
                        "بدت أحدث قراءة لحرارة الرسغ غير موثوقة ولم تُستخدم.")
                .endsWith("_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._");
    }

    @Test
    void wristTemperatureIsNeverCalledBodyOrCoreTemperature() {
        for (var language : ResponseContext.AnswerLanguage.values()) {
            String answer = formatter.answer(band(language, List.of("bodyTemperature")), null).toLowerCase();
            assertThat(answer).doesNotContain("body temperature", "core temperature", "bodytemperature", "حرارة الجسم",
                    "درجة حرارة الجسم", "fever", "حمى");
        }
        assertThat(PersonalSourceFormatter.readingName("bodyTemperature", EN)).isEqualTo("Wrist temperature");
        assertThat(PersonalSourceFormatter.readingName("bodyTemperature", AR)).isEqualTo("حرارة الرسغ");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "0|just now|الآن", "59|just now|الآن", "60|1 minute ago|قبل دقيقة", "120|2 minutes ago|قبل دقيقتين",
            "300|5 minutes ago|قبل 5 دقائق", "1260|21 minutes ago|قبل 21 دقيقة", "3600|1 hour ago|قبل ساعة",
            "7200|2 hours ago|قبل ساعتين", "36000|10 hours ago|قبل 10 ساعات", "86399|23 hours ago|قبل 23 ساعة",
            "-120|just now|الآن"})
    void relativeTimeIsLocalized(long secondsAgo, String english, String arabic) {
        Instant at = NOW.minusSeconds(secondsAgo);
        assertThat(formatter.relative(at, NOW, EN)).isEqualTo(english);
        assertThat(formatter.relative(at, NOW, AR)).isEqualTo(arabic);
    }

    @Test
    void readingsOlderThanADayShowTheRiyadhDate() {
        // 22:30 UTC on 20 Nov is already 21 Nov in Riyadh.
        Instant at = Instant.parse("2026-11-20T22:30:00Z");
        assertThat(formatter.relative(at, NOW, EN)).isEqualTo("on 21 Nov 2026");
        assertThat(formatter.relative(at, NOW, AR)).isEqualTo("بتاريخ ⁦2026-11-21⁩");
    }

    @Test
    void alertsUseUserWordsForSeverityAndNeverRawEnums() {
        var alerts = List.of(
                new AlertItem("ABNORMAL_BIOMARKER", "Medical report needs attention",
                        "3 results in this report are outside their reference ranges.", "HIGH", NOW, LocalDate.of(2026, 11, 2)),
                new AlertItem("REPORT_PROCESSING_FAILED", "Report processing failed", "x", "MEDIUM", NOW.minus(Duration.ofDays(2)), null),
                new AlertItem("REPORT_UNSUPPORTED", "Report type not supported", "x", "LOW", NOW.minus(Duration.ofDays(3)), null),
                new AlertItem("SOMETHING_NEW", "**New** alert", "Stored English text.", "UNKNOWN_LEVEL", null, null));
        String en = formatter.answer(alerts(EN, alerts), "EXPLANATION");
        assertThat(en).startsWith("**Your active health alerts**")
                .contains("- **Medical report needs attention** — important. 3 results in this report are outside their reference ranges. (24 Nov 2026; report dated 2 Nov 2026)",
                        "- **Report processing failed** — needs attention. We couldn't process this medical report. You can try again. (22 Nov 2026)",
                        "- **Report type not supported** — for your information.",
                        "- **New alert**. Stored English text.")
                .doesNotContain("HIGH", "MEDIUM", "LOW", "UNKNOWN_LEVEL", "SOMETHING_NEW", "ABNORMAL_BIOMARKER");
        String ar = formatter.answer(alerts(AR, alerts), null);
        assertThat(ar).startsWith("**تنبيهاتك الصحية النشطة**")
                .contains("- **تقرير طبي يحتاج انتباهًا** — مهم. ⁦3⁩ نتائج في هذا التقرير خارج المرجع. (⁦2026-11-24⁩، تاريخ التقرير ⁦2026-11-02⁩)",
                        "- **تعذرت معالجة التقرير** — يحتاج انتباهًا.", "- **نوع التقرير غير مدعوم** — للاطلاع.", "- **تنبيه صحي**")
                .doesNotContain("HIGH", "MEDIUM", "LOW", "Stored English text", "Medical report needs attention");
    }

    @Test
    void emptyAndMealMessagesAreFixed() {
        assertThat(formatter.empty(emptyBand(EN))).isEqualTo("No recent valid readings from your band yet.");
        assertThat(formatter.empty(emptyBand(AR))).isEqualTo("لا توجد قراءات حديثة صالحة من السوار حتى الآن.");
        assertThat(PersonalSourceFormatter.mealUnavailable(EN)).isEqualTo("Meal analysis isn't available in chat yet; open the Meals page.");
        assertThat(PersonalSourceFormatter.mealUnavailable(AR)).isEqualTo("تحليل الوجبات غير متاح في المحادثة حاليًا؛ افتح صفحة الوجبات.");
    }

    private SourceProjection band(ResponseContext.AnswerLanguage language, List<String> unreliable) {
        return new SourceProjection(SourceProjection.Kind.BAND_READINGS, new ResponseContext.Language(language, false), "q",
                List.of(new BandReading("heartRate", 75.0, NOW.minusSeconds(310)),
                        new BandReading("spo2", 97.0, NOW.minus(Duration.ofHours(3)).minusSeconds(60)),
                        new BandReading("bodyTemperature", 33.50, Instant.parse("2026-11-21T08:00:00Z"))),
                unreliable, List.of(), Map.of());
    }

    private SourceProjection emptyBand(ResponseContext.AnswerLanguage language) {
        return new SourceProjection(SourceProjection.Kind.BAND_READINGS, new ResponseContext.Language(language, false), "q",
                List.of(), List.of(), List.of(), Map.of());
    }

    private SourceProjection alerts(ResponseContext.AnswerLanguage language, List<AlertItem> items) {
        return new SourceProjection(SourceProjection.Kind.HEALTH_ALERTS, new ResponseContext.Language(language, false), "q",
                List.of(), List.of(), items, Map.of());
    }
}
