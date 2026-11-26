package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Q9: when a personal explanation is rejected, the answer is a deterministic Report Insights knowledge-base explanation
 * (RC_INSIGHTS_V1) with the fact line and footer, never a bare fact and never "could not be verified"; organ questions
 * get the panel rows with a fixed sentence; model footers and a restated fact line are dropped from accepted text.
 */
class KnowledgeBaseAnswerTests {

    private final PreparedAnswerFormatter formatter = new PreparedAnswerFormatter();

    @Test
    void aSingleResultGetsWhatTheMarkerMeasuresAndItsDirectionThenTheFactAndFooter() {
        String answer = formatter.knowledgeBaseAnswer(context(Purpose.PERSONAL_INTERPRETATION, AnswerLanguage.EN,
                m("CREATININE", "Creatinine", "KFT", 1.45, "HIGH")));

        assertThat(answer).startsWith("Creatinine is a waste product made by your muscles")
                .contains("A high creatinine can be related to", "**Your Creatinine:** 1.45 mg/dL — High ↑ (0.7–1.2).")
                .endsWith(PersonalSourceFormatter.FOOTER_EN)
                .doesNotContain("could not be verified", GeneralKnowledgePolicy.NOTE_EN);
    }

    @Test
    void anArabicSingleResultUsesTheArabicTexts() {
        String answer = formatter.knowledgeBaseAnswer(context(Purpose.PERSONAL_INTERPRETATION, AnswerLanguage.AR,
                m("SODIUM", "Sodium", "KFT", 132.0, "LOW")));

        assertThat(answer).contains("انخفاض الصوديوم قد يرتبط", "نتيجة الصوديوم").endsWith(PersonalSourceFormatter.FOOTER_AR)
                .doesNotContain("تعذر التحقق من الشرح", GeneralKnowledgePolicy.NOTE_AR);
    }

    @Test
    void aResultWithinTheRangeGetsTheFixedWithinSentence() {
        String answer = formatter.knowledgeBaseAnswer(context(Purpose.PERSONAL_INTERPRETATION, AnswerLanguage.EN,
                m("HGB", "Hemoglobin", "CBC", 14.5, "NORMAL")));

        assertThat(answer).startsWith("Hemoglobin is a protein in red blood cells")
                .contains(KnowledgeBaseExplanations.NORMAL_EN).endsWith(PersonalSourceFormatter.FOOTER_EN);
    }

    @Test
    void aDirectionWithoutKnowledgeBaseTextGetsTheGenericLocalizedSentence() {
        // EGFR has no "high" text in RC_INSIGHTS_V1.
        var high = m("EGFR", "eGFR", "KFT", 130.0, "HIGH");
        assertThat(KnowledgeBaseExplanations.direction(high, AnswerLanguage.EN)).isEqualTo(
                "This result is above its reference range. Your doctor can explain what it means for you.");
        assertThat(KnowledgeBaseExplanations.direction(high, AnswerLanguage.AR)).isEqualTo(KnowledgeBaseExplanations.HIGH_AR);
        // LDL_C has no "low" text.
        assertThat(KnowledgeBaseExplanations.direction(m("LDL_C", "LDL", "LIPID_PROFILE", 40.0, "LOW"), AnswerLanguage.EN))
                .isEqualTo(KnowledgeBaseExplanations.LOW_EN);
        assertThat(KnowledgeBaseExplanations.direction(m("LDL_C", "LDL", "LIPID_PROFILE", 40.0, null), AnswerLanguage.AR))
                .isEqualTo(KnowledgeBaseExplanations.UNCLASSIFIED_AR);
    }

    @Test
    void directionSentencesNeverSayTheRangeIsTheReportsBecauseTheFlagMayComeFromAStandardRange() {
        // RI-1 / HS-1 follow-up: a built-in band or trusted fallback flag has no range printed on the report.
        for (String flag : new String[] {"HIGH", "LOW", "NORMAL"}) {
            var band = m("EGFR", "eGFR", "KFT", 90.0, flag);
            assertThat(KnowledgeBaseExplanations.direction(band, AnswerLanguage.EN))
                    .doesNotContainIgnoringCase("report").doesNotContain("provided").doesNotContain("printed");
            assertThat(KnowledgeBaseExplanations.direction(band, AnswerLanguage.AR)).doesNotContain("التقرير");
        }
        assertThat(KnowledgeBaseExplanations.direction(m("LDL_C", "LDL", "LIPID_PROFILE", 90.0, "LOW"),
                AnswerLanguage.EN)).doesNotContainIgnoringCase("report");
    }

    @Test
    void aReportSummaryGetsOneKnowledgeBaseSentencePerResultOutsideTheRange() {
        String answer = formatter.knowledgeBaseAnswer(context(Purpose.FULL_REPORT_SUMMARY, AnswerLanguage.EN,
                m("ALT", "ALT", "LFT", 68.0, "HIGH"), m("SODIUM", "Sodium", "KFT", 132.0, "LOW"),
                m("AST", "AST", "LFT", 29.0, "NORMAL")));

        assertThat(answer).startsWith("**Summary:**").contains("**Outside the reference range**",
                "A high ALT is often related to", "A low sodium can be related to", "**Other results**")
                .doesNotContain("AST is", "could not be verified").endsWith(PersonalSourceFormatter.FOOTER_EN);
        assertThat(answer.indexOf("A high ALT")).isGreaterThan(answer.indexOf("**Outside the reference range**"))
                .isLessThan(answer.indexOf("**Other results**"));
    }

    @Test
    void anOrganQuestionShowsOnlyThatPanelWithTheFixedSentenceAndNoOrganConclusion() {
        var context = context(Purpose.FULL_REPORT_SUMMARY, AnswerLanguage.AR, m("ALT", "ALT", "LFT", 68.0, "HIGH"),
                m("AST", "AST", "LFT", 29.0, "NORMAL"), m("CREATININE", "Creatinine", "KFT", 1.45, "HIGH"));

        String answer = formatter.organAnswer(context, "LFT");

        assertThat(answer).startsWith("لا يمكن الحكم على صحة الكبد من نتائج التحاليل وحدها.")
                .contains("ALT", "AST", "ارتفاع ALT").doesNotContain("الكرياتينين", "1.45", "كبدك سليم.")
                .endsWith(PersonalSourceFormatter.FOOTER_AR);
        assertThat(formatter.organAnswer(context(Purpose.FULL_REPORT_SUMMARY, AnswerLanguage.EN,
                m("CREATININE", "Creatinine", "KFT", 1.45, "HIGH")), "KFT"))
                .startsWith("Kidney health can't be judged from lab results alone.");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "_Informational only, not a diagnosis. Discuss your results with your doctor._",
            "*This information is for informational purposes only and is not medical advice.*",
            "_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._",
            "Note: This is not a diagnosis; consult your doctor."})
    void aFooterTheModelWroteIsDropped(String footer) {
        var c = context(Purpose.PERSONAL_INTERPRETATION, AnswerLanguage.EN, m("SODIUM", "Sodium", "KFT", 132.0, "LOW"));
        String text = "Sodium helps balance fluids in the body.\n\n" + footer;
        assertThat(formatter.withoutDuplicatedLines(c, text)).isEqualTo("Sodium helps balance fluids in the body.");
    }

    @Test
    void aLeadingLineRestatingTheFactLineIsDropped() {
        // Live C4: "and my sodium?" restated the fact line before the explanation.
        var c = context(Purpose.PERSONAL_INTERPRETATION, AnswerLanguage.EN, m("SODIUM", "Sodium", "KFT", 132.0, "LOW"));
        String text = "**Your Sodium:** 132 mmol/L — Low ↓ (135–145).\n\nSodium helps balance fluids in the body.";
        assertThat(formatter.withoutDuplicatedLines(c, text)).isEqualTo("Sodium helps balance fluids in the body.");
        var ar = context(Purpose.PERSONAL_INTERPRETATION, AnswerLanguage.AR, m("SODIUM", "Sodium", "KFT", 132.0, "LOW"));
        assertThat(formatter.withoutDuplicatedLines(ar, "الصوديوم لديك 132 mmol/L وهو منخفض.\nالصوديوم يساعد على توازن السوائل."))
                .isEqualTo("الصوديوم يساعد على توازن السوائل.");
    }

    @Test
    void anExplanationThatOnlyMentionsTheValueInALongerSentenceIsKept() {
        var c = context(Purpose.PERSONAL_INTERPRETATION, AnswerLanguage.EN, m("SODIUM", "Sodium", "KFT", 132.0, "LOW"));
        String text = "Your sodium of 132 mmol/L is a little below the reference range, and sodium is the main salt that "
                + "helps your body hold the right amount of water in and around its cells and keeps nerves working.";
        assertThat(formatter.withoutDuplicatedLines(c, text)).isEqualTo(text);
        String plain = "A plain closing line about discussing your results with your doctor.";
        assertThat(formatter.withoutDuplicatedLines(c, "Sodium helps.\n" + plain)).isEqualTo("Sodium helps.\n" + plain);
    }

    private static Measurement m(String code, String name, String panel, Double value, String flag) {
        boolean lipid = "LDL_C".equals(code);
        return new Measurement("R1", code, name, panel, value, "EQ", code.equals("SODIUM") ? "mmol/L" : code.equals("HGB")
                ? "g/dL" : code.startsWith("A") ? "U/L" : "mg/dL", lipid ? "LT" : "RANGE", lipid ? null : 0.7,
                lipid ? 130.0 : 1.2, flag, "2026-11-21", "AVAILABLE");
    }

    private static ResponseContext context(Purpose purpose, AnswerLanguage language, Measurement... rows) {
        return new ResponseContext(purpose, new Language(language, false),
                new Question("q", List.of(), null, "INTERPRETATION", true), List.of(rows), List.of(), List.of(),
                new Coverage("FULL_REPORT", rows.length, rows.length, true, null),
                new Guidance("ANSWER_REQUEST_FIRST", "CONCISE_EXPLANATION", List.of()), true);
    }
}
