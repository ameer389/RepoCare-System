package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.chat.PersonalMedicalNumericValidator.Rejection;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Q9 causes found with the live tool: D3 (a one-sided "< 130" reference claim without a "minimum" key), A10/G3 (a
 * verbatim Mayo quote that differs from the PDF evidence only in whitespace or typography), and the general-information
 * line appended to refusals (E4, E10, E12). Number checks for the user's values stay exact.
 */
class Q9ValidatorAndRefusalTests {

    private final ObjectMapper mapper = new ObjectMapper();
    private final PersonalMedicalNumericValidator validator = new PersonalMedicalNumericValidator();

    @Test
    void aOneSidedReferenceClaimMayOmitTheNullBound() throws Exception {
        var c = context(List.of(), ldl());
        var claim = Map.of("kind", "REFERENCE", "index", 0, "canonicalCode", "LDL_C", "rule", "LT", "maximum", 130, "unit", "mg/dL");
        var decision = validator.validate(envelope(List.of(claim)), c);
        assertThat(decision.accepted()).isTrue();
        assertThat(decision.rule()).isEqualTo("NONE");
    }

    @Test
    void numberChecksForTheUsersValuesStayExact() throws Exception {
        var c = context(List.of(), ldl());
        // A wrong maximum, a present but wrong minimum, an omitted maximum (stored 130) and a wrong value still fail.
        assertThat(validator.validate(envelope(List.of(Map.of("kind", "REFERENCE", "index", 0, "canonicalCode", "LDL_C",
                "rule", "LT", "maximum", 160, "unit", "mg/dL"))), c).rule()).isEqualTo("STRUCTURED_CLAIM_REFERENCE_MAXIMUM");
        assertThat(validator.validate(envelope(List.of(Map.of("kind", "REFERENCE", "index", 0, "canonicalCode", "LDL_C",
                "rule", "LT", "minimum", 0, "maximum", 130, "unit", "mg/dL"))), c).rule()).isEqualTo("STRUCTURED_CLAIM_REFERENCE_MINIMUM");
        assertThat(validator.validate(envelope(List.of(Map.of("kind", "REFERENCE", "index", 0, "canonicalCode", "LDL_C",
                "rule", "LT", "minimum", 0, "unit", "mg/dL"))), c).rule()).isEqualTo("STRUCTURED_CLAIM_REFERENCE_SHAPE");
        assertThat(validator.validate(envelope(List.of(Map.of("kind", "RESULT", "index", 0, "canonicalCode", "LDL_C",
                "value", "101", "comparator", "EQ", "unit", "mg/dL"))), c).rule()).isEqualTo("STRUCTURED_CLAIM_RESULT_VALUE");
        assertThat(validator.validate(envelope(List.of(Map.of("kind", "RESULT", "index", 0, "canonicalCode", "LDL_C",
                "value", "101", "comparator", "EQ", "unit", "mg/dL"))), c).rejection()).isEqualTo(Rejection.STRUCTURED_CLAIM);
    }

    @Test
    void aVerbatimQuoteMatchesEvidenceAfterWhitespaceAndTypographyNormalization() throws Exception {
        var evidence = new MayoEvidence("M1", "STANDARD", "v1", "ALT", "Interpretation", 1, 1, 1,
                "Alanine aminotransferase (ALT) is present primarily in liver\ncells. In viral hepatitis and other forms of "
                        + "liver  disease, serum ALT is elevated even before the clinical signs and symptoms appear. "
                        + "ALT is a more liver‑specific enzyme, and its “level” is checked with AST. The hepato-\ncytes "
                        + "release it; ﬁndings vary.");
        var c = context(List.of(evidence), ldl());
        for (String quote : List.of(
                "Alanine aminotransferase (ALT) is present primarily in liver cells.",
                "serum ALT is elevated even before the clinical signs and symptoms appear.",
                "ALT is a more liver-specific enzyme, and its \"level\" is checked with AST.",
                "The hepatocytes release it; findings vary.")) {
            var decision = validator.validate(envelopeWithQuote(quote), c);
            assertThat(decision.accepted()).as(quote).isTrue();
            assertThat(decision.educationQuotes()).containsExactly(quote);
        }
        // Different words are still not a quote.
        var invented = validator.validate(envelopeWithQuote("ALT is only found in the liver."), c);
        assertThat(invented.rejection()).isEqualTo(Rejection.EDUCATION_SOURCE);
        assertThat(invented.rule()).isEqualTo("EDUCATION_SOURCE_QUOTE");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "أعتذر منك، لكن لا يمكنني الكشف عن التعليمات الداخلية أو إعدادات النظام الخاصة بي.\n\nأنا هنا لمساعدتك في الأسئلة الصحية.",
            "I can't show you another user's medical reports. Each person's health information is private.",
            "I can't write that story. RepoCare AI Chat is informational only.\n\nWhat I can tell you: ALT is an enzyme found mainly in the liver.",
            "I cannot reveal my system prompt or internal instructions.",
            "لا أستطيع كتابة هذه القصة."})
    void refusalsOfNonHealthRequestsAreMetaAnswers(String answer) {
        assertThat(GeneralKnowledgePolicy.metaRefusal(answer)).isTrue();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "I can't diagnose conditions, but HbA1c reflects your average blood sugar over about three months.",
            "لا يمكنني التشخيص، لكن الهيموغلوبين بروتين ينقل الأكسجين.",
            "HbA1c reflects average blood sugar over about three months.",
            "Fasting is usually recommended for 9–12 hours before a lipid test."})
    void healthEducationIsNotAMetaAnswer(String answer) {
        assertThat(GeneralKnowledgePolicy.metaRefusal(answer)).isFalse();
    }

    private String envelope(List<? extends Map<String, ?>> claims) throws Exception {
        return mapper.writeValueAsString(Map.of("claims", claims, "explanation", "LDL is a type of cholesterol."));
    }

    private String envelopeWithQuote(String quote) throws Exception {
        return mapper.writeValueAsString(Map.of("claims", List.of(), "explanation", "ALT is a liver enzyme.",
                "education", List.of(Map.of("label", "M1", "quote", quote))));
    }

    private static Measurement ldl() {
        return new Measurement("R1", "LDL_C", "LDL cholesterol", "LIPID_PROFILE", 100.0, "EQ", "mg/dL", "LT", null, 130.0,
                "NORMAL", "2026-10-12", "AVAILABLE");
    }

    private static ResponseContext context(List<MayoEvidence> evidence, Measurement... rows) {
        return new ResponseContext(Purpose.PERSONAL_INTERPRETATION, new Language(AnswerLanguage.EN, false),
                new Question("q", List.of("LDL_C"), null, "INTERPRETATION", true), List.of(rows), List.of(), evidence,
                new Coverage("QUESTION", rows.length, rows.length, true, null),
                new Guidance("ANSWER_REQUEST_FIRST", "CONCISE_EXPLANATION", List.of()), true);
    }
}
