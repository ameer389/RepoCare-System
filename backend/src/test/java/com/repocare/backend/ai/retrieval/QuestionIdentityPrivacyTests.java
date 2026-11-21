package com.repocare.backend.ai.retrieval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class QuestionIdentityPrivacyTests {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final ResponseContextPreparationService service = new ResponseContextPreparationService(personal, mapper);
    private final String uid = "synthetic-owner";
    private final String email = "jane@example.test";

    @Test
    void originalJaneDoeReproductionIsRedactedInFinalJson() throws Exception {
        String original = "Explain HDL for Jane Doe";
        var request = request(original, "Jane Doe", null, null);
        var result = service.prepare(request, List.of(), new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
        var json = mapper.readTree(result.providerReadyJson());
        assertThat(json.path("question").path("minimizedCurrentQuestion").asText()).isEqualTo("Explain HDL for [redacted]");
        assertThat(result.providerReadyJson()).doesNotContain("Jane Doe", uid, email);
        assertThat(result.context().purpose()).isEqualTo(ResponseContext.Purpose.GENERAL_EXPLANATION);
        assertThat(result.context().language().answerLanguage().name()).isEqualTo("EN");
        assertThat(request.question()).isEqualTo(original);
        System.out.println("Jane Doe reproduction: NAME_PRESENT_IN_PROVIDER_JSON=" + result.providerReadyJson().contains("Jane Doe"));
        verifyNoInteractions(personal);
    }

    static Stream<Arguments> nameFormats() {
        return Stream.of(
                Arguments.of("Jane Doe", "Explain my HDL for Jane Doe, not LDL, after 2 hours: < 40 mg/dL", "EN"),
                Arguments.of("جين دو", "اشرح نتيجة HDL عندي لجين دو وليس LDL بعد ساعتين < 40 mg/dL", "AR"),
                Arguments.of("جين دو", "اشرح نتيجة HDL عندي، جين دو، وليس LDL بعد ساعتين < 40 mg/dL", "AR"),
                Arguments.of("Jane Doe", "Explain my HDL for jAnE    dOE, not LDL, after 2 hours: < 40 mg/dL", "EN"),
                Arguments.of(" Jane\tDoe ", "Explain my HDL for JANE\u00a0DOE, not LDL, after 2 hours: < 40 mg/dL", "EN"),
                Arguments.of("José García", "Explain my HDL for Jose\u0301 Garci\u0301a, not LDL, after 2 hours: < 40 mg/dL", "EN"),
                Arguments.of("Jose\u0301 Garci\u0301a", "Explain my HDL for José García, not LDL, after 2 hours: < 40 mg/dL", "EN"),
                Arguments.of("Ｊａｎｅ Ｄｏｅ", "Explain my HDL for Jane Doe, not LDL, after 2 hours: < 40 mg/dL", "EN"),
                Arguments.of("Jane Doe", "Explain my HDL for Ｊａｎｅ　Ｄｏｅ, not LDL, after 2 hours: < 40 mg/dL", "EN"));
    }

    @ParameterizedTest
    @MethodSource("nameFormats")
    void knownNameFormatsDoNotLeakAndMedicalMeaningSurvives(String name, String original, String language) throws Exception {
        var request = request(original, name, "MEDICAL_REPORT", "rep_private");
        var history = List.of(new ConversationHistoryMessage("USER", "Explain HDL for " + name));
        var result = service.prepare(request, history, retrieval());
        var json = mapper.readTree(result.providerReadyJson());
        String question = json.path("question").path("minimizedCurrentQuestion").asText();
        assertThat(question).contains("HDL", "LDL", "< 40 mg/dL");
        if (language.equals("EN")) assertThat(question).contains("not LDL", "after 2 hours");
        else assertThat(question).contains("وليس LDL", "بعد ساعتين");
        String normalizedJson = canonical(result.providerReadyJson());
        assertThat(normalizedJson).doesNotContain(canonical(name), uid, email, "rep_private", "PRIVATE_REPORT_NAME");
        assertThat(json.path("question").path("canonicalCodes").toString()).contains("HDL_C", "LDL_C");
        assertThat(result.context().purpose()).isEqualTo(ResponseContext.Purpose.MULTI_RESULT_REQUEST);
        assertThat(result.context().language().answerLanguage().name()).isEqualTo(language);
        assertThat(result.context().coverage().complete()).isTrue();
        assertThat(result.context().measurements()).extracting(ResponseContext.Measurement::valueComparator).containsExactly("LT", "GTE");
        assertThat(request.question()).isEqualTo(original);
        assertThat(history.get(0).content()).isEqualTo("Explain HDL for " + name);
        verifyNoInteractions(personal);
    }

    @Test
    void noNameQuestionRetainsExactMedicalWordingAndDoesNotEraseNameSubstrings() throws Exception {
        String original = "Explain my annotated HDL result, not LDL, after 2 hours: <= 40 mg/dL";
        var result = service.prepare(request(original, "Ann", "MEDICAL_REPORT", "rep_private"), List.of(), retrieval());
        assertThat(mapper.readTree(result.providerReadyJson()).path("question").path("minimizedCurrentQuestion").asText())
                .isEqualTo(original);
        assertThat(result.context().question().canonicalCodes()).containsExactly("HDL_C", "LDL_C");
        assertThat(result.context().language().answerLanguage().name()).isEqualTo("EN");
    }

    @Test
    void unicodeMatchingDoesNotNormalizeMedicalSymbolsOutsideNameSpans() throws Exception {
        String medical = "Explain my HDL, not LDL, after 2 hours: ≤ 40 mg/dL; 10⁹/L and µmol/L";
        var result = service.prepare(request(medical + " for Ｊａｎｅ　Ｄｏｅ", "Jane Doe", "MEDICAL_REPORT", "rep_private"), List.of(), retrieval());
        assertThat(mapper.readTree(result.providerReadyJson()).path("question").path("minimizedCurrentQuestion").asText())
                .isEqualTo(medical + " for [redacted]");
        assertThat(result.providerReadyJson()).doesNotContain("Ｊａｎｅ", "Jane Doe", uid, email);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALT", "Low", "40"})
    void identityMedicalCollisionsFailClosedWithoutRawQuestionFallback(String name) throws Exception {
        String original = "Explain my ALT result " + name + " < 40 mg/dL";
        var result = service.prepare(request(original, name, "MEDICAL_REPORT", "rep_private"), List.of(), retrieval());
        var json = mapper.readTree(result.providerReadyJson());
        assertThat(json.path("question").path("minimizedCurrentQuestion").asText()).isEmpty();
        assertThat(json.path("question").path("canonicalCodes")).isEmpty();
        assertThat(json.path("measurements")).isEmpty();
        assertThat(json.path("processedFacts")).isEmpty();
        assertThat(json.path("mayoEvidence")).isEmpty();
        assertThat(result.context().coverage().complete()).isFalse();
        assertThat(result.context().coverage().limitationReason()).isEqualTo("KNOWN_IDENTITY_OVERLAPS_MEDICAL_MEANING");
        assertThat(result.localReferences()).isEmpty();
        assertThat(result.providerReadyJson()).doesNotContain(original, uid, email, "rep_private");
    }

    @Test
    void fullReportEvidenceAndCoverageAreUnaffectedByKnownNameRedaction() throws Exception {
        when(personal.retrieveMedicalReport(any(), eq("rep_private"))).thenReturn(report());
        var request = request("Summarize the entire attached report for Jane Doe", "Jane Doe", "MEDICAL_REPORT", "rep_private");
        var result = service.prepareReport(request, List.of());
        assertThat(result.context().purpose()).isEqualTo(ResponseContext.Purpose.FULL_REPORT_SUMMARY);
        assertThat(result.context().coverage()).isEqualTo(new ResponseContext.Coverage("FULL_REPORT", 2, 2, true, null));
        var json = mapper.readTree(result.providerReadyJson());
        assertThat(json.path("measurements").size()).isEqualTo(2);
        assertThat(json.path("measurements").get(0).path("valueComparator").asText()).isEqualTo("LT");
        assertThat(json.path("measurements").get(0).path("referenceRule").asText()).isEqualTo("RANGE");
        assertThat(json.path("measurements").get(0).path("referenceMin").asDouble()).isEqualTo(40.0);
        assertThat(result.providerReadyJson()).doesNotContain("Jane Doe", uid, email, "rep_private", "PRIVATE_REPORT_NAME");
        assertThat(request.question()).isEqualTo("Summarize the entire attached report for Jane Doe");
        verify(personal).retrieveMedicalReport(request.principal(), "rep_private");
        verifyNoMoreInteractions(personal);
    }

    @Test
    void knownIdentityRedactionRetainsOtherExistingPrivacyFilters() {
        var request = request("Explain my HDL for Jane Doe; " + uid + " " + email
                + " rep_private PRIVATE_REPORT_NAME gs://bucket/raw.pdf API_KEY=private-value", "Jane Doe", "MEDICAL_REPORT", "rep_private");
        var result = service.prepare(request, List.of(), retrieval());
        assertThat(result.providerReadyJson()).doesNotContain("Jane Doe", uid, email, "rep_private", "PRIVATE_REPORT_NAME", "bucket", "private-value");
        assertThat(result.context().question().minimizedCurrentQuestion()).contains("Explain my HDL for [redacted]");
    }

    private RetrievalRequest request(String question, String name, String type, String id) {
        return new RetrievalRequest(new AuthenticatedFirebasePrincipal(uid, email, name, true), question, type, id);
    }
    private RetrievalResult retrieval() { return new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(report()), List.of()); }
    private RetrievedPersonalContext report() {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", "rep_private", "PRIVATE_REPORT_NAME",
                new MedicalReportContext("rep_private", "PRIVATE_REPORT_NAME", "LIPID", "COMPLETED", LocalDate.of(2026, 10, 1), List.of(
                        new MedicalReportBiomarkerContext("HDL_C", "HDL", "LIPID", 40.0, "LT", "mg/dL", 40.0, 60.0, "RANGE", "LOW"),
                        new MedicalReportBiomarkerContext("LDL_C", "LDL", "LIPID", 130.0, "GTE", "mg/dL", null, 100.0, "LT", "HIGH"))));
    }
    private static String canonical(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[\\p{Z}\\s]+", " ").strip();
    }
}
