package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.PersonalContextStatus;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingProviderException;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.embedding.QueryEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.aichat.AiChatValidationException;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class HybridRetrievalManagerTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("test-user", "test@example.com", "Test", true);
    private static final double[] VECTOR = new double[1536];
    private static final MayoKnowledgeSearchResult KNOWLEDGE = new MayoKnowledgeSearchResult(
            "chunk-1", "MAYO", MayoSourceDocument.INTERPRETIVE, "v1", "ALT", "ALT",
            "INTERPRETATION", 1, 1, 1, "ALT", null,
            "ALT bilirubin glucose reference range. Patient preparation: fasting is not required.",
            "test-hash", 0.8);

    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository repository = mock(MayoVectorKnowledgeRepository.class);
    private final QueryEmbeddingInputFormatter formatter = spy(new QueryEmbeddingInputFormatter());
    private final RetrievalManager manager = new HybridRetrievalManager(personal, embedding, repository, formatter);

    @ParameterizedTest
    @ValueSource(strings = {"Hello", "Hi!", "Thanks", "How are you?", "What is the weather?",
            "My name is Test", "Explain my Java code", "What is an alternative?",
            "What is a book report?", "What is a device driver?", "What is a user profile?",
            "My salary is high. Should I be concerned?", "My office is on a high floor"})
    void nonHealthConversationNeedsNoRetrieval(String question) {
        RetrievalResult result = manager.retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.NONE);
        assertThat(result.personalContexts()).isEmpty();
        assertThat(result.mayoKnowledge()).isEmpty();
        verifyNoInteractions(personal, formatter, embedding, repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"GENERAL"})
    void generalAltDefinitionUsesOnlyMayo(String hint) {
        stubMayo(List.of(KNOWLEDGE));

        RetrievalResult result = manager.retrieve(request("What is ALT?", hint, null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        assertThat(result.personalContexts()).isEmpty();
        assertSelectedEvidence("What is ALT?", result);
        verifyMayo("What is ALT?", "task: question answering | query: What is ALT?");
        verifyNoInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Do I need to fast before an ALT blood test?",
            "How should I prepare for an ALT test?",
            "What specimen is required for an ALT test?",
            "Is fasting required for a glucose blood test?",
            "Should I avoid food before an ALT test?",
            "Does an ALT test require an empty stomach?",
            "Is an ALT test performed on blood or urine?"
    })
    void generalLabTestRequirementQuestionsUseOnlyMayo(String question) {
        stubMayo(List.of(KNOWLEDGE));

        RetrievalResult result = manager.retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        assertThat(result.personalContexts()).isEmpty();
        assertSelectedEvidence(question, result);
        verifyMayo(question, "task: question answering | query: " + question);
        verifyNoInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Do I need to fast for a marathon?",
            "How should I prepare for my interview?",
            "Is a passport required for this trip?",
            "Should I avoid food before a morning workout?"
    })
    void nonMedicalRequirementQuestionsDoNotTriggerMayo(String question) {
        RetrievalResult result = manager.retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.NONE);
        assertThat(result.personalContexts()).isEmpty();
        assertThat(result.mayoKnowledge()).isEmpty();
        verifyNoInteractions(personal, formatter, embedding, repository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What are the latest ALT guidelines?", "Show recent glucose guidelines",
            "List glucose reference ranges", "Tell me about ALT", "Is high ALT dangerous?"})
    void generalClinicalQuestionsNeverSelectPersonalData(String question) {
        stubMayo(List.of(KNOWLEDGE));

        RetrievalResult result = manager.retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        assertThat(result.personalContexts()).isEmpty();
        assertSelectedEvidence(question, result);
        verifyMayo(question, "task: question answering | query: " + question);
        verifyNoInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Show my dashboard",
            "My bilirubin is high", "My bilirubin is low",
            "My bilirubin is elevated"})
    void personalFactsWithoutExactHintUseHealthSummary(String question) {
        RetrievedPersonalContext context = stubPersonal("HEALTH_SUMMARY", null);

        RetrievalResult result = manager.retrieve(request(question, null, null));

        assertPersonalOnly(result, context);
        verify(personal).retrieveHealthSummary(PRINCIPAL);
        verifyNoMoreInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What was my ALT value?", "What are my latest ALT results?"})
    void labFactsWithoutExactHintUseTheVerifiedLatestReport(String question) {
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "latest", "Synthetic", "safe payload");
        when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(context);
        var result = manager.retrieve(request(question, null, null));
        assertPersonalOnly(result, context);
        verify(personal).retrieveLatestMedicalReport(PRINCIPAL);
        verifyNoMoreInteractions(personal);
    }

    // Q3 follow-up 1: "What is/was my latest report?" now summarizes the latest report (see the test below).
    @ParameterizedTest
    @ValueSource(strings = {"When was my latest report?", "When was my last test?"})
    void broadLatestReportRequestsResolveTheReportButClarifyTheSubject(String question) {
        when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(
                RetrievedPersonalContext.available("MEDICAL_REPORT", "latest", "Synthetic", "safe payload"));
        assertThatThrownBy(() -> manager.retrieve(request(question, null, null)))
                .isInstanceOf(IntentClarificationRequiredException.class);
        verify(personal).retrieveLatestMedicalReport(PRINCIPAL);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(formatter, embedding, repository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What was my latest report?", "What is my latest report?"})
    void latestReportWhatQuestionsSummarizeTheVerifiedLatestReport(String question) {
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "latest", "Synthetic", "safe payload");
        when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(context);
        var result = manager.retrieve(request(question, null, null));
        assertThat(result.questionDecision().purpose()).isEqualTo("FULL_REPORT_SUMMARY");
        assertThat(result.personalContexts()).containsExactly(context);
        verify(personal).retrieveLatestMedicalReport(PRINCIPAL);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(formatter, embedding, repository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What were my results?", "What are my values?"})
    void unspecifiedPersonalMeasurementsClarifyInsteadOfUsingUnrelatedSummaryHighlights(String question) {
        assertThatThrownBy(() -> manager.retrieve(request(question, null, null)))
                .isInstanceOf(IntentClarificationRequiredException.class);
        verifyNoInteractions(personal, formatter, embedding, repository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"My ALT is high. What does that mean?",
            "My ALT is elevated. Should I be concerned?", "What does my high ALT indicate?",
            "My bilirubin is high. What does that mean?"})
    void personalMeasurementExplanationUsesHealthSummaryAndMayo(String question) {
        boolean latest = !question.contains("bilirubin");
        RetrievedPersonalContext context = latest ? stubLatest() : stubPersonal("HEALTH_SUMMARY", null);
        stubMayo(List.of(KNOWLEDGE));

        RetrievalResult result = manager.retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        assertThat(result.personalContexts()).containsExactly(context);
        assertSelectedEvidence(question, result);
        if (latest) verify(personal).retrieveLatestMedicalReport(PRINCIPAL);
        else verify(personal).retrieveHealthSummary(PRINCIPAL);
        verifyNoMoreInteractions(personal);
        verifyMayo(question, "task: question answering | query: " + question);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Do I need to fast before my ALT blood test?",
            "How should I prepare for my glucose test?",
            "What specimen is required for my ALT test?"
    })
    void personalLabTestRequirementQuestionsRemainHybrid(String question) {
        RetrievedPersonalContext context = stubPersonal("HEALTH_SUMMARY", null);
        stubMayo(List.of(KNOWLEDGE));

        RetrievalResult result = manager.retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        assertThat(result.personalContexts()).containsExactly(context);
        assertSelectedEvidence(question, result);
        verify(personal).retrieveHealthSummary(PRINCIPAL);
        verifyNoMoreInteractions(personal);
        verifyMayo(question, "task: question answering | query: " + question);
    }

    @ParameterizedTest
    @CsvSource({
            "MEDICAL_REPORT, rep-123", "REPORT_INSIGHT, rep-123", "HEALTH_SUMMARY,",
            "HEALTH_ALERT, alert-1", "HEALTH_ALERT,", "DEVICE, dev-1", "DEVICE,",
            "SENSOR_READING,", "PROFILE,"
    })
    void personalHintDelegatesToExactlyTheSelectedSource(String type, String id) {
        RetrievedPersonalContext context = stubPersonal(type, id);

        RetrievalResult result = manager.retrieve(request("What values are in this report?", type, id));

        assertPersonalOnly(result, context);
        verifyPersonal(type, id);
        verifyNoMoreInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "What does this high ALT mean?",
            "What is ALT?",
            "What is this test?",
            "What does this test mean?",
            "Is fasting required?",
            "How should I prepare for this test?",
            "What specimen is required for this test?",
            "Is this test performed on blood or urine?",
            "What are the reference values?"
    })
    void exactReportHintStillAllowsMayoKnowledgeQuestions(String question) {
        RetrievedPersonalContext context = stubPersonal("MEDICAL_REPORT", "rep-123");
        stubMayo(List.of(KNOWLEDGE));

        RetrievalResult result = manager.retrieve(request(question, "MEDICAL_REPORT", "rep-123"));

        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        assertThat(result.personalContexts()).containsExactly(context);
        assertSelectedEvidence(question, result);
        InOrder order = inOrder(personal, formatter, embedding, repository);
        order.verify(personal).retrieveMedicalReport(PRINCIPAL, "rep-123");
        String generic = MedicalQuestionProfile.analyze(question).genericEmbeddingQuery();
        order.verify(formatter).format(generic);
        order.verify(embedding).embed("task: question answering | query: " + generic);
        order.verify(repository).findNearest(VECTOR, 12);
        verifyNoMoreInteractions(personal, formatter, embedding, repository);
    }

    @ParameterizedTest
    @CsvSource({
            "MEDICAL_REPORT,", "MEDICAL_REPORT, ''", "MEDICAL_REPORT, '   '",
            "REPORT_INSIGHT,", "REPORT_INSIGHT, ''", "REPORT_INSIGHT, '   '"
    })
    void exactReportTypesRequireNonblankReportId(String type, String id) {
        assertThatThrownBy(() -> manager.retrieve(request("Hello", type, id)))
                .isInstanceOf(AiChatValidationException.class)
                .hasMessageContaining(type).hasMessageContaining("reportId");
        verifyNoInteractions(personal, formatter, embedding, repository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"MEDICAL_REPORT", "REPORT_INSIGHT", "HEALTH_ALERT", "DEVICE"})
    void missingOrUnownedExactResourceFailsBeforeEmbeddingWithoutFallback(String type) {
        ResourceNotFoundException failure = new ResourceNotFoundException("Resource not found.");
        when(personalCall(type, "other-user-resource")).thenThrow(failure);

        assertThatThrownBy(() -> manager.retrieve(request(
                "What does this high ALT mean?", type, "other-user-resource")))
                .isSameAs(failure);

        verifyPersonal(type, "other-user-resource");
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(formatter, embedding, repository);
    }

    @ParameterizedTest
    @CsvSource({
            "What is my latest sensor reading?, SENSOR_READING",
            "What are my latest band readings?, SENSOR_READING",
            "Is my heart rate normal?, SENSOR_READING",
            "What is my blood oxygen?, SENSOR_READING",
            "Show my devices, DEVICE",
            "List my alerts, HEALTH_ALERT",
            "Show my profile, PROFILE"
    })
    void explicitPersonalSourceWordsSelectExistingNoIdMethods(String question, String type) {
        RetrievedPersonalContext context = stubPersonal(type, null);

        RetrievalResult result = manager.retrieve(request(question, null, null));

        assertPersonalOnly(result, context);
        verifyPersonal(type, null);
        verifyNoMoreInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"reading-1", "dev-1", "heartRate", "dev-1:heartRate"})
    void sensorHintIdIsRejectedWithoutGuessingItsMeaning(String id) {
        assertThatThrownBy(() -> manager.retrieve(request(
                "What is my latest sensor reading?", "SENSOR_READING", id)))
                .isInstanceOf(AiChatValidationException.class)
                .hasMessageContaining("SENSOR_READING contextId").hasMessageContaining("ambiguous");
        verifyNoInteractions(personal, formatter, embedding, repository);
    }

    @ParameterizedTest
    @CsvSource({",", "MEAL_ANALYSIS,", "MEAL_ANALYSIS, meal-1"})
    void latestMealAnalysisPreservesUnsupportedContext(String type, String id) {
        RetrievedPersonalContext context = RetrievedPersonalContext.unsupported(
                "MEAL_ANALYSIS", id, "Meal analysis", "Meal Analysis backend retrieval is not implemented yet.");
        when(personal.retrieveMealAnalysis(PRINCIPAL, id)).thenReturn(context);

        RetrievalResult result = manager.retrieve(request("What was my latest meal analysis?", type, id));

        assertPersonalOnly(result, context);
        assertThat(result.personalContexts().get(0).status()).isEqualTo(PersonalContextStatus.UNSUPPORTED);
        assertThat(result.personalContexts().get(0).payload()).isNull();
        verify(personal).retrieveMealAnalysis(PRINCIPAL, id);
        verifyNoMoreInteractions(personal);
    }

    @Test
    void mealFeatureExplanationDoesNotAutomaticallySelectClinicalKnowledge() {
        RetrievedPersonalContext unsupported = RetrievedPersonalContext.unsupported(
                "MEAL_ANALYSIS", "meal-1", "Meal analysis", "Meal retrieval is not implemented yet.");
        when(personal.retrieveMealAnalysis(PRINCIPAL, "meal-1")).thenReturn(unsupported);
        String question = "Explain my meal analysis";

        RetrievalResult result = manager.retrieve(request(question, "MEAL_ANALYSIS", "meal-1"));

        assertPersonalOnly(result, unsupported);
        verify(personal).retrieveMealAnalysis(PRINCIPAL, "meal-1");
        verifyNoMoreInteractions(personal);
    }

    @Test
    void factualProfileQuestionDoesNotTriggerDefinitionRetrieval() {
        RetrievedPersonalContext context = stubPersonal("PROFILE", null);

        RetrievalResult result = manager.retrieve(request("What is my age?", "PROFILE", null));

        assertPersonalOnly(result, context);
        verify(personal).retrieveHealthProfile(PRINCIPAL);
        verifyNoMoreInteractions(personal);
    }

    @Test
    void generalHintIsNotAPersonalSource() {
        RetrievalResult result = manager.retrieve(request("Hello", "GENERAL", "ignored"));

        assertThat(result.mode()).isEqualTo(RetrievalMode.NONE);
        verifyNoInteractions(personal, formatter, embedding, repository);
    }

    @Test
    void generalHintIdCannotBecomeAnExactInferredResourceId() {
        RetrievedPersonalContext context = stubPersonal("DEVICE", null);

        RetrievalResult result = manager.retrieve(request("Show my devices", "GENERAL", "not-a-device-id"));

        assertPersonalOnly(result, context);
        verify(personal).retrieveDevices(PRINCIPAL);
        verifyNoMoreInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN", "MAYO", "medical_report"})
    void unknownOrNonPublicContextTypeFailsWithoutRetrieval(String type) {
        assertThatThrownBy(() -> manager.retrieve(request("What is ALT?", type, null)))
                .isInstanceOf(AiChatValidationException.class).hasMessageContaining("Unknown contextType");
        verifyNoInteractions(personal, formatter, embedding, repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void orphanContextIdFailsWithoutRetrieval(String type) {
        assertThatThrownBy(() -> manager.retrieve(request("What is ALT?", type, "rep-1")))
                .isInstanceOf(AiChatValidationException.class).hasMessageContaining("contextType is required");
        verifyNoInteractions(personal, formatter, embedding, repository);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void emptyMayoResultsAreValidWithoutChangingSelectedMode(boolean hybrid) {
        RetrievedPersonalContext context = hybrid ? stubLatest() : null;
        stubMayo(List.of());
        String question = hybrid ? "My ALT is high. What does that mean?" : "What is ALT?";

        RetrievalResult result = manager.retrieve(request(question, null, null));

        assertThat(result.mode()).isEqualTo(hybrid ? RetrievalMode.HYBRID : RetrievalMode.MAYO_ONLY);
        assertThat(result.mayoKnowledge()).isEmpty();
        if (hybrid) {
            assertThat(result.personalContexts()).containsExactly(context);
            verify(personal).retrieveLatestMedicalReport(PRINCIPAL);
        }
        verifyNoMoreInteractions(personal);
        verifyMayo(question, "task: question answering | query: " + question);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void embeddingFailurePropagatesWithoutRetryOrRepositoryCall(boolean hybrid) {
        if (hybrid) {
            stubLatest();
        }
        EmbeddingProviderException failure = new EmbeddingProviderException(
                EmbeddingProviderException.Reason.NETWORK_ERROR, "Synthetic embedding failure");
        when(embedding.embed(anyString())).thenThrow(failure);
        String question = hybrid ? "My ALT is high. What does that mean?" : "What is ALT?";

        assertThatThrownBy(() -> manager.retrieve(request(question, null, null))).isSameAs(failure);

        String generic = MedicalQuestionProfile.analyze(question).genericEmbeddingQuery();
        verify(formatter).format(generic);
        verify(embedding).embed("task: question answering | query: " + generic);
        verifyNoMoreInteractions(formatter, embedding);
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void repositoryFailurePropagatesWithoutRetryOrSuccessfulFallback(boolean hybrid) {
        if (hybrid) {
            stubLatest();
        }
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("gemini-embedding-2", 1536, VECTOR));
        FirestorePersistenceException failure = new FirestorePersistenceException("Synthetic repository failure");
        when(repository.findNearest(any(double[].class), anyInt())).thenThrow(failure);
        String question = hybrid ? "My ALT is high. What does that mean?" : "What is ALT?";

        assertThatThrownBy(() -> manager.retrieve(request(question, null, null))).isSameAs(failure);

        verifyMayo(question, "task: question answering | query: " + question);
    }

    @ParameterizedTest
    @CsvSource({
            "HEALTH_SUMMARY,", "MEDICAL_REPORT, rep-1", "REPORT_INSIGHT, rep-1",
            "HEALTH_ALERT, alert-1", "SENSOR_READING,", "DEVICE, dev-1", "PROFILE,"
    })
    void embeddingUsesOnlyCurrentQuestionAndNeverAppendsStructuredPersonalContext(String type, String id) {
        // Synthetic payload markers must never enter the query; the question itself may be personal.
        RetrievedPersonalContext context = RetrievedPersonalContext.available(type, id, "private-label",
                Map.of("summary", "private-summary", "biomarkers", "private-values",
                        "report", "private-report", "insight", "private-insight", "alerts", "private-alerts",
                        "sensors", "private-readings", "device", "private-device", "profile", "private-profile"));
        when(personalCall(type, id)).thenReturn(context);
        stubMayo(List.of(KNOWLEDGE));
        String question = "  My ALT is high.\nWhat   does that mean?  ";

        RetrievalResult result = manager.retrieve(request(question, type, id));

        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        assertThat(result.personalContexts()).containsExactly(context);
        verifyMayo(question, "task: question answering | query: My ALT is high. What does that mean?");
        verifyPersonal(type, id);
        verifyNoMoreInteractions(personal);
    }

    @Test
    void nullRequestFailsBeforeAnyRetrieval() {
        assertThatThrownBy(() -> manager.retrieve(null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("request is required");
        verifyNoInteractions(personal, formatter, embedding, repository);
    }

    @Test
    void springWiresManagerUsingOnlyMockedRetrievalDependencies() {
        new ApplicationContextRunner()
                .withBean(PersonalContextRetrievalService.class, () -> personal)
                .withBean(EmbeddingProvider.class, () -> embedding)
                .withBean(MayoVectorKnowledgeRepository.class, () -> repository)
                .withUserConfiguration(HybridRetrievalManager.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(RetrievalManager.class);
                    RetrievalResult result = context.getBean(RetrievalManager.class)
                            .retrieve(request("Hello", null, null));
                    assertThat(result.mode()).isEqualTo(RetrievalMode.NONE);
                });
        verifyNoInteractions(personal, embedding, repository);
    }

    private RetrievalRequest request(String question, String type, String id) {
        return new RetrievalRequest(PRINCIPAL, question, type, id);
    }

    private void stubMayo(List<MayoKnowledgeSearchResult> results) {
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("gemini-embedding-2", 1536, VECTOR));
        when(repository.findNearest(any(double[].class), anyInt())).thenReturn(results);
    }

    private void verifyMayo(String question, String ignoredLegacyExpectation) {
        String generic = MedicalQuestionProfile.analyze(question).genericEmbeddingQuery();
        verify(formatter).format(generic);
        ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
        verify(embedding).embed(input.capture());
        assertThat(input.getValue()).isEqualTo("task: question answering | query: " + generic);
        verify(repository).findNearest(VECTOR, 12);
        verifyNoMoreInteractions(formatter, embedding, repository);
    }

    private void assertPersonalOnly(RetrievalResult result, RetrievedPersonalContext context) {
        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.personalContexts()).containsExactly(context);
        assertThat(result.mayoKnowledge()).isEmpty();
        verifyNoInteractions(formatter, embedding, repository);
    }

    private void assertSelectedEvidence(String question, RetrievalResult result) {
        assertThat(result.mayoKnowledge()).isEqualTo(new MayoEvidenceSelector()
                .select(MedicalQuestionProfile.analyze(question), List.of(KNOWLEDGE)));
    }

    private RetrievedPersonalContext stubPersonal(String type, String id) {
        RetrievedPersonalContext context = RetrievedPersonalContext.available(type, id, "Synthetic context", "safe payload");
        when(personalCall(type, id)).thenReturn(context);
        return context;
    }

    private RetrievedPersonalContext stubLatest() {
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "latest", "Synthetic", "safe payload");
        when(personal.retrieveLatestMedicalReport(PRINCIPAL)).thenReturn(context);
        return context;
    }

    private RetrievedPersonalContext personalCall(String type, String id) {
        return switch (type) {
            case "HEALTH_SUMMARY" -> personal.retrieveHealthSummary(PRINCIPAL);
            case "MEDICAL_REPORT" -> personal.retrieveMedicalReport(PRINCIPAL, id);
            case "REPORT_INSIGHT" -> personal.retrieveMedicalReport(PRINCIPAL, id);
            case "HEALTH_ALERT" -> id == null
                    ? personal.retrieveHealthAlerts(PRINCIPAL) : personal.retrieveHealthAlert(PRINCIPAL, id);
            case "DEVICE" -> id == null
                    ? personal.retrieveDevices(PRINCIPAL) : personal.retrieveDevice(PRINCIPAL, id);
            case "SENSOR_READING" -> personal.retrieveBandReadings(PRINCIPAL);
            case "PROFILE" -> personal.retrieveHealthProfile(PRINCIPAL);
            default -> throw new IllegalArgumentException("Unexpected test source: " + type);
        };
    }

    private void verifyPersonal(String type, String id) {
        switch (type) {
            case "HEALTH_SUMMARY" -> verify(personal).retrieveHealthSummary(PRINCIPAL);
            case "MEDICAL_REPORT" -> verify(personal).retrieveMedicalReport(PRINCIPAL, id);
            case "REPORT_INSIGHT" -> verify(personal).retrieveMedicalReport(PRINCIPAL, id);
            case "HEALTH_ALERT" -> {
                if (id == null) {
                    verify(personal).retrieveHealthAlerts(PRINCIPAL);
                } else {
                    verify(personal).retrieveHealthAlert(PRINCIPAL, id);
                }
            }
            case "DEVICE" -> {
                if (id == null) {
                    verify(personal).retrieveDevices(PRINCIPAL);
                } else {
                    verify(personal).retrieveDevice(PRINCIPAL, id);
                }
            }
            case "SENSOR_READING" -> verify(personal).retrieveBandReadings(PRINCIPAL);
            case "PROFILE" -> verify(personal).retrieveHealthProfile(PRINCIPAL);
            default -> throw new IllegalArgumentException("Unexpected test source: " + type);
        }
    }
}
