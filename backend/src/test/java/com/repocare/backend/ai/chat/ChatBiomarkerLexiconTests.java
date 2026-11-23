package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.BiomarkerDefinition;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class ChatBiomarkerLexiconTests {
    static Stream<BiomarkerDefinition> catalog() { return new BiomarkerCatalog().all().stream(); }
    static Stream<Arguments> aliases() {
        return catalog().flatMap(d -> d.aliases().stream().map(a -> Arguments.of(d.code(), a)));
    }
    static Stream<Arguments> arabic() throws Exception {
        try (var reader = new BufferedReader(new InputStreamReader(ChatBiomarkerLexicon.class
                .getResourceAsStream("/ai/chat/arabic-biomarkers.tsv"), StandardCharsets.UTF_8))) {
            return reader.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).flatMap(l -> {
                var parts = l.split("\t", 2);
                return Arrays.stream(parts[1].split("\\|")).map(a -> Arguments.of(parts[0], a));
            }).toList().stream();
        }
    }

    @Test
    void catalogAndArabicResourceCoverExactlyTheAuthoritativeSixtyOneCodes() throws Exception {
        assertThat(ChatBiomarkerLexicon.codes()).hasSize(61)
                .containsExactlyInAnyOrderElementsOf(catalog().map(BiomarkerDefinition::code).toList());
        assertThat(arabic().map(a -> (String) a.get()[0]).distinct())
                .containsExactlyInAnyOrderElementsOf(ChatBiomarkerLexicon.codes());
    }

    @ParameterizedTest @MethodSource("catalog")
    void everyCanonicalCodeSelectsOnlyItsStoredNumericFact(BiomarkerDefinition definition) {
        String code = definition.code();
        assertThat(ChatBiomarkerLexicon.match("What is my " + code + " result?").codes()).containsExactly(code);
    }

    @ParameterizedTest @MethodSource("aliases")
    void catalogEnglishAliasesRetainTheirExactIdentity(String code, String alias) {
        var result = ChatBiomarkerLexicon.match("What is my " + alias + " result?");
        assertThat(result.ambiguous()).as(alias).isFalse();
        assertThat(result.codes()).as(alias).containsExactly(code);
    }

    @ParameterizedTest @MethodSource("arabic")
    void reviewedArabicAliasesMapOnlyToExistingCatalogCodes(String code, String alias) {
        var result = ChatBiomarkerLexicon.match("وش نتيجة " + alias + " عندي؟");
        assertThat(result.ambiguous()).as(alias).isFalse();
        assertThat(result.codes()).as(alias).containsExactly(code);
    }

    static Stream<Arguments> interruptedArabicAliases() throws Exception {
        return arabic().filter(a -> ((String) a.get()[1]).matches("[\\p{IsArabic} ]+"))
                .filter(a -> ((String) a.get()[1]).contains(" "))
                .map(a -> Arguments.of(a.get()[0], ((String) a.get()[1]).replaceFirst(" ", " عندي ")));
    }

    @ParameterizedTest @MethodSource("interruptedArabicAliases")
    void onePersonalTokenDoesNotDestroyAnExistingArabicIdentity(String code, String alias) {
        var result = ChatBiomarkerLexicon.match(alias);
        assertThat(result.ambiguous()).as(alias).isFalse();
        assertThat(result.codes()).as(alias).containsExactly(code);
        assertThat(ChatBiomarkerLexicon.normalize(alias)).contains("عندي");
        assertThat(ChatBiomarkerLexicon.personalWording(alias)).isTrue();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "السكر بعد الأكل بساعتين|GLUCOSE_POSTPRANDIAL_2H",
            "ليش السكر عندي بعد الأكل بساعتين مرتفع؟|GLUCOSE_POSTPRANDIAL_2H",
            "كم السكر حقي بعد الأكل بساعتين؟|GLUCOSE_POSTPRANDIAL_2H",
            "كم السكر عندي؟|GLUCOSE_UNSPECIFIED",
            "وش السكر الصايم عندي؟|GLUCOSE_FASTING",
            "كم السكر العشوائي عندي؟|GLUCOSE_RANDOM",
            "كم السكر التراكمي عندي؟|HBA1C"
    })
    void personalInterruptionsPreserveEveryGlucoseSubtype(String question, String code) {
        assertThat(ChatBiomarkerLexicon.match(question).codes()).containsExactly(code);
    }

    @ParameterizedTest
    @ValueSource(strings = {"السكر عندي حقي بعد الاكل بساعتين", "السكر عندي مو بعد الاكل بساعتين",
            "السكر عندي وبعد الاكل بساعتين", "السكر عندي بعد الاكل بثلاث ساعات"})
    void matchingNeverSkipsAdditionalWordsOrAnIncorrectTimingQualifier(String question) {
        assertThat(ChatBiomarkerLexicon.match(question).codes()).doesNotContain("GLUCOSE_POSTPRANDIAL_2H");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "الهِيمُوغْلُوبِين|HGB", "الهيمــوجلوبين|HGB", "السُّكَر الصَّائِم|GLUCOSE_FASTING",
            "اَلسُّكَّر العَشوائي|GLUCOSE_RANDOM", "HbA1c|HBA1C", "Hemoglobin A1c|HBA1C",
            "NEUT#|NEUT_ABS", "Neutrophils %|NEUT_PCT", "LYMPH#|LYMPH_ABS", "Lymphocytes%|LYMPH_PCT",
            "RDW–SD|RDW_SD", "RDW_CV|RDW_CV", "Non-HDL cholesterol|NON_HDL_C",
            "AST/ALT Ratio|AST_ALT_RATIO", "LDL/HDL|LDL_HDL_RATIO", "BUN/Creatinine|BUN_CREATININE_RATIO",
            "Direct Bilirubin|BILIRUBIN_DIRECT", "Indirect Bilirubin|BILIRUBIN_INDIRECT", "Total Bilirubin|BILIRUBIN_TOTAL",
            "albumin globulin ratio|AG_RATIO", "total cholesterol HDL ratio|CHOL_HDL_RATIO"
    })
    void normalizationAndSpecificityNeverPromoteANeighbor(String alias, String code) {
        assertThat(ChatBiomarkerLexicon.match("What is my " + alias + " result?").codes()).containsExactly(code);
    }

    @ParameterizedTest @ValueSource(strings = {"PDW-SD", "ionized calcium", "vitamin K", "procalcitonin PCT", "AST/GGT ratio"})
    void unsupportedModifiersDoNotBecomeParentMeasurements(String question) {
        assertThat(ChatBiomarkerLexicon.match(question).ambiguous()).isTrue();
    }

    @ParameterizedTest @ValueSource(strings = {"I got a job", "salt", "alternative", "my na friend", "we cl together",
            "rep_ALT_123", "report-HGB-321", "uid-LDL-C-456", "document-GLUCOSE_FASTING"})
    void ordinaryWordsDoNotMatchShortClinicalAliases(String question) {
        assertThat(ChatBiomarkerLexicon.match(question).codes()).isEmpty();
    }

    private RetrievedPersonalContext context(List<MedicalReportBiomarkerContext> markers) {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", "owned", "Synthetic",
                new MedicalReportContext("owned", "Synthetic", "CBC", "COMPLETED", null, markers));
    }
    private MedicalReportBiomarkerContext marker(String code, double value) {
        return new MedicalReportBiomarkerContext(code, "Stored " + code, "CBC", value, "GT", "mg/dL", null, 200.0, "LT", "HIGH");
    }
}
