package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.embedding.QueryEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PersonalFactRoutingTests {
    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("synthetic-owner", null, null, false);
    private static final double[] VECTOR = new double[1536];
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository repository = mock(MayoVectorKnowledgeRepository.class);
    private final AiProvider classifier = mock(AiProvider.class);

    @ParameterizedTest
    @ValueSource(strings = {
            "What's my health score?",
            "What is my hemoglobin result?",
            "What was my fasting glucose result?",
            "Show my fasting glucose value",
            "What are my latest ALT results?",
            "Is my hemoglobin flagged LOW in my report?",
            "Was my hemoglobin marked HIGH in my report?",
            "Is my hemoglobin reported as NORMAL?"
    })
    void storedFactsBypassMayoAndEvenAnEnabledSelectiveClassifier(String question) {
        boolean scoreRequest = question.equals("What's my health score?");
        var context = scoreRequest ? summary()
                : RetrievedPersonalContext.available("MEDICAL_REPORT", "latest", "Synthetic", "synthetic facts");
        if (!scoreRequest) when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(context);

        var result = manager(true).retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.personalContexts()).containsExactly(context);
        assertThat(result.mayoKnowledge()).isEmpty();
        if (scoreRequest) verify(personal).retrieveHealthSummary(PRINCIPAL);
        else verify(personal).retrieveLatestMedicalReport(PRINCIPAL);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, repository, classifier);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "What does hemoglobin mean?|hemoglobin definition",
            "What is fasting glucose?|fasting glucose definition",
            "What does a low hemoglobin result mean?|hemoglobin clinical interpretation"
    })
    void generalExplanationsRetainMayoWithoutPersonalRetrieval(String question, String query) {
        stubMayo();

        var result = manager(true).retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        assertThat(result.personalContexts()).isEmpty();
        verifyMayo(query);
        verifyNoInteractions(personal, classifier);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Why is my hemoglobin low?|hemoglobin clinical interpretation",
            "What does my low hemoglobin mean?|hemoglobin clinical interpretation",
            "Can you explain my abnormal glucose result?|glucose laboratory test information",
            "What does my fasting glucose result mean?|fasting glucose definition",
            "Why is my hemoglobin flagged LOW in my report?|hemoglobin clinical interpretation",
            "Explain my fasting glucose result|fasting glucose laboratory test information",
            "Tell me about my hemoglobin result|hemoglobin laboratory test information",
            "What was my fasting glucose result and how was it collected?|fasting glucose laboratory test information"
    })
    void explanationsAreNotSuppressedByPersonalOrResultWording(String question, String query) {
        var context = latest();
        stubMayo();

        var result = manager(false).retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        assertThat(result.personalContexts()).containsExactly(context);
        verify(personal).retrieveLatestMedicalReport(PRINCIPAL);
        verifyMayo(query);
        verifyNoInteractions(classifier);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Do I need to fast for a fasting glucose test?|MAYO_ONLY|fasting glucose patient preparation fasting requirements",
            "Is fasting required for my glucose test?|HYBRID|glucose patient preparation fasting requirements",
            "How should I prepare for my fasting glucose test?|HYBRID|fasting glucose patient preparation fasting requirements",
            "What specimen is required for my glucose test?|HYBRID|glucose specimen requirements",
            "What are my fasting glucose reference values?|HYBRID|fasting glucose reference values"
    })
    void preparationSpecimenAndReferenceQuestionsRetainEvidence(String question, RetrievalMode mode, String query) {
        if (mode == RetrievalMode.HYBRID) summary();
        stubMayo();

        var result = manager(false).retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(mode);
        verifyMayo(query);
        if (mode == RetrievalMode.HYBRID) verify(personal).retrieveHealthSummary(PRINCIPAL);
        else verifyNoInteractions(personal);
        verifyNoInteractions(classifier);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What was my fasting glucose result?", "What was this fasting glucose result?"})
    void explicitReportContextKeepsPrecedenceForStoredFacts(String question) {
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "owned-report", "Synthetic",
                Map.of("value", 13.5, "flag", "NORMAL"));
        when(personal.retrieveMedicalReport(PRINCIPAL, "owned-report")).thenReturn(context);

        var result = manager(true).retrieve(request(question, "MEDICAL_REPORT", "owned-report"));

        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.personalContexts()).containsExactly(context);
        verify(personal).retrieveMedicalReport(PRINCIPAL, "owned-report");
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, repository, classifier);
    }

    @Test
    void flagQuestionDoesNotSetOrInferTheStoredFlag() {
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "owned-report", "Synthetic",
                Map.of("flag", "NORMAL"));
        when(personal.retrieveMedicalReport(PRINCIPAL, "owned-report")).thenReturn(context);

        var result = manager(true).retrieve(request(
                "Is my hemoglobin flagged LOW in my report?", "MEDICAL_REPORT", "owned-report"));

        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.personalContexts()).containsExactly(context);
        assertThat(result.personalContexts().get(0).payload()).isEqualTo(Map.of("flag", "NORMAL"));
        verifyNoInteractions(embedding, repository, classifier);
    }

    @Test
    void missingOwnedReportStillFailsWithoutSummaryOrMayoFallback() {
        var failure = new ResourceNotFoundException("Report not found.");
        when(personal.retrieveMedicalReport(PRINCIPAL, "missing-report")).thenThrow(failure);

        assertThatThrownBy(() -> manager(false).retrieve(request(
                "What was my fasting glucose result?", "MEDICAL_REPORT", "missing-report")))
                .isSameAs(failure);

        verify(personal).retrieveMedicalReport(PRINCIPAL, "missing-report");
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, repository, classifier);
    }

    @Test
    void ordinaryDisabledRoutingNeverCallsClassifierForAnUnresolvedQuestion() {
        assertThat(manager(false).retrieve(request("What does an unlisted analyte mean?", null, null)).mode())
                .isEqualTo(RetrievalMode.NONE);
        verifyNoInteractions(personal, embedding, repository, classifier);
    }

    @Test
    void specimenAmbiguityWithAClassifierFailureTakesTheIntentOffRoute() {
        // E4, never stricter than OFF: a failed interpretation is not a clarification; the deterministic route answers.
        assertThat(MedicalQuestionProfile.analyze("What does high creatinine mean?").materiallyAmbiguous())
                .isTrue();
        stubMayo();
        when(classifier.generateText(anyString(), anyString())).thenReturn("not valid JSON");
        var off = manager(false).retrieve(request("What does high creatinine mean?", null, null));

        assertThat(manager(true).retrieve(request("What does high creatinine mean?", null, null))).isEqualTo(off);

        verify(classifier).generateText(anyString(), anyString());
        verifyNoInteractions(personal);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "كم نسبة الهيموجلوبين عندي؟|PERSONAL_ONLY",
            "وش الهيموجلوبين؟|MAYO_ONLY",
            "وش يعني ارتفاع ALT عندي؟|HYBRID"
    })
    void existingSupportedArabicRoutesRemainUnchanged(String question, RetrievalMode mode) {
        if (mode != RetrievalMode.MAYO_ONLY) latest();
        if (mode != RetrievalMode.PERSONAL_ONLY) stubMayo();

        assertThat(manager(false).retrieve(request(question, null, null)).mode()).isEqualTo(mode);

        if (mode == RetrievalMode.PERSONAL_ONLY) verifyNoInteractions(embedding, repository);
        else {
            verify(embedding).embed(anyString());
            verify(repository).findNearest(VECTOR, 12);
        }
        verifyNoInteractions(classifier);
    }

    @Test
    void generalHemoglobinExplanationStillReturnsEligibleMedicalEvidence() {
        var evidence = new MayoKnowledgeSearchResult("synthetic-chunk", "MAYO", MayoSourceDocument.INTERPRETIVE,
                "v1", "HGB", "Hemoglobin, Blood", "CLINICAL_INFORMATION", 1, 1, 1, "HGB", null,
                "Hemoglobin is an oxygen-carrying protein in red blood cells.", "synthetic-hash", 0.8);
        stubMayo();
        when(repository.findNearest(VECTOR, 12)).thenReturn(List.of(evidence));

        assertThat(manager(false).retrieve(request("What does hemoglobin mean?", null, null)).mayoKnowledge())
                .containsExactly(evidence);
        verifyNoInteractions(personal, classifier);
    }

    private HybridRetrievalManager manager(boolean selectiveEnabled) {
        return new HybridRetrievalManager(personal, embedding, repository, new QueryEmbeddingInputFormatter(),
                new MayoEvidenceSelector(),
                new SelectiveIntentUnderstandingService(classifier, new ObjectMapper(), selectiveEnabled));
    }

    private RetrievalRequest request(String question, String type, String id) {
        return new RetrievalRequest(PRINCIPAL, question, type, id);
    }

    private RetrievedPersonalContext summary() {
        var context = RetrievedPersonalContext.available("HEALTH_SUMMARY", null, "Synthetic", "synthetic facts");
        when(personal.retrieveHealthSummary(PRINCIPAL)).thenReturn(context);
        return context;
    }

    private RetrievedPersonalContext latest() {
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "latest", "Synthetic", "synthetic facts");
        when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(context);
        return context;
    }

    private void stubMayo() {
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, VECTOR));
        when(repository.findNearest(any(double[].class), anyInt())).thenReturn(List.of());
    }

    private void verifyMayo(String query) {
        verify(embedding).embed("task: question answering | query: " + query);
        verify(repository).findNearest(VECTOR, 12);
        verifyNoMoreInteractions(embedding, repository);
    }
}
