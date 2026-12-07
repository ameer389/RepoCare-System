package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.embedding.QueryEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class SelectiveIntentUnderstandingIntegrationTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("owner", null, null, false);
    private static final double[] VECTOR = new double[1536];

    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository repository = mock(MayoVectorKnowledgeRepository.class);
    private final AiProvider ai = mock(AiProvider.class);

    @BeforeEach
    void stubRetrievalBoundary() {
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, VECTOR));
        when(repository.findNearest(any(double[].class), anyInt())).thenReturn(List.of());
    }

    @Test
    void unambiguousAltDefinitionBypassesClassifier() {
        RetrievalResult result = manager().retrieve(request("What is ALT?"));

        assertThat(result.mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        verify(ai, never()).generateText(anyString(), anyString());
        verify(embedding).embed("task: question answering | query: alt definition");
    }

    @Test
    void completeDeterministicComparisonBypassesClassifier() {
        assertThat(manager().retrieve(request("What is the difference between LDL and HDL?")).mode())
                .isEqualTo(RetrievalMode.MAYO_ONLY);
        verify(ai, never()).generateText(anyString(), anyString());
        assertRetrievalQueries("hdl definition", "ldl definition");
    }

    @Test
    void disabledFeatureUsesCatalogMcvRouteWithoutProviderCall() {
        var disabled = new SelectiveIntentUnderstandingService(ai, new ObjectMapper(), false);
        var manager = new HybridRetrievalManager(personal, embedding, repository,
                new QueryEmbeddingInputFormatter(), new MayoEvidenceSelector(), disabled);

        assertThat(manager.retrieve(request("What does MCV mean?")).mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        verify(ai, never()).generateText(anyString(), anyString());
        verify(embedding).embed("task: question answering | query: mcv definition");
    }

    @Test
    void recognizedEntityWithInconsistentNoneRouteUsesClassifier() {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "CLINICAL_INTERPRETATION", "[\"ALT\"]", "null", false, true, false,
                false, false, false, "null"));

        assertThat(manager().retrieve(request("ALT elevated lately?")).mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        verify(ai, times(1)).generateText(anyString(), anyString());
        verify(embedding).embed("task: question answering | query: alt clinical interpretation");
    }

    @Test
    void recognizedPersonalExplanationCannotBypassOnPersonalOnlyRoute() {
        when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(RetrievedPersonalContext.available(
                "MEDICAL_REPORT", "latest", "Synthetic", "synthetic"));
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "CLINICAL_INTERPRETATION", "[\"LDL_C\"]", "null", true, true, false,
                false, false, false, "null"));

        assertThat(manager().retrieve(request("My LDL is elevated lately")).mode()).isEqualTo(RetrievalMode.HYBRID);
        verify(personal).retrieveLatestMedicalReport(PRINCIPAL);
        verify(embedding).embed("task: question answering | query: ldl clinical interpretation");
    }

    @Test
    void explicitAuthorizedContextRemainsHybridWhenModelDowngradesPersonalFlag() {
        when(personal.retrieveHealthSummary(PRINCIPAL)).thenReturn(RetrievedPersonalContext.available(
                "HEALTH_SUMMARY", "healthSummary", "Synthetic", "synthetic"));
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "GENERAL_MEDICAL", "[\"AST\"]", "null", false, true, false,
                false, false, true, "null"));

        RetrievalResult result = manager().retrieve(new RetrievalRequest(
                PRINCIPAL, "What about AST?", "HEALTH_SUMMARY", null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        verify(personal).retrieveHealthSummary(PRINCIPAL);
        verify(embedding).embed("task: question answering | query: ast laboratory test information");
    }

    @Test
    void explicitAstWithoutPersonalDependencyReconcilesConflictingClarificationToMayoOnly() {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "GENERAL_MEDICAL", "[\"AST\"]", "null", false, true, false,
                false, false, true, "null"));

        RetrievalResult result = manager().retrieve(request("What about AST?"));

        assertThat(result.mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        verify(personal, never()).retrieveHealthSummary(any());
        verify(embedding).embed("task: question answering | query: ast laboratory test information");
    }

    @Test
    void authorizedContextDoesNotMakeUnrelatedNonmedicalQuestionPersonal() {
        RetrievalResult result = manager().retrieve(new RetrievalRequest(
                PRINCIPAL, "Tell me a short joke about software", "HEALTH_SUMMARY", null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.NONE);
        verify(personal, never()).retrieveHealthSummary(any());
        verify(ai, never()).generateText(anyString(), anyString());
        verify(embedding, never()).embed(anyString());
    }

    @Test
    void novelExplicitBiomarkerUsesSameBackendReconciliationRule() {
        when(personal.retrieveHealthSummary(PRINCIPAL)).thenReturn(RetrievedPersonalContext.available(
                "HEALTH_SUMMARY", "healthSummary", "Synthetic", "synthetic"));
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "GENERAL_MEDICAL", "[]", "null", false, true, false,
                false, true, true, "null"));

        RetrievalResult result = manager().retrieve(new RetrievalRequest(
                PRINCIPAL, "What about ALT?", "HEALTH_SUMMARY", null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        verify(personal).retrieveHealthSummary(PRINCIPAL);
        verify(embedding).embed("task: question answering | query: alt laboratory test information");
    }

    @Test
    void mixedSaudiRdwSdKeepsBackendIdentityAndPersonalDependency() {
        when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(RetrievedPersonalContext.available(
                "MEDICAL_REPORT", "latest", "Synthetic", "synthetic"));
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "DEFINITION", "[]", "null", false, false, false,
                false, false, false, "null"));

        RetrievalResult result = manager().retrieve(request("وش دلالة RDW\u2011SD في my CBC?"));

        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        verify(personal).retrieveLatestMedicalReport(PRINCIPAL);
        verify(embedding).embed("task: question answering | query: RDW-SD definition");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Compare RDW-CV with RDW-SD",
            "Compare RDW\u2011CV with RDW\u2013SD",
            "Compare RDW_CV with RDW_SD"
    })
    void rdwCvAndRdwSdRemainDistinctAcrossHyphenVariants(String question) {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "COMPARISON", "[]", "null", false, true, true,
                false, false, false, "null"));

        assertThat(manager().retrieve(request(question)).mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        assertRetrievalQueries("RDW-CV definition", "RDW-SD definition");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Could you unpack what erythrocyte volume tells a clinician?|MCV|CLINICAL_INTERPRETATION|false|MAYO_ONLY",
            "ما المقصود بإنزيم ناقلة غاما؟|GGT|DEFINITION|false|MAYO_ONLY",
            "وش سالفة تحليل الصفايح إذا كبرت؟|PLT|CLINICAL_INTERPRETATION|false|MAYO_ONLY",
            "ليش my GGT صار high؟|GGT|CLINICAL_INTERPRETATION|true|HYBRID"
    })
    void novelNaturalPhrasingAcrossLanguagesActivates(String question, String biomarker, String intent,
            boolean personalRequested, RetrievalMode expectedMode) {
        if (personalRequested) {
            when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(RetrievedPersonalContext.available(
                    "MEDICAL_REPORT", "latest", "Synthetic", "synthetic"));
        }
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                intent, "[\"" + biomarker + "\"]", "null", personalRequested, true, false,
                false, false, false, "null"));

        assertThat(manager().retrieve(request(question)).mode()).isEqualTo(expectedMode);
        if (question.startsWith("وش سالفة") || question.startsWith("ليش my")) {
            verify(ai, never()).generateText(anyString(), anyString());
        } else verify(ai, times(1)).generateText(anyString(), anyString());
    }

    @Test
    void validatorUsesTheApprovedSixtyOneCodeInventory() {
        assertThat(SelectiveIntentUnderstandingService.canonicalBiomarkerCount()).isEqualTo(61);
    }

    @Test
    void acceptedComparisonControlsPlanAndActualEmbeddingInput() {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "COMPARISON", "[\"LDL_C\",\"HDL_C\"]", "null", false, true, true,
                false, false, false, "\"ldl and hdl cholesterol\""));

        RetrievalResult result = manager().retrieve(request("How do good and bad cholesterol differ?"));

        assertThat(result.mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        assertRetrievalQueries("hdl definition", "ldl definition");
        verify(ai, times(1)).generateText(anyString(), anyString());
    }

    @Test
    void acceptedBroadHybridIntentKeepsAuthorizationBackendOwned() {
        when(personal.retrieveHealthSummary(PRINCIPAL)).thenReturn(RetrievedPersonalContext.available(
                "HEALTH_SUMMARY", "healthSummary", "Synthetic", "synthetic"));
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "CLINICAL_INTERPRETATION", "[]", "\"kidney function\"", true, true, false,
                false, false, false, "\"kidney function clinical interpretation\""));

        RetrievalResult result = manager().retrieve(request("Why is my kidney function off?"));

        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        verify(personal).retrieveHealthSummary(PRINCIPAL);
        verify(embedding).embed(
                "task: question answering | query: kidney function clinical interpretation");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Compare absolute neutrophil count and neutrophil percentage|[\"NEUT_ABS\",\"NEUT_PCT\"]|absolute neutrophil count definition;neut pct definition",
            "What is the difference between fasting and random glucose?|[\"GLUCOSE_FASTING\",\"GLUCOSE_RANDOM\"]|fasting glucose patient preparation fasting requirements;random glucose patient preparation fasting requirements",
            "What is the difference between direct and total bilirubin?|[\"BILIRUBIN_DIRECT\",\"BILIRUBIN_TOTAL\"]|direct bilirubin definition;total bilirubin definition"
    })
    void validatedComparisonsRetainEveryCanonicalIdentity(String question, String biomarkers, String expected) {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "COMPARISON", biomarkers, "null", false, true, true,
                false, false, false, "null"));

        assertThat(manager().retrieve(request(question)).mode()).isEqualTo(RetrievalMode.MAYO_ONLY);

        assertRetrievalQueries(expected.split(";"));
        if (question.contains("fasting and random glucose")) verify(ai, never()).generateText(anyString(), anyString());
        else verify(ai, times(1)).generateText(anyString(), anyString());
    }

    @Test
    void serumAndUrineCreatinineRemainDistinctWithoutInventingUnsupportedCanonicalCode() {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "COMPARISON", "[\"CREATININE\"]", "\"serum and urine creatinine\"", false, true, true,
                false, false, false, "\"serum and urine creatinine\""));

        assertThat(manager().retrieve(request("Compare serum and urine creatinine")).mode())
                .isEqualTo(RetrievalMode.MAYO_ONLY);
        verify(embedding).embed("task: question answering | query: creatinine serum and urine creatinine "
                + "definition comparison");
    }

    @Test
    void greetingAndCatalogMcvBypassClassifier() {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "DEFINITION", "[\"MCV\"]", "null", false, true, false,
                false, false, false, "null"));

        assertThat(manager().retrieve(request("Hello, thanks")).mode()).isEqualTo(RetrievalMode.NONE);
        assertThat(manager().retrieve(request("What does MCV mean?")).mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        verify(ai, never()).generateText(anyString(), anyString());
        verify(embedding).embed("task: question answering | query: mcv definition");
    }

    @Test
    void generalMedicalQuestionWithoutInventoryBiomarkerCanUseValidatedNeutralConcept() {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "GENERAL_MEDICAL", "[]", "\"migraine symptoms\"", false, true, false,
                false, false, false, "\"migraine symptoms\""));

        assertThat(manager().retrieve(request("What medical symptoms can occur with migraine?")).mode())
                .isEqualTo(RetrievalMode.MAYO_ONLY);
        verify(embedding).embed("task: question answering | query: migraine symptoms laboratory test information");
    }

    @Test
    void independentlyNonmedicalRequestBypassesClassifier() {
        assertThat(manager().retrieve(request("Tell me a short joke about software")).mode())
                .isEqualTo(RetrievalMode.NONE);
        verify(ai, never()).generateText(anyString(), anyString());
        verify(embedding, never()).embed(anyString());
    }

    @Test
    void contradictoryDistinctMeasurementsWithoutComparisonAreRejectedToTheIntentOffRoute() {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "DEFINITION", "[\"NEUT_ABS\",\"NEUT_PCT\"]", "null", false, true, false,
                false, false, false, "null"));

        assertRejectedToTheOffRoute("Tell me about absolute neutrophil count and neutrophil percentage");
    }

    @Test
    void unknownBiomarkerIsRejectedToTheIntentOffRoute() {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "DEFINITION", "[\"MADE_UP_TEST\"]", "null", false, true, false,
                false, false, false, "\"made up test\""));

        assertRejectedToTheOffRoute("Explain this unfamiliar laboratory marker");
        verify(embedding, never()).embed(org.mockito.ArgumentMatchers.contains("made up test"));
    }

    @Test
    void unauthorizedModelFieldIsRejectedAndCannotSelectReport() {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "PERSONAL_FACT", "[]", "\"laboratory result\"", true, false, false,
                false, false, false, "null").replace("}", ",\"reportId\":\"other-user-report\"}"));

        assertRejectedToTheOffRoute("Explain my unfamiliar lab result");
        verify(personal, never()).retrieveMedicalReport(any(), anyString());
    }

    @Test
    void explicitPersonalQuestionKeepsItsIntentOffRouteWhenClassifierFails() {
        when(ai.generateText(anyString(), anyString())).thenThrow(new AiProviderException(
                AiProviderException.Reason.TEMPORARY_FAILURE, "synthetic timeout"));

        assertRejectedToTheOffRoute("Explain my unfamiliar lab result");
    }

    @Test
    void malformedOutputCannotTriggerASecondClassificationCall() {
        when(ai.generateText(anyString(), anyString())).thenReturn("not-json");

        assertRejectedToTheOffRoute("Explain an unfamiliar laboratory result");
    }

    @Test
    void classifierPromptMinimizesIdentifiersValuesAndEmail() {
        when(ai.generateText(anyString(), anyString())).thenReturn(json(
                "COMPARISON", "[\"LDL_C\",\"HDL_C\"]", "null", false, true, true,
                false, false, false, "null"));

        manager().retrieve(request("Compare LDL and HDL for patient-123 at 60 mg/dL, a@b.com"));

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(ai).generateText(anyString(), prompt.capture());
        assertThat(prompt.getValue()).contains("LDL", "HDL", "[redacted]", "[value]")
                .doesNotContain("patient-123", "60 mg/dL", "a@b.com");
        assertRetrievalQueries("hdl definition", "ldl definition");
    }

    private void assertRetrievalQueries(String... expected) {
        ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
        verify(embedding, times(expected.length)).embed(input.capture());
        assertThat(input.getAllValues()).containsExactlyElementsOf(java.util.Arrays.stream(expected)
                .map(value -> "task: question answering | query: " + value).toList());
        verify(repository, times(expected.length)).findNearest(VECTOR, 12);
    }

    /**
     * E4, never stricter than OFF: one intent call, then exactly the route (result or exception) the same request
     * takes with intent understanding off; a rejected interpretation never becomes a clarification by itself.
     */
    private void assertRejectedToTheOffRoute(String question) {
        var off = route(new HybridRetrievalManager(personal, embedding, repository, new QueryEmbeddingInputFormatter(),
                new MayoEvidenceSelector(), SelectiveIntentUnderstandingService.disabled()), question);
        assertThat(route(manager(), question)).isEqualTo(off).isNotEqualTo(IntentClarificationRequiredException.class);
        verify(ai, times(1)).generateText(anyString(), anyString());
    }

    private Object route(HybridRetrievalManager manager, String question) {
        try {
            return manager.retrieve(request(question));
        } catch (RuntimeException failure) {
            return failure.getClass();
        }
    }

    private HybridRetrievalManager manager() {
        var understanding = new SelectiveIntentUnderstandingService(ai, new ObjectMapper(), true);
        return new HybridRetrievalManager(personal, embedding, repository, new QueryEmbeddingInputFormatter(),
                new MayoEvidenceSelector(), understanding);
    }

    private RetrievalRequest request(String question) {
        return new RetrievalRequest(PRINCIPAL, question, null, null);
    }

    private String json(String intent, String biomarkers, String broad, boolean personalRequested,
            boolean mayoRequested, boolean comparison, boolean previous, boolean ambiguity,
            boolean clarification, String concept) {
        return "{\"intent\":\"" + intent + "\",\"canonicalBiomarkers\":" + biomarkers
                + ",\"broadMedicalTopic\":" + broad + ",\"personalRequested\":" + personalRequested
                + ",\"mayoRequested\":" + mayoRequested + ",\"comparison\":" + comparison
                + ",\"refersToPreviousContext\":" + previous + ",\"essentialAmbiguity\":" + ambiguity
                + ",\"requiresClarification\":" + clarification + ",\"retrievalConcept\":" + concept + "}";
    }
}
