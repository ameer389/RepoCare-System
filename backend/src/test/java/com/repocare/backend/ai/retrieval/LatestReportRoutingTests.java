package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.repocare.backend.ai.chat.ConversationQuestionResolver;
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
        // The latest report holds the asked result, so no older report is searched.
        var context = latest(List.of(
                new MedicalReportBiomarkerContext("HGB", "Hemoglobin", 13.5, "EQ", "g/dL", null, null, "NORMAL"),
                new MedicalReportBiomarkerContext("GLUCOSE_FASTING", "Fasting glucose", 90.0, "EQ", "mg/dL", null, null, "NORMAL")));
        var result = manager.retrieve(request(question, null, null));
        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.personalContexts()).containsExactly(context);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    // "Explain my latest report" / "Explain my most recent medical report" (Q3 A) and "What is my last report?" /
    // "Show my latest results" (Q3 follow-up 1) moved to the summary test below.
    @ParameterizedTest
    @ValueSource(strings = {"When was my last test?"})
    void broadLatestRequestsResolveOwnershipButClarifyBeforeMayoOrGeneration(String question) {
        latest(List.of());
        assertThatThrownBy(() -> manager.retrieve(request(question, null, null)))
                .isInstanceOf(IntentClarificationRequiredException.class);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Explain my latest report", "Explain my most recent medical report", "اشرح لي آخر تقرير",
            "What is my last report?", "Show my latest results"})
    void latestReportReviewWordingSummarizesTheOwnedLatestReportWithoutMayo(String question) {
        var context = latest(List.of());
        var result = manager.retrieve(request(question, null, null));
        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.questionDecision().purpose()).isEqualTo("FULL_REPORT_SUMMARY");
        assertThat(result.questionDecision().canonicalCodes()).isEmpty();
        assertThat(result.personalContexts()).containsExactly(context);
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
            case "REPORT_INSIGHT" -> when(personal.retrieveMedicalReport(OWNER, id)).thenReturn(context);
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
        var context = latest(List.of(new MedicalReportBiomarkerContext("HGB", "Hemoglobin", 13.5, "EQ", "g/dL", null, null, "NORMAL")));
        var resolution = new ConversationQuestionResolver().resolve("What about mine?", List.of(
                new ConversationHistoryMessage("USER", "My hemoglobin in report foreign-id was low")));
        var result = manager.retrieve(request(resolution.retrievalQuestion(), null, null));
        assertThat(result.personalContexts()).containsExactly(context);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    // Q3 D replaced "missingRequestedBiomarkerDoesNotFetchOlderReports...": a result missing from the latest report
    // is now looked up in the user's own older reports (bounded, ownership-verified), never a question-supplied id.
    @Test
    void missingRequestedBiomarkerSearchesOnlyTheOwnersReportsAndNeverAQuestionSuppliedId() {
        latest(List.of(new MedicalReportBiomarkerContext("ALT", "ALT", 42.0, "EQ", "U/L", null, null, "HIGH")));
        var older = RetrievedPersonalContext.available("MEDICAL_REPORT", "older-cbc", "PRIVATE_LABEL",
                new MedicalReportContext("older-cbc", "PRIVATE_REPORT", "CBC", "COMPLETED", null,
                        List.of(new MedicalReportBiomarkerContext("HGB", "Hemoglobin", 14.5, "EQ", "g/dL", null, null, "NORMAL"))));
        when(personal.retrieveNewestMedicalReportWith(OWNER, "HGB")).thenReturn(java.util.Optional.of(older));
        var result = manager.retrieve(request("What is my hemoglobin result? reportId foreign-id", null, null));
        assertThat(result.personalContexts()).containsExactly(older);
        assertThat(result.resultFromOlderReport()).isTrue();
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verify(personal).retrieveNewestMedicalReportWith(OWNER, "HGB");
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, mayo);
    }

    @Test
    void requestedBiomarkerInNoReportIsReportedAsNotFound() {
        latest(List.of(new MedicalReportBiomarkerContext("ALT", "ALT", 42.0, "EQ", "U/L", null, null, "HIGH")));
        when(personal.retrieveNewestMedicalReportWith(OWNER, "HGB")).thenReturn(java.util.Optional.empty());
        assertThatThrownBy(() -> manager.retrieve(request("What is my hemoglobin?", null, null)))
                .isInstanceOfSatisfying(RequestedResultNotFoundException.class,
                        missing -> assertThat(missing.canonicalCode()).isEqualTo("HGB"));
        verifyNoInteractions(embedding, mayo);
    }

    @Test
    void explicitLatestReportWordingDoesNotSearchOlderReports() {
        var context = latest(List.of(new MedicalReportBiomarkerContext("ALT", "ALT", 42.0, "EQ", "U/L", null, null, "HIGH")));
        var result = manager.retrieve(request("What is my hemoglobin in my latest report?", null, null));
        assertThat(result.personalContexts()).containsExactly(context);
        assertThat(result.resultFromOlderReport()).isFalse();
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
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
