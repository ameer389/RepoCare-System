package com.repocare.backend.aichat;

import com.repocare.backend.ai.retrieval.ResponseContextPreparationService;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.embedding.*;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.HybridRetrievalManager;
import com.repocare.backend.ai.retrieval.RetrievalRequest;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.firebase.document.*;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

class AiChatMessagePrivacyIntegrationTests {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Is mine high?|serum creatinine clinical interpretation|true",
            "What does that mean?|serum creatinine laboratory test information|true",
            "Explain my glucose.|glucose laboratory test information|true",
            "What is cholesterol?|cholesterol definition|true",
            "What about mine?|What is my creatinine value?|false"})
    void exactEmbeddingInputContainsOnlyCurrentQuestionOrControlledCanonicalTemplate(
            String current, String query, boolean embeds) throws Exception {
        var principal = new AuthenticatedFirebasePrincipal("secret-uid", "secret-email", null, true);
        var repository = mock(ChatSessionRepository.class);
        var personal = mock(PersonalContextRetrievalService.class);
        var embedding = mock(EmbeddingProvider.class);
        var vectors = mock(MayoVectorKnowledgeRepository.class);
        var provider = mock(AiProvider.class);
        String priorSentence = "My serum creatinine was 2.1 last Tuesday in report rep_secret_123.";
        var historicalRefs = List.of(new ContextReferenceDocument("MEDICAL_REPORT", "rep_secret_123", "secret-reference-label"));
        var owned = new ChatSessionDocument("secret-doc", principal.uid(), "session", "Chat", Instant.EPOCH, Instant.EPOCH,
                List.of(new ChatMessageDocument("old-user", "USER", priorSentence, historicalRefs, Instant.EPOCH),
                        new ChatMessageDocument("old-ai", "ASSISTANT", "Previous assistant said ALT 999", historicalRefs, Instant.EPOCH)),
                historicalRefs);
        when(repository.findByUidAndSessionId(principal.uid(), "session")).thenReturn(Optional.of(owned));
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "rep_current", "Current report",
                new MedicalReportContext("rep_current", "Structured personal payload sentinel", "LAB", "COMPLETED", null,
                        List.of(new MedicalReportBiomarkerContext("creatinine", "Creatinine", 9876.5, "EQ", "mg/dL", null, null, "HIGH"))));
        when(personal.retrieveMedicalReport(principal, "rep_current")).thenReturn(context);
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("fake", 1, new double[] {1}));
        when(vectors.findNearest(any(), eq(12))).thenReturn(List.of(referenceChunk()));
        when(provider.generateText(anyString(), anyString())).thenReturn("Safe answer");
        when(repository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2);
            ChatMessageDocument assistant = call.getArgument(3);
            return new ChatSessionDocument("doc", principal.uid(), "session", "Chat", Instant.EPOCH,
                    assistant.createdAt(), List.of(user, assistant), assistant.contextReferences());
        });
        var service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(),
                new ConversationHistoryService(repository), new ConversationQuestionResolver(),
                new HybridRetrievalManager(personal, embedding, vectors), new AiChatPromptBuilder(new ObjectMapper()),
                new AiChatSafetyPolicy(), provider, new ResponseContextPreparationService(personal, new ObjectMapper()));
        var response = service.sendMessage(principal, "session", new SendChatMessageRequest(current, "MEDICAL_REPORT", "rep_current"));
        if (embeds) {
            var captured = ArgumentCaptor.forClass(String.class);
            verify(embedding).embed(captured.capture());
            assertThat(captured.getValue()).isEqualTo("task: question answering | query: " + query)
                    .doesNotContain(priorSentence, "2.1", "last Tuesday", "rep_secret_123", "Previous assistant", "999",
                            "rep_current", "9876.5", "Structured personal payload sentinel", "secret-reference-label",
                            "secret-uid", "secret-email");
        } else {
            verifyNoInteractions(embedding, vectors);
        }
        verify(personal).retrieveMedicalReport(principal, "rep_current");
        assertThat(response.userMessage().content()).isEqualTo(current);
        assertThat(response.userMessage().contextReferences()).isEmpty();
        if (current.equals("Is mine high?") || current.equals("What does that mean?")) {
            assertThat(response.assistantMessage().contextReferences()).extracting(r -> r.contextId()).containsExactly("rep_current");
            var providerPrompt = ArgumentCaptor.forClass(String.class);
            verify(provider).generateText(anyString(), providerPrompt.capture());
            // Processed relevant facts are now approved; raw payload metadata and IDs remain forbidden.
            assertThat(providerPrompt.getValue()).contains("CREATININE", "9876.5", "\"valueComparator\":\"EQ\"", "HIGH")
                    .doesNotContain(priorSentence, "Structured personal payload sentinel", "rep_current", "rep_secret_123",
                            "secret-reference-label", "secret-uid", "secret-email", "conversationHistory");
            // Q6: prior turns reach the provider only as minimized conversationContext (ids redacted), never as data.
            var json = new ObjectMapper().readTree(providerPrompt.getValue());
            assertThat(json.path("question").toString() + json.path("measurements"))
                    .doesNotContain("2.1", "last Tuesday", "Previous assistant", "999");
            assertThat(json.path("conversationContext").toString())
                    .contains("My serum creatinine was 2.1 last Tuesday in report [redacted]", "Previous assistant said ALT 999");
            verifyNoMoreInteractions(provider);
        } else if (current.equals("What is cholesterol?")) {
            // Q7b: "What is X?" on an attached report without X is general education only: no report data reaches
            // the provider (previously the "requested result is unavailable" limitation, without generation).
            var providerPrompt = ArgumentCaptor.forClass(String.class);
            verify(provider).generateText(anyString(), providerPrompt.capture());
            var json = new ObjectMapper().readTree(providerPrompt.getValue());
            assertThat(json.path("measurements").size()).isZero();
            assertThat(providerPrompt.getValue()).doesNotContain("9876.5", "rep_current", "Structured personal payload sentinel",
                    "secret-reference-label", "secret-uid", "secret-email");
            assertThat(response.assistantMessage().contextReferences()).isEmpty();
        } else {
            // Missing requested measurements and simple verified lookups no longer require generation.
            verifyNoInteractions(provider);
            if (current.equals("What about mine?"))
                assertThat(response.assistantMessage().contextReferences()).extracting(r -> r.contextId()).containsExactly("rep_current");
            else assertThat(response.assistantMessage().contextReferences()).isEmpty();
        }
    }
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "What is ALT?|What about mine?|PERSONAL_ONLY|What is my ALT value?",
            "What is creatinine?|Is mine high?|HYBRID|creatinine clinical interpretation",
            "Explain my glucose.|What does that mean?|HYBRID|glucose laboratory test information",
            "What is ALT?|What does that mean?|MAYO_ONLY|alt laboratory test information",
            "Explain my ALT.|Hello|NONE|Hello"})
    void controlledContinuityPreservesPhase5ModesWithoutExplicitHint(String prior, String current, String mode, String query) {
        var principal = new AuthenticatedFirebasePrincipal("uid", null, null, true);
        var personal = mock(PersonalContextRetrievalService.class);
        var embedding = mock(EmbeddingProvider.class);
        var vectors = mock(MayoVectorKnowledgeRepository.class);
        when(personal.retrieveHealthSummary(principal)).thenReturn(RetrievedPersonalContext.available(
                "HEALTH_SUMMARY", "summary", "Summary", new HealthSummaryContext(null, null, null, null, null,
                        List.of(), List.of(), List.of(), null, null)));
        when(personal.retrieveLatestMedicalReport(principal)).thenReturn(RetrievedPersonalContext.available(
                "MEDICAL_REPORT", "backend-selected", "Current report",
                // The latest report holds the asked results, so no older report is searched.
                new MedicalReportContext("backend-selected", "Current report", "CBC", "COMPLETED", null, List.of(
                        new MedicalReportBiomarkerContext("ALT", "ALT", "LFT", 30.0, "EQ", "U/L", 7.0, 56.0, "RANGE", "NORMAL"),
                        new MedicalReportBiomarkerContext("CREATININE", "Creatinine", "KFT", 1.0, "EQ", "mg/dL", 0.7, 1.3, "RANGE", "NORMAL"),
                        new MedicalReportBiomarkerContext("GLUCOSE_UNSPECIFIED", "Glucose", "BLOOD_GLUCOSE", 90.0, "EQ", "mg/dL", 70.0, 140.0, "RANGE", "NORMAL")))));
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("fake", 1, new double[] {1}));
        when(vectors.findNearest(any(), eq(12))).thenReturn(List.of());
        var resolution = new ConversationQuestionResolver().resolve(current, List.of(
                new ConversationHistoryMessage("USER", prior)));
        var result = new HybridRetrievalManager(personal, embedding, vectors).retrieve(
                new RetrievalRequest(principal, resolution.retrievalQuestion(), null, null));
        assertThat(result.mode().name()).isEqualTo(mode);
        if (mode.equals("PERSONAL_ONLY")) {
            assertThat(result.personalContexts()).extracting(RetrievedPersonalContext::contextType)
                    .containsExactly("MEDICAL_REPORT");
            verify(personal).retrieveLatestMedicalReport(principal);
            verifyNoMoreInteractions(personal);
        }
        if (mode.equals("HYBRID") || mode.equals("MAYO_ONLY")) {
            verify(embedding).embed("task: question answering | query: " + query);
        } else {
            verifyNoInteractions(embedding, vectors);
        }
        if (mode.equals("MAYO_ONLY") || mode.equals("NONE")) {
            verifyNoInteractions(personal);
        }
    }

    private MayoKnowledgeSearchResult referenceChunk() {
        return new MayoKnowledgeSearchResult("chunk", "MAYO", MayoSourceDocument.INTERPRETIVE, "synthetic-v1",
                "MULTI", "Serum Creatinine ALT Glucose Cholesterol", "CLINICAL_INFORMATION",
                1, 1, 1, null, null,
                "Serum creatinine, ALT, glucose, and cholesterol clinical reference information.",
                "synthetic-hash", 0.5);
    }
}
