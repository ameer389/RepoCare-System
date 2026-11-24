package com.repocare.backend.ai.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.*;

class PersonalNarrativePolicyTests {
    private final PersonalMedicalNumericValidator validator = new PersonalMedicalNumericValidator();
    private final ObjectMapper mapper = new ObjectMapper();
    private final PreparedAnswerFormatter formatter = new PreparedAnswerFormatter();

    @ParameterizedTest
    @ValueSource(strings = {
        "## فهم التقرير\n\n1. يساعد HDL على نقل الكوليسترول إلى الكبد.\n2. بعض القيم غير متوفرة؛ لا نستنتج منها تشخيصًا.\n\n### خطوات عامة\n- قد يفيد النشاط المنتظم والغذاء المتوازن. ناقش التقرير مع الطبيب في سياق حالتك.",
        "## General educational information\n\n1. HDL helps transport cholesterol to the liver.\n2. Missing measurements limit interpretation.\n\n### Next steps\n- A balanced diet and regular activity support general health. Discuss the findings with a clinician; this report alone cannot establish a diagnosis.",
        "### الخلاصة\n١. تصنيف HDL ضمن المرجع المحفوظ.\n٢. لا يوجد تصنيف محفوظ للكوليسترول غير النافع.\n\nHDL and non-HDL describe different aspects of cholesterol transport. Missing results remain unknown."
    })
    void naturalProseIsDisplayedWithoutRepeatedClaims(String explanation) throws Exception {
        var decision = validator.validate(json(explanation, true), context(List.of(), true));
        assertThat(decision.accepted()).isTrue();
        assertThat(decision.explanation()).isEqualTo(explanation.strip());
        String answer = formatter.validatedPersonalAnswer(context(List.of(), true), decision.educationQuotes(), decision.explanation());
        assertThat(answer).contains(explanation.replace("General educational information", "معلومات توضيحية")).contains("HDL", "50 mg/dL")
                .doesNotContain("معلومات تعليمية مولدة", "> ");
    }

    @Test
    void legacyDetailedExplanationIsParsedForSafetyWithoutAnIndependentNarrativeCap() throws Exception {
        String explanation = "## Understanding the report\n\n" +
                "HDL participates in cholesterol transport. A stored classification describes the report's comparison with its reference; it does not establish a diagnosis. Missing results cannot be inferred from other markers. Discuss the overall findings with a clinician.\n\n".repeat(10);
        assertThat(explanation.length()).isGreaterThan(2000);
        var decision = validator.validate(json(explanation, true), context(List.of(), false));
        assertThat(decision.accepted()).isTrue();
        assertThat(decision.explanation()).isEqualTo(explanation.strip());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "### شرح عام\n١. يساعد HDL في نقل الكوليسترول.\n٢. مثال تعليمي افتراضي: ٢٠ من كل ١٠٠ تعني ٢٠٪، وليست قياسًا أو تقديرًا لخطر المريض.\nناقش النتائج غير المتوفرة مع الطبيب.",
        "## Education\n1. HDL and non-HDL describe different aspects of cholesterol transport.\n2. In a hypothetical study, 20 of 100 participants means 20%, not your personal risk.\n\nDiscuss a balanced diet and regular activity with your clinician.",
        "For an educational example dated 2026, a value < 10 means less than 10; it is not a measurement from your report. Missing results cannot be inferred from relationships between markers."
    })
    void educationalNumericProseIsDisplayedWithoutBlanketRejection(String explanation) throws Exception {
        var c = context(List.of(), true);
        var decision = validator.validate(json(explanation, false), c);
        assertThat(decision.accepted()).isTrue();
        assertThat(formatter.validatedPersonalAnswer(c, decision.educationQuotes(), decision.explanation()))
                .contains(explanation.replace("General educational information", "معلومات توضيحية")).contains("HDL", "50 mg/dL");
    }

    @Test
    void absentUnusedLegacyEducationArrayDoesNotInvalidateStructuredExplanation() throws Exception {
        assertThat(validator.validate(json("HDL helps transport cholesterol. Some results remain unavailable.", false),
                context(List.of(), false)).accepted()).isTrue();
    }

    @Test
    void verifiedEducationalNumbersAndEnglishQuotationAreValidatedButTheQuoteIsNotShownInArabic() throws Exception {
        var source = new MayoEvidence("M1", "STANDARD", "v1", "Synthetic", "Education", 1, 1, 1,
                "This general educational example has 2 sections.");
        var c = context(List.of(source), true);
        String explanation = "## توضيح\nيساعد HDL على نقل الكوليسترول إلى الكبد. المثال التعليمي المرفق يتكون من 2 قسمين، وليس قياسًا للمريض. ناقش النتائج مع طبيبك.";
        String output = mapper.writeValueAsString(Map.of("claims", List.of(), "explanation", explanation,
                "education", List.of(Map.of("label", "M1", "quote", source.text()))));
        var decision = validator.validate(output, c);
        assertThat(decision.accepted()).isTrue();
        assertThat(decision.educationQuotes()).containsExactly(source.text());
        // Q10 (live H5): the English quote stays validated as verbatim but is not shown in an Arabic answer.
        assertThat(formatter.validatedPersonalAnswer(c, decision.educationQuotes(), decision.explanation()))
                .contains("HDL", "50 mg/dL", explanation)
                .doesNotContain(source.text(), "مايو كلينك");
        assertThat(validator.validate(output.replace("2 sections", "3 sections"), c).accepted()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Your HDL appears to be around 999 mg/dL.", "٢. نتيجة HDL هي ٩٩٩.",
            "1. NON_HDL_C = 160 mg/dL.", "1. Your triglycerides are 120 mg/dL.",
            "1. Your HDL reference is < 70 mg/dL.", "1. Discuss the results.\n\n160 mg/dL"})
    void unrecognizedFreeProseDocumentsResidualSemanticLimitation(String explanation) throws Exception {
        var c = context(List.of(), false);
        var decision = validator.validate(json(explanation, true), c);
        assertThat(decision.accepted()).isTrue();
        assertThat(formatter.validatedPersonalAnswer(c, decision.educationQuotes(), decision.explanation()))
                .contains(explanation.replace("General educational information", "معلومات توضيحية"))
                .contains("HDL", "50 mg/dL", "40–60");
        assertThat(c.measurements()).hasSize(1);
        assertThat(c.measurements().get(0).value()).isEqualTo(50.0);
    }

    @Test
    void structuralIntegrityAndCompletePreparedCoverageRemainRequired() throws Exception {
        var c = context(List.of(), false);
        for (String output : List.of("{\"claims\":[],\"explanation\":", "{\"explanation\":\"Natural prose\"}",
                "{\"claims\":[],\"explanation\":\"Text\",\"results\":[]}",
                "{\"claims\":[],\"explanation\":\"Text\",\"education\":null}")) {
            assertThat(validator.validate(output, c).accepted()).isFalse();
        }
        var incomplete = new ResponseContext(c.purpose(), c.language(), c.question(), c.measurements(), c.processedFacts(),
                c.mayoEvidence(), new Coverage("FULL_REPORT", 8, 1, false, "UNREPRESENTABLE_MEASUREMENT"), c.guidance());
        assertThat(validator.validate(json("A natural explanation.", true), incomplete).accepted()).isFalse();
    }

    @Test
    void rejectionMetadataDistinguishesStructureFromClaimsWithoutResponseContent() throws Exception {
        var c = context(List.of(), false);
        var parse = validator.validate("{", c);
        assertThat(parse.rejection()).isEqualTo(PersonalMedicalNumericValidator.Rejection.JSON_PARSE);
        assertThat(parse.exceptionClass()).isNotBlank();
        assertThat(parse.explanation()).isEmpty();
        assertThat(parse.educationQuotes()).isEmpty();
        assertThat(validator.validate("{\"claims\":[],\"unexpected\":true}", c).rejection())
                .isEqualTo(PersonalMedicalNumericValidator.Rejection.SCHEMA);
        assertThat(validator.validate("{\"claims\":[{\"kind\":\"RESULT\",\"index\":0,\"canonicalCode\":\"HDL_C\","
                + "\"value\":999,\"comparator\":\"EQ\",\"unit\":\"mg/dL\"}],\"explanation\":\"Natural prose.\"}", c).rejection())
                .isEqualTo(PersonalMedicalNumericValidator.Rejection.STRUCTURED_CLAIM);
    }

    @Test
    void combinedOutputIsBoundedWithoutTruncatingResults() throws Exception {
        var c = context(List.of(), false);
        int budget = 8000 - formatter.personalFindings(c).length() - 2;
        assertThat(validator.validate(json("a".repeat(budget), false), c).accepted()).isTrue();
        assertThat(validator.validate(json("a".repeat(budget + 1), false), c).rejection())
                .isEqualTo(PersonalMedicalNumericValidator.Rejection.NONE);
        assertThat(validator.validate(json("a".repeat(8001), false), c).rejection())
                .isEqualTo(PersonalMedicalNumericValidator.Rejection.NONE);
    }
    @ParameterizedTest
    @CsvSource({"LT,160,less than, true", "LTE,160,less than or equal to,true",
            "GT,100,greater than,true", "GTE,100,greater than or equal to,true",
            "LT,130,less than,false", "GTE,130,greater than or equal to,false"})
    void boundExplanationsPreserveStrictnessAndOnlyStateDemonstrableAmbiguity(
            String comparator, double value, String meaning, boolean straddles) {
        var c = context(List.of(), false);
        var row = new Measurement("R1", "NON_HDL_C", "Non-HDL", "LIPID_PROFILE", value, comparator,
                "mg/dL", "LT", null, 130.0, null, null, "AVAILABLE");
        var bound = new ResponseContext(c.purpose(), c.language(), c.question(), List.of(row), c.processedFacts(),
                c.mayoEvidence(), c.coverage(), c.guidance());
        String answer = formatter.validatedPersonalAnswer(bound, List.of(), "Natural educational explanation.");
        assertThat(answer).contains("Natural educational explanation.", "no classification in the report")
                .doesNotContain("Stored flag: HIGH", "Stored flag: NORMAL");
        // Q4: the separate uncertainty paragraph is gone; the result row states it once, only for real ambiguity.
        assertThat(answer.split("cannot be classified from this result", -1)).hasSize(straddles ? 2 : 1);
        assertThat(answer).contains(new java.text.DecimalFormat("0.##").format(value) + " mg/dL")
                .doesNotContain("not as an exact measurement", "the actual value could fall within or outside");
    }

    @ParameterizedTest
    @CsvSource({"EQ,'',true", "LT,< ,true", "LTE,≤ ,true", "GT,> ,true", "GTE,≥ ,true",
            "EQ,'',false", "LT,< ,false", "LTE,≤ ,false", "GT,> ,false", "GTE,≥ ,false"})
    void labelledMeasurementRepairUsesEveryComparatorAndPreservesEducation(String comparator, String symbol, boolean arabic) throws Exception {
        var c = context(List.of(), arabic);
        var row = new Measurement("R1", "GLUCOSE_FASTING", "Fasting glucose", "BLOOD_GLUCOSE", 100.0, comparator,
                "mg/dL", "LT", null, 90.0, null, null, "AVAILABLE");
        var prepared = new ResponseContext(c.purpose(), c.language(), c.question(), List.of(row), c.processedFacts(),
                c.mayoEvidence(), c.coverage(), c.guidance());
        String education = arabic ? "## توضيح\nمثال تعليمي: 20 من 100 تعني 20٪. ناقش التقرير مع الطبيب."
                : "## Education\nExample: 20 of 100 means 20%. Discuss this report with your clinician.";
        String narrative = education + "\n\nGLUCOSE_FASTING: > 999 mg/dL\n"
                + (arabic ? "هذه النتيجة مرتفعة." : "This result is elevated above 90 mg/dL.") + "\n\n" + education;
        var decision = validator.validate(json(narrative, false), prepared);
        String operator = symbol == null || symbol.isEmpty() ? "" : symbol.strip() + " ";
        if (!comparator.equals("EQ")) {
            // Q4: "This result is elevated" about a bounded value with no stored flag is now rejected (numeric
            // fallback, deterministic results only) instead of being repaired.
            assertThat(decision.rejection()).isEqualTo(PersonalMedicalNumericValidator.Rejection.BOUNDED_UNSTORED_CLASSIFICATION);
        } else {
            assertThat(decision.accepted()).isTrue();
            String answer = formatter.validatedPersonalAnswer(prepared, decision.educationQuotes(), decision.explanation());
            assertThat(answer).contains(education, operator + "100 mg/dL",
                    arabic ? "بدون تصنيف في التقرير" : "no classification in the report")
                    .doesNotContain("999", "This result is elevated", "هذه النتيجة مرتفعة", "Stored flag: HIGH");
        }
        assertThat(prepared.measurements().get(0)).isEqualTo(row);

        String embedded = education + "\n\n" + (arabic
                ? "نتيجة GLUCOSE_FASTING بقيمة 999.5 mg/dL. بناءً على المرجع المخزن، هذه القيمة أقل من 90 mg/dL. "
                : "Your GLUCOSE_FASTING has a value of 999.5 mg/dL. Based on the stored reference, this value is below 90 mg/dL. ")
                + education;
        var embeddedDecision = validator.validate(json(embedded, false), prepared);
        assertThat(embeddedDecision.accepted()).isTrue();
        assertThat(formatter.validatedPersonalAnswer(prepared, List.of(), embeddedDecision.explanation()))
                .contains(education, operator + "100 mg/dL",
                        arabic ? "بدون تصنيف في التقرير" : "no classification in the report")
                .doesNotContain("999.5", "هذه القيمة أقل من 90", "this value is below 90", "Stored flag: HIGH");
    }

    @Test
    void educationalExampleAndUnassociatedConclusionAreNotRewritten() {
        String text = "Example HDL: 100 mg/dL\nThis result is elevated.\n\n"
                + "A study in 2026 included 100 participants.\nHDL helps carry cholesterol.";
        assertThat(formatter.validatedPersonalAnswer(context(List.of(), false), List.of(), text)).contains(text);
    }

    @Test
    void embeddedGrammarDoesNotRewriteExamplesOrUnrelatedNumericSentences() {
        String text = "For example, HDL is 100 mg/dL. A study in 2026 included 100 participants. "
                + "Your HDL helps transport cholesterol.\n\nThis value is below 130 mg/dL.";
        assertThat(formatter.validatedPersonalAnswer(context(List.of(), false), List.of(), text)).contains(text);
    }

    @Test
    void independentUncertaintiesUseTheirOwnDisplayNamesAndReferencesOnce() {
        var c = context(List.of(), false);
        var first = new Measurement("R1", "HDL_C", "HDL cholesterol", "LIPID_PROFILE", 120.0, "LT", "mg/dL",
                "LT", null, 100.0, null, null, "AVAILABLE");
        var second = new Measurement("R1", "GLUCOSE_FASTING", "Fasting glucose", "BLOOD_GLUCOSE", 60.0, "GT", "mg/dL",
                "RANGE", 60.0, 120.0, null, null, "AVAILABLE");
        var prepared = new ResponseContext(c.purpose(), c.language(), c.question(), List.of(first, second), List.of(),
                List.of(), new Coverage("FULL_REPORT", 2, 2, true, null), c.guidance());
        String prose = "HDL helps transport cholesterol. An educational example uses 20 of 100 participants.";
        String answer = formatter.validatedPersonalAnswer(prepared, List.of(), prose);
        // Q4: each bounded value states "cannot be classified from this result" once, in its own result row.
        assertThat(answer).contains(prose).contains(
                "HDL cholesterol: < 120 mg/dL (reference < 100) — no classification in the report; cannot be classified from this result",
                "Fasting glucose: > 60 mg/dL (reference 60–120) — no classification in the report; cannot be classified from this result");
        assertThat(answer.split("cannot be classified from this result", -1)).hasSize(3);
        assertThat(answer).doesNotContain("reviewing this specific result", "The recorded reference is");
        assertThat(prepared.measurements()).containsExactly(first, second);
    }

    private String json(String text, boolean education) throws Exception {
        var root = mapper.createObjectNode();
        root.putArray("claims");
        if (education) root.putArray("education");
        root.put("explanation", text);
        return root.toString();
    }

    private ResponseContext context(List<MayoEvidence> sources, boolean arabic) {
        var row = new Measurement("R1", "HDL_C", "HDL", "LIPID_PROFILE", 50.0, "EQ", "mg/dL", "RANGE", 40.0, 60.0,
                "NORMAL", null, "AVAILABLE");
        return new ResponseContext(Purpose.FULL_REPORT_SUMMARY, new Language(arabic ? AnswerLanguage.AR : AnswerLanguage.EN, false),
                new Question("Explain the report", List.of(), null, "INTERPRETATION", true), List.of(row), List.of(), sources,
                new Coverage("FULL_REPORT", 1, 1, true, null), new Guidance("DIRECT", "REPORT_OVERVIEW", List.of()));
    }
}
