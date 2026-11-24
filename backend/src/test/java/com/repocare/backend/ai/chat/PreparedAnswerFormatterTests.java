package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import com.repocare.backend.ai.response.ResponseContextSerializer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class PreparedAnswerFormatterTests {
    private final PreparedAnswerFormatter formatter = new PreparedAnswerFormatter();

    @ParameterizedTest
    @EnumSource(AnswerLanguage.class)
    void everyCanonicalNameIsReviewedAndUsedInProviderJson(AnswerLanguage language) throws Exception {
        assertThat(ChatBiomarkerDisplayNames.all().keySet()).containsExactlyInAnyOrderElementsOf(ChatBiomarkerLexicon.codes());
        var rows = ChatBiomarkerLexicon.codes().stream().map(code -> row(code, "CBC", 1.0, "NORMAL")).toList();
        var context = context(language, Purpose.FULL_REPORT_SUMMARY, rows);
        var json = new ObjectMapper().readTree(new ResponseContextSerializer(new ObjectMapper()).serialize(context));
        for (int i = 0; i < rows.size(); i++) {
            String name = ChatBiomarkerDisplayNames.name(rows.get(i).canonicalCode(), language);
            assertThat(name).isNotBlank().doesNotContain("_");
            assertThat(json.path("measurements").get(i).path("displayName").asText()).isEqualTo(name);
            assertThat(formatter.measurement(context, rows.get(i))).contains(name).doesNotContain("UNTRUSTED LABEL");
            assertThat(ChatBiomarkerLexicon.exactLabelCode(name)).isEqualTo(rows.get(i).canonicalCode());
        }
    }

    @Test
    void englishLayoutOrdersAbnormalExplanationAndOtherResults() {
        var c = context(AnswerLanguage.EN, Purpose.FULL_REPORT_SUMMARY, List.of(
                row("ALT", "LFT", 68.0, "HIGH"), row("HGB", "CBC", 14.5, "NORMAL"),
                row("UREA", "KFT", null, null), row("CREATININE", "KFT", 1.0, "NORMAL")));
        String answer = formatter.validatedPersonalAnswer(c, List.of(), "A clear explanation.");
        assertThat(answer).startsWith("**Summary:** 2 of your 3 results are within the reference range; 1 is outside it.")
                .contains("- **ALT (Alanine aminotransferase):** 68 U/L — High ↑ (reference 7–40)",
                        "- Hemoglobin: 14.5 g/dL (13–17)", "**Not available in this report:** Urea.")
                .endsWith("_Informational only, not a diagnosis. Discuss your results with your doctor._");
        assertThat(answer.indexOf("**Outside the reference range**")).isLessThan(answer.indexOf("A clear explanation."));
        assertThat(answer.indexOf("A clear explanation.")).isLessThan(answer.indexOf("**Other results**"));
        assertThat(answer).doesNotContain("Stored flag", "Stored reference", "Recorded results", "selected source",
                "RepoCare stored facts (selected)", "General educational information", "No stored value");
    }

    @Test
    void arabicLayoutIsolatesEachNumericSpanAndUsesFixedNames() {
        var c = context(AnswerLanguage.AR, Purpose.MULTI_RESULT_REQUEST, List.of(
                row("ALT", "LFT", 68.0, "HIGH"), row("HGB", "CBC", 14.5, "NORMAL")));
        String answer = formatter.validatedPersonalAnswer(c, List.of(), "شرح مبسط للنتائج.");
        assertThat(answer).startsWith("**الخلاصة:**")
                .contains("**نتائج خارج المرجع**", "- **إنزيم ALT:** \u206668 U/L\u2069 — مرتفع ↑ (المرجع \u20667–40\u2069)",
                        "**باقي النتائج**", "- الهيموغلوبين: \u206614.5 g/dL\u2069 (\u206613–17\u2069)")
                .endsWith("_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._");
        assertThat(answer.chars().filter(ch -> ch == '\u2066').count())
                .isEqualTo(answer.chars().filter(ch -> ch == '\u2069').count());
    }

    @ParameterizedTest
    @EnumSource(AnswerLanguage.class)
    void missingLineUsesOnlyReportRowsInActivePanelsAndSuppressesOtherGlucoseTimings(AnswerLanguage language) {
        var c = context(language, Purpose.FULL_REPORT_SUMMARY, List.of(
                row("CREATININE", "KFT", 1.0, "NORMAL"), row("GLUCOSE_FASTING", "BLOOD_GLUCOSE", 90.0, "NORMAL"),
                row("EGFR", "KFT", null, null), row("UREA", "KFT", null, null), row("BICARBONATE", "KFT", null, null),
                row("HGB", "CBC", null, null), row("GLUCOSE_RANDOM", "BLOOD_GLUCOSE", null, null),
                row("GLUCOSE_UNSPECIFIED", "BLOOD_GLUCOSE", null, null), row("GLUCOSE_POSTPRANDIAL_2H", "BLOOD_GLUCOSE", null, null)));
        String answer = formatter.reportDetails(c);
        String missing = language == AnswerLanguage.EN ? "**Not available in this report:**" : "**غير متوفرة في هذا التقرير:**";
        assertThat(answer.lines().filter(line -> line.startsWith(missing))).hasSize(1);
        for (String code : List.of("EGFR", "UREA", "BICARBONATE"))
            assertThat(answer).contains(ChatBiomarkerDisplayNames.name(code, language));
        for (String code : List.of("HGB", "GLUCOSE_RANDOM", "GLUCOSE_UNSPECIFIED", "GLUCOSE_POSTPRANDIAL_2H", "SODIUM"))
            assertThat(answer).doesNotContain(ChatBiomarkerDisplayNames.name(code, language));
        assertThat(answer).doesNotContain("not measured", "not performed", "لم يتم قياس", "لم يتم إجراء");
    }

    @Test
    void boundedUnclassifiedResultsKeepBothComparatorsAndNeverCountAsNormal() {
        var bound = new Measurement("R1", "NON_HDL_C", "untrusted", "LIPID_PROFILE", 160.0, "LT", "mg/dL",
                "LT", null, 130.0, null, null, "AVAILABLE");
        String answer = formatter.reportDetails(context(AnswerLanguage.EN, Purpose.FULL_REPORT_SUMMARY, List.of(bound)));
        assertThat(answer).contains("0 of your 1 results", "1 result has no classification in the report",
                "- Non-HDL cholesterol: < 160 mg/dL (reference < 130) — no classification in the report; cannot be classified")
                .doesNotContain("All your results are within");
    }

    @ParameterizedTest
    @EnumSource(AnswerLanguage.class)
    void generatedNameOnlyMissingSectionIsOwnedByDeterministicList(AnswerLanguage language) {
        var c = context(language, Purpose.FULL_REPORT_SUMMARY, List.of(
                row("CREATININE", "KFT", 1.0, "NORMAL"), row("EGFR", "KFT", null, null),
                row("BICARBONATE", "KFT", null, null)));
        String first = ChatBiomarkerDisplayNames.name("EGFR", language);
        String second = ChatBiomarkerDisplayNames.name("BICARBONATE", language);
        String heading = language == AnswerLanguage.EN ? "**Missing Values**" : "**القياسات غير المتوفرة**";
        for (String section : List.of(heading + "\n- " + first + "\n- " + second,
                heading + "\n\n" + first + (language == AnswerLanguage.EN ? ", " : "، ") + second + ".")) {
            String answer = formatter.validatedPersonalAnswer(c, List.of(),
                    "Useful education.\n\n" + section + "\n\nInterpretation has limitations.");
            assertThat(answer).contains("Useful education.", "Interpretation has limitations.").doesNotContain(heading);
            assertThat(answer.split(java.util.regex.Pattern.quote(first), -1)).hasSize(2);
            assertThat(answer.split(java.util.regex.Pattern.quote(second), -1)).hasSize(2);
        }
    }

    @Test
    void missingListCleanupPreservesEducationUnknownItemsAndSourceQuotes() {
        var c = context(AnswerLanguage.EN, Purpose.FULL_REPORT_SUMMARY, List.of(
                row("CREATININE", "KFT", 1.0, "NORMAL"), row("UREA", "KFT", null, null)));
        for (String prose : List.of("**Missing Values**\n- Urea\n- Unknown marker",
                "**Missing Values**\nUrea helps explain this educational example.",
                "Urea is not available in this report; this limits interpretation.",
                "**Missing Values**\n- Creatinine", "**Other education**\n- Urea")) {
            assertThat(formatter.validatedPersonalAnswer(c, List.of(), prose)).contains(prose);
        }
        String quote = "**Missing Values**\n- Urea";
        assertThat(formatter.validatedPersonalAnswer(c, List.of(quote), "Education.")).contains(quote);
    }

    @Test
    void observedArabicMissingHeadingKeepsEgfrEducation() {
        var c = context(AnswerLanguage.AR, Purpose.FULL_REPORT_SUMMARY, List.of(
                row("CREATININE", "KFT", 1.0, "NORMAL"), row("EGFR", "KFT", null, null),
                row("CHLORIDE", "KFT", null, null), row("BICARBONATE", "KFT", null, null),
                row("PHOSPHORUS", "KFT", null, null)));
        String education = "يساعد eGFR في توضيح الترشيح في الكلى، ويُفسر مع المعلومات المتاحة.";
        for (String separator : List.of("\n", "\n\n")) {
            String explanation = "شرح النتائج.\n\n**البيانات غير المتوفرة**" + separator
                    + "- eGFR\n- الكلوريد\n- البيكربونات\n- الفوسفور" + separator + education;
            String answer = formatter.validatedPersonalAnswer(c, List.of(), explanation);
            assertThat(answer).contains("شرح النتائج.", education, "**غير متوفرة في هذا التقرير:**")
                    .doesNotContain("**البيانات غير المتوفرة**", "- eGFR");
            for (String name : List.of("الكلوريد", "البيكربونات", "الفوسفور"))
                assertThat(answer.split(java.util.regex.Pattern.quote(name), -1)).hasSize(2);
        }
    }

    @Test
    void observedEnglishMissingSentenceKeepsPartialPanelEducation() {
        var c = context(AnswerLanguage.EN, Purpose.FULL_REPORT_SUMMARY, List.of(
                row("HDL_C", "LIPID_PROFILE", 50.0, "NORMAL"), row("TRIGLYCERIDES", "LIPID_PROFILE", null, null),
                row("LDL_C", "LIPID_PROFILE", null, null), row("VLDL_C", "LIPID_PROFILE", null, null),
                row("CHOL_HDL_RATIO", "LIPID_PROFILE", null, null), row("LDL_HDL_RATIO", "LIPID_PROFILE", null, null)));
        String enumeration = "The following measurements are not available in this report: Triglycerides, LDL cholesterol, "
                + "VLDL cholesterol, Total cholesterol/HDL ratio, and LDL/HDL ratio.";
        String education = "A partial lipid panel limits the overall interpretation. Discuss the available results with your doctor.";
        for (String separator : List.of(" ", "\n", "\n\n")) {
            String answer = formatter.validatedPersonalAnswer(c, List.of(),
                    "**Missing Values**\n\n" + enumeration + separator + education);
            assertThat(answer).contains(education, "**Not available in this report:**")
                    .doesNotContain("**Missing Values**", enumeration);
            assertThat(answer.split("Triglycerides", -1)).hasSize(2);
        }
        // Unknown items and dependent clauses are not safe name-only enumerations.
        for (String altered : List.of(enumeration.replace("Triglycerides", "Unknown marker"),
                enumeration.replace("ratio.", "ratio, which limits interpretation."))) {
            String prose = "**Missing Values**\n\n" + altered + " " + education;
            assertThat(formatter.validatedPersonalAnswer(c, List.of(), prose)).contains(prose);
        }
    }

    @Test
    void singleFactIsOneLineWithoutSectionsOrFooter() {
        var c = context(AnswerLanguage.EN, Purpose.STORED_FACT, List.of(row("HGB", "CBC", 14.5, "NORMAL")));
        assertThat(formatter.facts(c)).isEqualTo("**Your Hemoglobin:** 14.5 g/dL — within the reference range (13–17).");
        assertThat(formatter.facts(c).lines()).hasSize(1);
        var ar = context(AnswerLanguage.AR, Purpose.STORED_FACT, c.measurements());
        assertThat(formatter.facts(ar)).isEqualTo("**نتيجة الهيموغلوبين:** \u206614.5 g/dL\u2069 — ضمن المرجع (\u206613–17\u2069).");
    }

    @Test
    void allNormalAndAllMissingSummariesDoNotOverstateCoverage() {
        assertThat(formatter.reportDetails(context(AnswerLanguage.EN, Purpose.FULL_REPORT_SUMMARY,
                List.of(row("HGB", "CBC", 14.5, "NORMAL")))))
                .startsWith("**Summary:** All your results are within the reference range.");
        assertThat(formatter.reportDetails(context(AnswerLanguage.AR, Purpose.FULL_REPORT_SUMMARY,
                List.of(row("HGB", "CBC", null, null)))))
                .startsWith("**الخلاصة:** لا تتوفر نتائج رقمية في هذا التقرير.");
    }

    @Test
    void budgetCompactsOtherResultsBeforeShorteningNarrativeAndKeepsAbnormalRows() {
        var c = context(AnswerLanguage.EN, Purpose.FULL_REPORT_SUMMARY,
                List.of(row("ALT", "LFT", 68.0, "HIGH"), row("HGB", "CBC", 14.5, "NORMAL")));
        String baseline = formatter.validatedPersonalAnswer(c, List.of(), "a");
        String narrative = "a".repeat(8001 - baseline.length() + 1);
        String compact = formatter.validatedPersonalAnswer(c, List.of(), narrative);
        assertThat(compact).hasSizeLessThanOrEqualTo(8000).contains(narrative, "- Hemoglobin: 14.5 g/dL")
                .doesNotContain("(13–17)").contains("68 U/L — High ↑ (reference 7–40)");
        String shortened = formatter.validatedPersonalAnswer(c, List.of(), "A complete paragraph.\n\n" + "a".repeat(7900));
        assertThat(shortened).hasSizeLessThanOrEqualTo(8000).contains("A complete paragraph.", "68 U/L — High ↑ (reference 7–40)")
                .doesNotContain("a".repeat(7900));
    }

    @Test
    void internalLabelsCannotReappearFromValidatedNarrative() {
        var c = context(AnswerLanguage.EN, Purpose.MULTI_RESULT_REQUEST, List.of(row("HGB", "CBC", 14.5, "NORMAL")));
        assertThat(formatter.validatedPersonalAnswer(c, List.of(),
                "Stored flag. Stored reference. Recorded results. General educational information. selected source."))
                .doesNotContain("Stored flag", "Stored reference", "Recorded results", "General educational information", "selected source");
    }

    @Test
    void missingPanelsCannotBorrowMembershipFromAnotherReport() {
        var otherReport = new Measurement("R2", "ALT", "ignored", "LFT", 68.0, "EQ", "U/L",
                "RANGE", 7.0, 40.0, "HIGH", null, "AVAILABLE");
        var c = context(AnswerLanguage.EN, Purpose.FULL_REPORT_SUMMARY, List.of(
                row("CREATININE", "KFT", 1.0, "NORMAL"), row("AST", "LFT", null, null), otherReport));
        assertThat(formatter.reportDetails(c)).contains("ALT (Alanine aminotransferase)")
                .doesNotContain("AST (Aspartate aminotransferase)", "**Not available in this report:**");
    }

    @Test
    void oversizedAbnormalSetFailsClosedInsteadOfReturningSomeRows() {
        var c = context(AnswerLanguage.EN, Purpose.FULL_REPORT_SUMMARY,
                java.util.Collections.nCopies(128, row("ALT", "LFT", 68.0, "HIGH")));
        assertThat(formatter.canRenderReport(c)).isFalse();
        assertThat(formatter.reportDetails(c)).hasSizeLessThanOrEqualTo(8000).contains("Try asking about one group of results")
                .doesNotContain("**Summary:**", "68 U/L");
    }

    @Test
    void companionProfileFactsRemainVisibleAndQuotesAreNotRewritten() {
        var original = context(AnswerLanguage.EN, Purpose.FULL_REPORT_SUMMARY, List.of(row("HGB", "CBC", 14.5, "NORMAL")));
        var c = new ResponseContext(original.purpose(), original.language(), original.question(), original.measurements(),
                List.of(new Fact("R1", "weightKg", "65", "PROFILE")), List.of(), original.coverage(), original.guidance());
        assertThat(formatter.validatedPersonalAnswer(c, List.of("Stored flag: example"), "Explanation."))
                .contains("Recorded weight: 65 kg").doesNotContain("states:", "Classification: example", "Stored flag");
    }

    @Test
    void preparedPromptRequiresExactNamesNaturalArabicAndHonestMissingValues() {
        String prompt = new AiChatPromptBuilder(new ObjectMapper()).preparedSystemPrompt("Existing safety policy");
        assertThat(prompt).startsWith("Existing safety policy")
                .contains("Use the supplied measurement displayName exactly", "Saudi-friendly Modern Standard Arabic",
                        "never translate or invent biomarker names", "not available in this report",
                        "never as \"not measured\", \"not performed\"", "Do not repeat sentences",
                        "Do not include a Missing Values section or enumerate unavailable measurements",
                        "The backend alone lists unavailable measurements");
    }

    @Test
    void budgetNeverCutsInsideAMultilineSourceQuotation() {
        var c = context(AnswerLanguage.EN, Purpose.FULL_REPORT_SUMMARY, List.of(row("HGB", "CBC", 14.5, "NORMAL")));
        String quote = "First source paragraph.\n\n" + "b".repeat(900);
        String answer = formatter.validatedPersonalAnswer(c, List.of(quote), "a".repeat(7500));
        assertThat(answer).hasSizeLessThanOrEqualTo(8000).contains("a".repeat(7500), "Hemoglobin: 14.5 g/dL")
                .doesNotContain("First source paragraph.", "states:");
    }

    private Measurement row(String code, String panel, Double value, String flag) {
        return new Measurement("R1", code, "UNTRUSTED LABEL", panel, value, value == null ? null : "EQ",
                code.equals("ALT") ? "U/L" : code.equals("HGB") ? "g/dL" : "mg/dL", "RANGE",
                code.equals("ALT") ? 7.0 : 13.0, code.equals("ALT") ? 40.0 : 17.0, flag, null,
                value == null ? "MISSING_VALUE" : "AVAILABLE");
    }

    private ResponseContext context(AnswerLanguage language, Purpose purpose, List<Measurement> rows) {
        return new ResponseContext(purpose, new Language(language, false),
                new Question("", List.of(), null, "GENERAL", true), rows, List.of(), List.of(),
                new Coverage("FULL_REPORT", rows.size(), rows.size(), true, null), new Guidance("DIRECT", "CONCISE", List.of()));
    }
}
