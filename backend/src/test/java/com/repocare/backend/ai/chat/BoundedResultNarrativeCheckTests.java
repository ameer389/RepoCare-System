package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.chat.PersonalMedicalNumericValidator.Rejection;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import com.repocare.backend.ai.response.ResponseContextSerializer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Q4: bounded results are never misstated in generated text, prepared JSON or deterministic output. */
class BoundedResultNarrativeCheckTests {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PersonalMedicalNumericValidator validator = new PersonalMedicalNumericValidator();
    private final PreparedAnswerFormatter formatter = new PreparedAnswerFormatter();

    // The live LIPID_PROFILE report: Non-HDL stored as < 160 mg/dL, reference < 130, flag null.
    private static final Measurement TOTAL = new Measurement("R1", "TOTAL_CHOLESTEROL", "Total", "LIPID_PROFILE", 190.0, "EQ",
            "mg/dL", "LT", null, 200.0, "NORMAL", "2026-10-01", "AVAILABLE");
    private static final Measurement HDL = new Measurement("R1", "HDL_C", "HDL", "LIPID_PROFILE", 50.0, "EQ",
            "mg/dL", "RANGE", 40.0, 60.0, "NORMAL", "2026-10-01", "AVAILABLE");
    private static final Measurement NON_HDL = new Measurement("R1", "NON_HDL_C", "Non-HDL", "LIPID_PROFILE", 160.0, "LT",
            "mg/dL", "LT", null, 130.0, null, "2026-10-01", "AVAILABLE");

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "The Non-HDL result (160 mg/dL) exceeds the guideline threshold.|BOUNDED_VALUE_WITHOUT_COMPARATOR",
            "\"## Non-HDL Cholesterol (160 mg/dL)\nThis marker reflects cholesterol in several particles.\"|BOUNDED_VALUE_WITHOUT_COMPARATOR",
            "Your Non-HDL is 160 mg/dL.|BOUNDED_VALUE_WITHOUT_COMPARATOR",
            "Your Non-HDL cholesterol is 160.0 mg/dL.|BOUNDED_VALUE_WITHOUT_COMPARATOR",
            "Your Non-HDL cholesterol is above 160 mg/dL.|BOUNDED_VALUE_WITHOUT_COMPARATOR",
            "Your Non-HDL cholesterol was measured. It was 160 mg/dL.|BOUNDED_VALUE_WITHOUT_COMPARATOR",
            "Your Non-HDL exceeds the threshold.|BOUNDED_UNSTORED_CLASSIFICATION",
            "Non-HDL cholesterol is above the reference range.|BOUNDED_UNSTORED_CLASSIFICATION",
            "Your Non-HDL cholesterol is less than 160 mg/dL, which is high.|BOUNDED_UNSTORED_CLASSIFICATION",
            "Your Non-HDL cholesterol is less than 160 mg/dL. This value is within the normal range.|BOUNDED_UNSTORED_CLASSIFICATION",
            "الكوليسترول غير HDL ‏160 أعلى من المرجع.|BOUNDED_VALUE_WITHOUT_COMPARATOR",
            "الكوليسترول غير HDL لديك ١٦٠ mg/dL.|BOUNDED_VALUE_WITHOUT_COMPARATOR",
            "الكوليسترول غير HDL لديك ١٦٠٫٠ ملغ/دل.|BOUNDED_VALUE_WITHOUT_COMPARATOR",
            "الكوليسترول غير HDL لديك أعلى من المرجع.|BOUNDED_UNSTORED_CLASSIFICATION",
            "نتيجتك في الكوليسترول غير HDL مرتفعة.|BOUNDED_UNSTORED_CLASSIFICATION",
            "الكوليسترول غير HDL أقل من 160 mg/dL، وهي ضمن المرجع.|BOUNDED_UNSTORED_CLASSIFICATION"})
    void boundMentionsWithoutComparatorAndUnstoredClassificationsAreRejected(String explanation, Rejection expected) throws Exception {
        assertThat(validator.validate(json(explanation), context(AnswerLanguage.EN, TOTAL, HDL, NON_HDL)).rejection())
                .isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Your Non-HDL cholesterol was reported as less than 160 mg/dL, so it cannot be classified from this result.",
            "Your Non-HDL is < 160 mg/dL; the stored reference is < 130 mg/dL.",
            "Your Non-HDL cholesterol is under 160 mg/dL. Discuss it with your doctor.",
            "It is not possible to say whether your Non-HDL is above or below the reference.",
            "Non-HDL cholesterol above 130 mg/dL is generally considered high for adults.",
            "High non-HDL cholesterol is linked to heart risk in general; your result cannot be classified.",
            "cannot be classified",
            "Educational example: 20 of 100 means 20%. Total cholesterol 190 mg/dL is within your reference.",
            "الكوليسترول غير HDL لديك أقل من 160 mg/dL، ولا يمكن تصنيفها من هذه النتيجة.",
            "الكوليسترول غير HDL أقل من ١٦٠ mg/dL.",
            "قيمة الكوليسترول غير HDL لا تزيد عن 160 ملغ/دل والمدى الطبيعي أقل من 130.",
            "لا يمكن معرفة ما إذا كان الكوليسترول غير HDL أعلى من المرجع أو أقل منه."})
    void comparatorKeepingAndUncertainExplanationsAreAccepted(String explanation) throws Exception {
        var decision = validator.validate(json(explanation), context(AnswerLanguage.EN, TOTAL, HDL, NON_HDL));
        assertThat(decision.rejection()).isEqualTo(Rejection.NONE);
        assertThat(decision.accepted()).isTrue();
    }

    @Test
    void theSameNumberAsAnotherMarkersExactValueIsNotABoundMention() throws Exception {
        var ldl = new Measurement("R1", "LDL_C", "LDL", "LIPID_PROFILE", 160.0, "EQ", "mg/dL", "LT", null, 100.0, "HIGH",
                "2026-10-01", "AVAILABLE");
        var c = context(AnswerLanguage.EN, ldl, NON_HDL);
        assertThat(validator.validate(json("Your LDL cholesterol is 160 mg/dL, which is marked high. "
                + "Your Non-HDL cholesterol is less than 160 mg/dL and cannot be classified from this result."), c).accepted()).isTrue();
        assertThat(validator.validate(json("Your LDL is 160 mg/dL and your Non-HDL is 160 mg/dL."), c).rejection())
                .isEqualTo(Rejection.BOUNDED_VALUE_WITHOUT_COMPARATOR);
    }

    @Test
    void aBoundedValueWithAGuaranteedFlagMayUseItsFlagButStillNeedsItsComparator() throws Exception {
        // > 60 with reference >= 60 is NORMAL with certainty.
        var egfr = new Measurement("R1", "EGFR", "eGFR", "KFT", 60.0, "GT", "mL/min/1.73m²", "GTE", 60.0, null, "NORMAL",
                "2026-10-01", "AVAILABLE");
        var c = context(AnswerLanguage.EN, egfr);
        assertThat(validator.validate(json("Your eGFR is greater than 60 mL/min/1.73m², which is within the reference range."), c)
                .accepted()).isTrue();
        assertThat(validator.validate(json("Your eGFR is 60 mL/min/1.73m², which is normal."), c).rejection())
                .isEqualTo(Rejection.BOUNDED_VALUE_WITHOUT_COMPARATOR);
        assertThat(formatter.facts(c)).contains("> 60 mL/min/1.73m²", "within the reference range")
                .doesNotContain("cannot be classified");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"EN|< 160 mg/dL|< 130", "AR|أقل من 160 mg/dL|أقل من 130"})
    void preparedJsonSendsBoundedValuesAndOneSidedReferencesOnlyAsComparatorDisplays(AnswerLanguage language,
            String display, String reference) throws Exception {
        var json = mapper.readTree(new ResponseContextSerializer(mapper).serialize(context(language, TOTAL, HDL, NON_HDL)));
        var nonHdl = json.path("measurements").get(2);
        assertThat(nonHdl.has("value")).isFalse();
        assertThat(nonHdl.has("referenceMax")).isFalse();
        assertThat(nonHdl.path("display").asText()).isEqualTo(display);
        assertThat(nonHdl.path("reference").asText()).isEqualTo(reference);
        assertThat(nonHdl.path("classification").asText()).isEqualTo("INDETERMINATE");
        assertThat(nonHdl.path("valueComparator").asText()).isEqualTo("LT");
        assertThat(nonHdl.toString()).doesNotContain("160.0", ":160");
        // Exact values keep their number; RANGE references keep numeric bounds.
        var hdl = json.path("measurements").get(1);
        assertThat(hdl.path("value").asDouble()).isEqualTo(50.0);
        assertThat(hdl.path("referenceMin").asDouble()).isEqualTo(40.0);
        assertThat(hdl.path("classification").asText()).isEqualTo("NORMAL");
        assertThat(json.path("measurements").get(0).has("referenceMax")).isFalse();
    }

    @Test
    void aValueWithAMissingComparatorIsNeverSentAsABareNumber() throws Exception {
        var unknown = new Measurement("R1", "HDL_C", "HDL", "LIPID_PROFILE", 39.0, null, "mg/dL", "RANGE", 40.0, 60.0, null,
                null, "COMPARATOR_UNAVAILABLE");
        var row = mapper.readTree(new ResponseContextSerializer(mapper).serialize(context(AnswerLanguage.EN, unknown)))
                .path("measurements").get(0);
        assertThat(row.has("value")).isFalse();
        assertThat(row.path("display").isNull()).isTrue();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "EN|- Non-HDL cholesterol: < 160 mg/dL (reference < 130) — no classification in the report; cannot be classified from this result|cannot be classified from this result",
            "AR|- الكوليسترول غير HDL: ⁦< 160 mg/dL⁩ (المرجع ⁦< 130⁩) — بدون تصنيف في التقرير؛ لا يمكن تصنيفها من هذه النتيجة|لا يمكن تصنيفها من هذه النتيجة"})
    void reportRowsKeepTheComparatorAndStateTheUncertaintyOnce(AnswerLanguage language, String row, String phrase) {
        var c = context(language, TOTAL, HDL, NON_HDL);
        String details = formatter.reportDetails(c);
        assertThat(details).contains(row).doesNotContain("Normal ↑", "High ↑", "مرتفع ↑");
        assertThat(details.split(phrase, -1)).hasSize(2);
        // A restated bounded line in the explanation is dropped, never printed as a second uncertainty.
        String answer = formatter.validatedPersonalAnswer(c, List.of(),
                (language == AnswerLanguage.AR ? "الكوليسترول غير HDL: < 160 mg/dL" : "Non-HDL cholesterol: < 160 mg/dL")
                        + "\n\nHDL helps transport cholesterol.");
        assertThat(answer.split(phrase, -1)).hasSize(2);
        assertThat(answer).contains("HDL helps transport cholesterol.");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "EN|QUESTION|**Your Non-HDL cholesterol:** < 160 mg/dL — no classification in the report; cannot be classified from this result (< 130).",
            "EN|NEWEST_REPORT_WITH_RESULT|**Your Non-HDL cholesterol:** < 160 mg/dL — no classification in the report; cannot be classified from this result (< 130). From your report dated 2026-10-01.",
            "AR|QUESTION|**نتيجة الكوليسترول غير HDL:** ⁦< 160 mg/dL⁩ — بدون تصنيف في التقرير؛ لا يمكن تصنيفها من هذه النتيجة (⁦< 130⁩).",
            "AR|NEWEST_REPORT_WITH_RESULT|**نتيجة الكوليسترول غير HDL:** ⁦< 160 mg/dL⁩ — بدون تصنيف في التقرير؛ لا يمكن تصنيفها من هذه النتيجة (⁦< 130⁩). من تقريرك بتاريخ ⁦2026-10-01⁩."})
    void singleFactAndOlderReportAnswersKeepTheComparator(AnswerLanguage language, String scope, String expected) {
        var c = new ResponseContext(Purpose.STORED_FACT, new Language(language, false),
                new Question("What is my non-HDL?", List.of("NON_HDL_C"), null, "GENERAL", false), List.of(NON_HDL), List.of(),
                List.of(), new Coverage(scope, 1, 1, true, null), new Guidance("DIRECT", "BRIEF", List.of()));
        assertThat(formatter.facts(c)).isEqualTo(expected);
    }

    @Test
    void promptSaysTheResultsListAlreadyMarksIndeterminateBoundsSoTheModelNeedNotRepeatIt() {
        String prompt = new AiChatPromptBuilder(mapper).preparedSystemPrompt("policy");
        assertThat(prompt).contains("already marks INDETERMINATE", "never classify them or compare them with the reference",
                "do not need to repeat that sentence").doesNotContain("say it cannot be");
    }

    private String json(String explanation) throws Exception {
        var root = mapper.createObjectNode();
        root.putArray("claims");
        root.put("explanation", explanation);
        return root.toString();
    }

    private static ResponseContext context(AnswerLanguage language, Measurement... rows) {
        return new ResponseContext(Purpose.FULL_REPORT_SUMMARY, new Language(language, false),
                new Question("Explain my report", List.of(), null, "INTERPRETATION", true), List.of(rows), List.of(), List.of(),
                new Coverage("FULL_REPORT", rows.length, rows.length, true, null), new Guidance("DIRECT", "REPORT_OVERVIEW", List.of()));
    }
}
