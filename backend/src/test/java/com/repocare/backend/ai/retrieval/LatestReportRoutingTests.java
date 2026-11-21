package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.chat.PersonalizedGroundingComposer;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LatestReportRoutingTests {
    private static final AuthenticatedFirebasePrincipal OWNER =
            new AuthenticatedFirebasePrincipal("owner", null, null, false);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository mayo = mock(MayoVectorKnowledgeRepository.class);
    private final HybridRetrievalManager manager = new HybridRetrievalManager(personal, embedding, mayo);

    @ParameterizedTest
    @ValueSource(strings = {"What is my hemoglobin result?", "What was my fasting glucose result?",
            "How was my hemoglobin in my latest report?", "What is my ALT value in my most recent report?"})
    void existingEnglishLabRequestsResolveOneVerifiedLatestReportWithoutMayo(String question) {
        var context = latest(List.of());
        var result = manager.retrieve(request(question, null, null));
        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.personalContexts()).containsExactly(context);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Explain my latest report", "Explain my most recent medical report", "What is my last report?"})
    void broadLatestRequestsResolveOwnershipButClarifyBeforeMayoOrGeneration(String question) {
        latest(List.of());
        assertThatThrownBy(() -> manager.retrieve(request(question, null, null)))
                .isInstanceOf(IntentClarificationRequiredException.class);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    @ParameterizedTest
    @CsvSource({"MEDICAL_REPORT, attached-report", "REPORT_INSIGHT, attached-report", "HEALTH_SUMMARY,"})
    void explicitContextKeepsPrecedenceOverLatestWording(String type, String id) {
        var context = RetrievedPersonalContext.available(type, id, "Synthetic", "synthetic");
        switch (type) {
            case "MEDICAL_REPORT" -> when(personal.retrieveMedicalReport(OWNER, id)).thenReturn(context);
            case "REPORT_INSIGHT" -> when(personal.retrieveReportInsight(OWNER, id)).thenReturn(context);
            default -> when(personal.retrieveHealthSummary(OWNER)).thenReturn(context);
        }
        var result = manager.retrieve(request("What was my hemoglobin result in my latest report?", type, id));
        assertThat(result.personalContexts()).containsExactly(context);
        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        verify(personal, never()).retrieveLatestMedicalReport(any());
        verifyNoInteractions(embedding, mayo);
    }

    @Test
    void explicitForeignReportStillFailsWithoutLatestFallback() {
        var failure = new ResourceNotFoundException("Medical report not found.");
        when(personal.retrieveMedicalReport(OWNER, "foreign")).thenThrow(failure);
        assertThatThrownBy(() -> manager.retrieve(request("What is my hemoglobin result?", "MEDICAL_REPORT", "foreign")))
                .isSameAs(failure);
        verify(personal).retrieveMedicalReport(OWNER, "foreign");
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    @Test
    void broadLatestExplanationSummarizesOnlyTheExplicitlyAttachedReport() {
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "attached-report", "Synthetic",
                new MedicalReportContext("attached-report", "Synthetic", "CBC", "COMPLETED", null, List.of()));
        when(personal.retrieveMedicalReport(OWNER, "attached-report")).thenReturn(context);
        var result = manager.retrieve(request("Explain my latest report", "MEDICAL_REPORT", "attached-report"));
        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.questionDecision().purpose()).isEqualTo("FULL_REPORT_SUMMARY");
        assertThat(result.personalContexts()).containsExactly(context);
        verify(personal).retrieveMedicalReport(OWNER, "attached-report");
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    @Test
    void missingLatestReportDoesNotTriggerSummaryOrMayoFallback() {
        var failure = new ResourceNotFoundException("Medical report not found.");
        when(personal.retrieveLatestMedicalReport(OWNER)).thenThrow(failure);
        assertThatThrownBy(() -> manager.retrieve(request("What is my hemoglobin result?", null, null)))
                .isSameAs(failure);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    @Test
    void latestInterpretationEmbedsOnlyTheGenericMedicalTopic() {
        latest(List.of(new MedicalReportBiomarkerContext("HGB", "Hemoglobin", 13.5, "EQ", "g/dL", null, null, "NORMAL")));
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, new double[1536]));
        when(mayo.findNearest(any(), anyInt())).thenReturn(List.of());
        var result = manager.retrieve(request("What does my low hemoglobin mean in my latest report?", null, null));
        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        verify(embedding).embed("task: question answering | query: hemoglobin clinical interpretation");
        verify(mayo).findNearest(any(), eq(12));
        verifyNoMoreInteractions(embedding, mayo);
    }

    @Test
    void questionAndHistoryCannotSupplyAReportId() {
        var context = latest(List.of());
        var resolution = new ConversationQuestionResolver().resolve("What about mine?", List.of(
                new ConversationHistoryMessage("USER", "My hemoglobin in report foreign-id was low")));
        var result = manager.retrieve(request(resolution.retrievalQuestion(), null, null));
        assertThat(result.personalContexts()).containsExactly(context);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    @Test
    void missingRequestedBiomarkerDoesNotFetchOlderReportsOrDisplayOtherMeasurements() {
        var context = latest(List.of(new MedicalReportBiomarkerContext("ALT", "ALT", 42.0, "EQ", "U/L", null, null, "HIGH")));
        var result = manager.retrieve(request("What is my hemoglobin result? reportId foreign-id", null, null));
        var grounding = new PersonalizedGroundingComposer().compose("What is my hemoglobin result?", "hemoglobin",
                result.personalContexts());
        assertThat(result.personalContexts()).containsExactly(context);
        assertThat(grounding.deterministicFacts()).contains("requested biomarker could not be matched")
                .doesNotContain("42", "ALT", "HIGH");
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    private RetrievedPersonalContext latest(List<MedicalReportBiomarkerContext> biomarkers) {
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "backend-selected", "PRIVATE_LABEL",
                new MedicalReportContext("backend-selected", "PRIVATE_REPORT", "CBC", "COMPLETED", null, biomarkers));
        when(personal.retrieveLatestMedicalReport(OWNER)).thenReturn(context);
        return context;
    }

    private RetrievalRequest request(String question, String type, String id) {
        return new RetrievalRequest(OWNER, question, type, id);
    }
}
