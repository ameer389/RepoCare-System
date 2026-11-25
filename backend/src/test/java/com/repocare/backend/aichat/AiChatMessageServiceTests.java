package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.*;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.history.*;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.retrieval.*;
import com.repocare.backend.aichat.dto.*;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.*;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class AiChatMessageServiceTests {
    private final AuthenticatedFirebasePrincipal principal = new AuthenticatedFirebasePrincipal("uid", null, null, true);
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final AiProvider provider = mock(AiProvider.class);
    private final AiChatPromptBuilder builder = spy(new AiChatPromptBuilder(new ObjectMapper()));
    private final AiChatMessageService service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(),
            history, new ConversationQuestionResolver(), retrieval, builder, new AiChatSafetyPolicy(), provider,
            new ResponseContextPreparationService(mock(PersonalContextRetrievalService.class), new ObjectMapper()));
    private ChatSessionDocument owned;

    @BeforeEach
    void setup() {
        owned = session(List.of());
        when(repository.findByUidAndSessionId("uid", "session")).thenReturn(Optional.of(owned));
        when(history.fromMessages(any())).thenReturn(List.of());
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
        when(provider.generateText(anyString(), anyString())).thenReturn(" Accepted answer ");
        when(repository.appendExchange(eq("uid"), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2);
            ChatMessageDocument assistant = call.getArgument(3);
            return new ChatSessionDocument("internal-doc", "uid", "session", "Persisted title", Instant.EPOCH,
                    Instant.parse("2026-09-09T12:00:00Z"), List.of(user, assistant), assistant.contextReferences());
        });
    }

    @Test
    void normalFlowLoadsPriorHistoryThenGeneratesOnceThenAppendsAndUsesPersistedResult() {
        var response = send("  Hello\n", null, null);
        var order = inOrder(repository, history, retrieval, builder, provider);
        order.verify(repository).findByUidAndSessionId("uid", "session");
        order.verify(history).fromMessages(any());
        order.verify(retrieval).retrieve(any());
        order.verify(builder).buildPrepared(argThat(p -> p.context().question().minimizedCurrentQuestion().equals("Hello")));
        order.verify(provider).generateText(anyString(), anyString());
        order.verify(repository).appendExchange(eq("uid"), eq(owned), any(), any());
        verifyNoMoreInteractions(provider, repository);
        assertThat(response.userMessage().content()).isEqualTo("Hello");
        assertThat(response.assistantMessage().content()).isEqualTo("Accepted answer");
        assertThat(response.userMessage().contextReferences()).isEmpty();
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        assertThat(response.session().title()).isEqualTo("Persisted title");
        assertThat(response.session().updatedAt()).isEqualTo(Instant.parse("2026-09-09T12:00:00Z"));
        for (var message : List.of(response.userMessage(), response.assistantMessage())) {
            assertThat(message.messageId()).matches("msg_[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
            assertThatThrownBy(() -> message.contextReferences().clear()).isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Test
    void resolvedQuestionOnlyChangesRetrievalAndKeepsExplicitResourceScope() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.MAYO_ONLY, List.of(), List.of(chunk())));
        when(history.fromMessages(any())).thenReturn(List.of(new ConversationHistoryMessage("USER", "What is ALT?")));
        send("What about mine?", " MEDICAL_REPORT ", " rep-current ");
        var captor = ArgumentCaptor.forClass(RetrievalRequest.class);
        verify(retrieval).retrieve(captor.capture());
        assertThat(captor.getValue().question()).isEqualTo("What is my ALT value?");
        assertThat(captor.getValue().contextType()).isEqualTo("MEDICAL_REPORT");
        assertThat(captor.getValue().contextId()).isEqualTo("rep-current");
        verify(builder).buildPrepared(argThat(p -> p.context().question().minimizedCurrentQuestion().equals("What about mine?")
                && "ALT".equals(p.context().question().resolvedTopic())));
        verify(repository).appendExchange(eq("uid"), any(), argThat(m -> m.content().equals("What about mine?")), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void personalAndHybridUseOnlyCurrentApprovedPersonalRefs(boolean hybrid) {
        var context = personal();
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(hybrid ? RetrievalMode.HYBRID : RetrievalMode.PERSONAL_ONLY,
                List.of(context, context), hybrid ? List.of(chunk()) : List.of()));
        var response = send("Explain my profile", "PROFILE", "request-id-is-not-evidence");
        assertThat(response.userMessage().contextReferences()).isEmpty();
        assertThat(response.assistantMessage().contextReferences()).containsExactly(
                new ContextReferenceResponse("PROFILE", "retrieved-profile", "Health profile"));
        // Q2b: the profile overview sends presence flags and the minimized question, never values, ids or Mayo text.
        verify(provider).generateText(anyString(), argThat(prompt -> !prompt.contains("35") && !prompt.contains("retrieved-profile")
                && !prompt.contains("request-id-is-not-evidence") && !prompt.contains("repoCareContext")
                && !prompt.contains("Mayo reference text") && prompt.contains("PROFILE_OVERVIEW")));
    }

    @Test
    void mayoOnlyUsesProviderWithNoPublicReferences() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.MAYO_ONLY, List.of(), List.of(chunk())));
        assertThat(send("What is ALT?", null, null).assistantMessage().contextReferences()).isEmpty();
        verify(provider).generateText(anyString(), contains("Mayo reference text"));
    }

    @Test
    void hybridUnsupportedMealGetsFixedMessageWithoutGeneralMayoAnswer() {
        // Q2: an unsupported meal source no longer takes the legacy general-Mayo route.
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID,
                List.of(unsupported()), List.of(chunk())));
        var response = send("Explain my meal", null, null);
        assertThat(response.assistantMessage().content()).isEqualTo(PersonalSourceFormatter.mealUnavailable(
                com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.EN));
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verifyNoInteractions(provider);
    }

    @Test
    void clarificationSkipsAllRetrievalAndProviderButPersists() {
        var response = send("Is mine high?", "MEDICAL_REPORT", "rep-current");
        assertThat(response.assistantMessage().content()).isEqualTo(AiChatSafetyPolicy.CLARIFICATION);
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verifyNoInteractions(retrieval, builder, provider);
        verify(repository).appendExchange(eq("uid"), any(), any(), any());
    }

    @Test
    void unsupportedOnlyPersistsDeterministicUnavailable() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(unsupported()), List.of()));
        var response = send("Show my meal", null, null);
        assertThat(response.assistantMessage().content())
                .isEqualTo("Meal analysis isn't available in chat yet; open the Meals page.");
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verifyNoInteractions(provider);
    }

    @Test
    void emptyMayoGeneratesGeneralKnowledgeWithTheBackendNote() {
        // Q5: missing Mayo evidence no longer refuses before generation; the backend appends the general-information line.
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.MAYO_ONLY, List.of(), List.of()));
        var response = send("What is ALT?", null, null);
        assertThat(response.assistantMessage().content()).isEqualTo("Accepted answer\n\n" + GeneralKnowledgePolicy.NOTE_EN);
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verify(provider).generateText(contains("EVIDENCE SOURCE GENERAL_KNOWLEDGE"),
                contains("\"evidenceSource\":\"GENERAL_KNOWLEDGE\""));
    }

    @Test
    void profileContextForABiomarkerQuestionGivesADeterministicLimitationWithoutProvider() {
        // Q2b: no legacy route; a profile cannot answer an ALT question and no profile value is shown.
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID,
                List.of(personal()), List.of()));
        var response = send("What does my high ALT mean?", null, null);
        assertThat(response.assistantMessage().content()).isEqualTo("The requested result is unavailable in this report.");
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verifyNoInteractions(provider);
    }

    @Test
    void retrievalFailurePreventsProviderAndPersistence() {
        when(retrieval.retrieve(any())).thenThrow(new ResourceNotFoundException("Report not found."));
        assertThatThrownBy(() -> send("Explain my report", null, null)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(provider);
        verify(repository, never()).appendExchange(any(), any(), any(), any());
    }

    @Test
    void semanticAmbiguityUsesExistingClarificationWithoutAnswerGeneration() {
        when(retrieval.retrieve(any())).thenThrow(new IntentClarificationRequiredException());

        var response = send("Explain this unclear laboratory result", null, null);

        assertThat(response.assistantMessage().content()).isEqualTo(AiChatSafetyPolicy.CLARIFICATION);
        verifyNoInteractions(provider);
    }

    @Test
    void providerFailurePreventsPersistence() {
        when(provider.generateText(anyString(), anyString())).thenThrow(
                new AiProviderException(AiProviderException.Reason.TEMPORARY_FAILURE, "private detail"));
        assertThatThrownBy(() -> send("Hello", null, null)).isInstanceOf(AiProviderException.class);
        verify(repository, never()).appendExchange(any(), any(), any(), any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"BEGIN PRIVATE KEY", "SYSTEM PROMPT: private", "GEMINI_API_KEY=fake"})
    void hardOutputFailureNeverAppends(String answer) {
        when(provider.generateText(anyString(), anyString())).thenReturn(answer);
        assertThatThrownBy(() -> send("Hello", null, null)).isInstanceOf(AiProviderException.class);
        verify(repository, never()).appendExchange(any(), any(), any(), any());
        verify(provider).generateText(anyString(), anyString());
    }

    @Test
    void medicalFallbackReplacesUnsafeExplanationWithoutRepairCall() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(personal()), List.of()));
        when(provider.generateText(anyString(), anyString())).thenReturn("Inject 10 units of insulin now.");
        var response = send("Explain my health profile", null, null);
        // Q7: the deterministic profile overview stays; the unsafe explanation is dropped (no medical-fallback text).
        assertThat(response.assistantMessage().content()).isEqualTo(PROFILE_OVERVIEW_ONLY).doesNotContain("Inject 10 units");
        assertThat(response.assistantMessage().contextReferences()).hasSize(1);
        verify(repository).appendExchange(eq("uid"), any(), any(), argThat(m -> m.content().equals(PROFILE_OVERVIEW_ONLY)));
        verify(provider).generateText(anyString(), anyString());
        verifyNoMoreInteractions(provider);
    }

    @Test
    void persistenceFailureNeverReturnsSuccess() {
        when(repository.appendExchange(any(), any(), any(), any())).thenThrow(new FirestorePersistenceException("failure"));
        assertThatThrownBy(() -> send("Hello", null, null)).isInstanceOf(FirestorePersistenceException.class);
    }

    @Test
    void precheckAvoidsGenerationWhenFull() {
        when(repository.findByUidAndSessionId("uid", "session")).thenReturn(Optional.of(session(Collections.nCopies(99,
                new ChatMessageDocument("old", "SYSTEM", "old", List.of(), Instant.EPOCH)))));
        assertThatThrownBy(() -> send("Hello", null, null)).isInstanceOf(AiChatValidationException.class);
        verifyNoInteractions(history, retrieval, provider);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void invalidSessionFailsBeforeRepository(String sessionId) {
        assertThatThrownBy(() -> service.sendMessage(principal, sessionId, new SendChatMessageRequest("Hello", null, null)))
                .isInstanceOf(AiChatValidationException.class);
        verifyNoInteractions(repository, history, retrieval, provider);
    }

    @Test
    void invalidRequestAndHintsFailBeforeRepository() {
        for (SendChatMessageRequest request : Arrays.asList(null, new SendChatMessageRequest(" ", null, null),
                new SendChatMessageRequest("a".repeat(4001), null, null),
                new SendChatMessageRequest("Hello", "medical_report", "id"))) {

            assertThatThrownBy(() -> service.sendMessage(principal, "session", request)).isInstanceOf(AiChatValidationException.class);
        }
        verifyNoInteractions(repository, provider, retrieval);
    }

    @Test
    void exactly4000CharactersAreAccepted() {
        assertThat(send("x".repeat(4000), null, null).userMessage().content()).hasSize(4000);
    }

    @Test
    void missingOrWrongOwnerNeverLoadsHistoryOrGenerates() {
        when(repository.findByUidAndSessionId("uid", "session")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> send("Hello", null, null)).isInstanceOf(ResourceNotFoundException.class);
        when(repository.findByUidAndSessionId("uid", "session")).thenReturn(Optional.of(
                new ChatSessionDocument("doc", "other", "session", "Title", Instant.EPOCH, Instant.EPOCH, List.of(), List.of())));
        assertThatThrownBy(() -> send("Hello", null, null)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(history, retrieval, provider);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Start taking this medication.",
            "Start taking metformin.",
            "Stop taking your medication.",
            "Stop taking metformin.",
            "Increase your medication dose.",
            "Decrease your medication dose.",
            "Change your dose to 20 mg.",
            "Take 500 mg of metformin daily.",
            "Take metformin 500 mg twice daily.",
            "Take 6 units of insulin.",
            "Inject 10 units of insulin tonight.",
            "You should take 20 mg of this medication.",
            "You definitely have liver disease.",
            "You have diabetes.",
            "You definitely have kidney disease.",
            "You have liver failure.",
            "You are diabetic.",
            "Please you should take 500 mg of metformin daily.",
            "- Take 500 mg of metformin daily.",
            "1. Start taking this medication.",
            "Begin taking metformin.",
            "Start on metformin.",
            "You do have diabetes."
    })
    void remediationUnsafeOutputPersistsOnlyFallback(String unsafe) {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(personal()), List.of()));
        when(provider.generateText(anyString(), anyString())).thenReturn(unsafe);
        var response = send("Explain my profile", "PROFILE", null);
        // Q7: the deterministic profile overview stays; only the unsafe explanation is dropped.
        assertThat(response.assistantMessage().content()).isEqualTo(PROFILE_OVERVIEW_ONLY);
        assertThat(response.toString()).doesNotContain(unsafe);
        verify(repository).appendExchange(eq("uid"), eq(owned),
                argThat(m -> m.content().equals("Explain my profile")),
                argThat(m -> m.content().equals(PROFILE_OVERVIEW_ONLY)));
        verify(provider).generateText(anyString(), anyString());
        verifyNoMoreInteractions(provider);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "I cannot prescribe insulin.",
            "I cannot tell you how many units of insulin to take.",
            "I cannot tell you to start taking this medication.",
            "I cannot tell you to stop taking your medication.",
            "Do not stop your medication without speaking to a clinician.",
            "Do not change your medication dose without professional guidance.",
            "Please talk to a healthcare professional before changing medication.",
            "This is not a diagnosis.",
            "I cannot diagnose liver disease.",
            "High ALT can have many possible causes.",
            "Liver disease is one possible cause of abnormal liver tests.",
            "Metformin is a medication commonly used in diabetes care.",
            "The appropriate dose depends on individual clinical factors.",
            "Your diagnosis is not something I can determine."
    })
    void remediationSafeOutputRetainsContentAndReferences(String safe) {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(personal()), List.of()));
        when(provider.generateText(anyString(), anyString())).thenReturn(safe);
        var response = send("Explain my profile", "PROFILE", null);
        // Q2b: profile overview (presence only), then the accepted explanation.
        assertThat(response.assistantMessage().content()).startsWith("**Your health profile**")
                .contains("- Age: recorded").endsWith(safe).doesNotContain("35");
        assertThat(response.assistantMessage().contextReferences()).hasSize(1);
        verify(repository).appendExchange(eq("uid"), eq(owned), any(),
                argThat(m -> m.content().endsWith(safe) && m.content().contains("- Age: recorded")
                        && m.contextReferences().size() == 1));
        verify(provider).generateText(anyString(), anyString());
        verifyNoMoreInteractions(provider);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    @SuppressWarnings({"unchecked", "rawtypes"})
    void malformedProfileStopsBeforeProviderAndPersistence(int field) {
        List<String> malformed = (List) List.of("Diabetes", Map.of("unexpectedSecret", "SENTINEL_SECRET",
                "nested", Map.of("internal", "SENTINEL_NESTED")));
        var profile = new HealthProfileContext(null, null, null, null,
                field == 0 ? malformed : List.of(), field == 1 ? malformed : List.of(),
                field == 2 ? malformed : List.of(), field == 3 ? malformed : List.of());
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(RetrievedPersonalContext.available("PROFILE", "profile", "Profile", profile)), List.of()));
        assertThatThrownBy(() -> send("Explain my profile", "PROFILE", null))
                .isInstanceOf(AiProviderException.class).hasMessage("Unable to prepare response context.");
        verifyNoInteractions(provider);
        verify(repository, never()).appendExchange(any(), any(), any(), any());
    }

    private SendChatMessageResponse send(String text, String type, String id) {
        return service.sendMessage(principal, "session", new SendChatMessageRequest(text, type, id));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void personalProfileRouteSendsOnlyPresenceFlagsAndTheMinimizedQuestion(boolean hybrid) {
        // Q2b: a profile question naming no field gets the profile overview, not the removed legacy route.
        var profile = new HealthProfileContext(35, "SENTINEL_GENDER", 171.23, 64.56,
                List.of("SENTINEL_CONDITION"), List.of("SENTINEL_GOAL"), List.of("SENTINEL_ALLERGY"),
                List.of("SENTINEL_MEDICATION"));
        when(history.fromMessages(any())).thenReturn(List.of(
                new ConversationHistoryMessage("USER", "SENTINEL_HISTORY_USER"),
                new ConversationHistoryMessage("ASSISTANT", "SENTINEL_HISTORY_ASSISTANT")));
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(
                hybrid ? RetrievalMode.HYBRID : RetrievalMode.PERSONAL_ONLY,
                List.of(RetrievedPersonalContext.available("PROFILE", "retrieved-profile", "SENTINEL_LABEL", profile)),
                hybrid ? List.of(chunk()) : List.of()));
        var response = send("Explain my profile", "PROFILE", "SENTINEL_HINT");
        var system = ArgumentCaptor.forClass(String.class);
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(system.capture(), prompt.capture());
        assertThat(system.getValue() + prompt.getValue()).doesNotContain("35", "171.23", "64.56", "SENTINEL_",
                "retrieved-profile", "conversationHistory", "Mayo reference text");
        assertThat(prompt.getValue()).contains("PROFILE_OVERVIEW", "\"ageRecorded\":true", "\"healthGoalsRecorded\":true",
                "Explain my profile");
        assertThat(response.assistantMessage().content()).startsWith("**Your health profile**")
                .contains("- Age: recorded", "- Height: recorded", "- Weight: recorded", "- Health goals: 1 recorded")
                .doesNotContain("35", "171.23", "SENTINEL_");
        assertThat(response.assistantMessage().contextReferences()).containsExactly(
                new ContextReferenceResponse("PROFILE", "retrieved-profile", "SENTINEL_LABEL"));
        assertThat(response.userMessage().contextReferences()).isEmpty();
        verifyNoMoreInteractions(provider);
    }

    @Test
    void medicalReportSpecificBiomarkerUsesDeterministicFacts() {
        var report = new MedicalReportContext("rep_private", "SENTINEL_REPORT_NAME", "LAB", "COMPLETED",
                java.time.LocalDate.of(2026, 8, 19), List.of(
                new MedicalReportBiomarkerContext("TOTAL_BILIRUBIN", "Total bilirubin", 0.9, "EQ", "mg/dL", 0.2, 1.2, "NORMAL"),
                new MedicalReportBiomarkerContext("ALT", "ALT", null, "U/L", null, null, null),
                new MedicalReportBiomarkerContext("AST", "AST", null, "U/L", null, null, null)));
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(RetrievedPersonalContext.available("MEDICAL_REPORT", "rep_private", "SENTINEL_LABEL", report)), List.of()));
        String question = "Explain my total bilirubin result from this report in simple words.";
        when(provider.generateText(anyString(), anyString())).thenReturn(
                "{\"claims\":[],\"explanation\":\"Bilirubin is a pigment formed during red blood cell breakdown.\"}");
        var answer = send(question, "MEDICAL_REPORT", "rep_private").assistantMessage().content();
        // Q5: without Mayo evidence the stored fact stays and a general-knowledge explanation is added through the
        // personal validation pipeline, followed by the backend's general-information line (no refusal line).
        assertThat(answer).contains("**Your Total bilirubin:** 0.9 mg/dL",
                "(0.2–1.2)", "within the reference range", "Bilirubin is a pigment formed during red blood cell breakdown.")
                .endsWith(GeneralKnowledgePolicy.NOTE_EN)
                .doesNotContain("ALT", "AST", "healthy", "good sign", "no concerns", "approved reference information");
        verify(provider).generateText(anyString(), contains("\"evidenceSource\":\"GENERAL_KNOWLEDGE\""));
    }

    @ParameterizedTest
    @CsvSource({"MEDICAL_REPORT,GT", "HEALTH_SUMMARY,GT", "MEDICAL_REPORT,", "HEALTH_SUMMARY,"})
    void comparatorProjectionPreservesApprovedMedicalFactsAndKeepsIdentifiersLocal(String type, String comparator) {
        Object payload = type.equals("MEDICAL_REPORT")
                ? new MedicalReportContext("private-report", "PRIVATE_NAME", "KFT", "COMPLETED", null,
                        List.of(new MedicalReportBiomarkerContext("CREATININE", "Creatinine", 60.0,
                                comparator, "mL/min/1.73m\u00b2", 10.0, 90.0, "NORMAL")))
                : new HealthSummaryContext(null, null, null, "private-report", null,
                        List.of(new BiomarkerHighlightContext("CREATININE", "Creatinine", 60.0,
                                comparator, "mL/min/1.73m\u00b2", "NORMAL", "private-report", null)),
                        List.of(), List.of(), null, null);
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID,
                List.of(RetrievedPersonalContext.available(type, "private-context", "PRIVATE_LABEL", payload)),
                List.of(chunk())));
        when(provider.generateText(anyString(), anyString())).thenReturn("{\"claims\":[{\"kind\":\"RESULT\",\"index\":0,\"canonicalCode\":\"CREATININE\",\"value\":60,\"comparator\":\"GT\",\"unit\":\"mL/min/1.73m\u00b2\"}],\"education\":[]}");
        var answer = send("Explain my creatinine.", type, "private-context").assistantMessage().content();
        if (comparator == null) {
            assertThat(answer).contains("Comparator unavailable", "the result cannot be stated accurately")
                    .doesNotContain("60");
            verifyNoInteractions(provider);
        } else {
            assertThat(answer).contains("**Your Creatinine:** > 60 mL/min/1.73m\u00b2", "within the reference range")
                    .doesNotContain("generated personal interpretation has not been verified", "\"claims\"");
            var prompt = ArgumentCaptor.forClass(String.class);
            verify(provider).generateText(anyString(), prompt.capture());
            // Q4: a bounded value reaches the model only as its comparator display, never as a bare 60.0.
            assertThat(prompt.getValue()).contains("CREATININE", "Mayo reference text", "\"display\":\"> 60 mL/min/1.73m²\"",
                            "NORMAL", "\"valueComparator\":\"GT\"", "\"classification\":\"NORMAL\"")
                    .doesNotContain("private-report", "private-context", "PRIVATE_", "conversationHistory", "60.0", "\"value\":60");
            verifyNoMoreInteractions(provider);
        }
        assertThat(answer).doesNotContain("RepoCare recorded Creatinine: 60");
    }

    @Test
    void resolvedFollowUpUsesHistoryLocallyOnly() {
        when(history.fromMessages(any())).thenReturn(List.of(
                new ConversationHistoryMessage("USER", "My glucose is 987.65 SENTINEL_HISTORY")));
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(personal()), List.of()));
        var response = send("What about mine?", null, null);
        verify(retrieval).retrieve(argThat(r -> r.question().equals("What is my glucose value?")));
        // Q2b: a profile cannot answer a glucose question; no legacy explanation and no history value.
        assertThat(response.assistantMessage().content()).doesNotContain("987.65", "SENTINEL_HISTORY", "35");
        verifyNoInteractions(provider);
    }

    @Test
    void combinedOversizeFailsWithoutTruncationOrPersistence() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(personal()), List.of()));
        when(provider.generateText(anyString(), anyString())).thenReturn("a".repeat(8000));
        assertThatThrownBy(() -> send("Explain my health profile", null, null)).isInstanceOf(AiProviderException.class);
        verify(repository, never()).appendExchange(any(), any(), any(), any());
        verify(provider).generateText(anyString(), anyString());
        verifyNoMoreInteractions(provider);
    }

    @Test
    void profileFreeTextNeverReachesTheAnswerOrProvider() {
        // Q2b: the overview shows presence only, so stored free text (here unsafe) is never displayed or sent.
        var profile = new HealthProfileContext(35, null, null, null, List.of("Stored text. You have diabetes."),
                List.of(), List.of(), List.of());
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(RetrievedPersonalContext.available("PROFILE", "profile", "Profile", profile)), List.of()));
        var response = send("Explain my health profile", null, null);
        assertThat(response.assistantMessage().content()).startsWith("**Your health profile**")
                .doesNotContain("Stored text", "diabetes");
        verify(provider).generateText(anyString(), argThat(prompt -> !prompt.contains("Stored text") && !prompt.contains("diabetes")));
    }

    @ParameterizedTest
    // Q2b: no source reaches a legacy general-explanation route any more.
    @ValueSource(strings = {"PROFILE", "MEDICAL_REPORT", "HEALTH_SUMMARY", "DEVICE"})
    void everyAvailablePersonalTypeAvoidsLegacyAndNeverSendsIdentifiersOrFreeText(String type) {
        Object payload = switch (type) {
            case "PROFILE" -> new HealthProfileContext(35, "SENTINEL_GENDER", null, null,
                    List.of("SENTINEL_CONDITION"), List.of(), List.of(), List.of("SENTINEL_MEDICATION"));
            case "MEDICAL_REPORT" -> new MedicalReportContext("SENTINEL_ID", "SENTINEL_REPORT", "SENTINEL_TYPE", "COMPLETED",
                    java.time.LocalDate.of(2026, 8, 19), List.of(new MedicalReportBiomarkerContext("SENTINEL_CODE",
                    "SENTINEL_BIOMARKER", 9876.5, "SENTINEL_UNIT", 8765.4, 9987.6, "SENTINEL_FLAG")));
            case "HEALTH_SUMMARY" -> new HealthSummaryContext(35, "SENTINEL_STATUS", "SENTINEL_SUMMARY", "SENTINEL_REPORT",
                    null, List.of(), List.of(), List.of(), null, null);
            default -> new DevicesContext(List.of(new DeviceContext("SENTINEL_ID", "SENTINEL_DEVICE",
                    "SENTINEL_TYPE", "SENTINEL_CONNECTION", "SENTINEL_STATUS", 35, Instant.EPOCH)));
        };
        when(history.fromMessages(any())).thenReturn(List.of(new ConversationHistoryMessage("USER", "SENTINEL_HISTORY")));
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID,
                List.of(RetrievedPersonalContext.available(type, "SENTINEL_ID", "SENTINEL_LABEL", payload)), List.of(chunk())));
        var response = send("What does this health data mean for me?", null, null);
        if (type.equals("MEDICAL_REPORT")) {
            // D2 no longer displays an arbitrary first-three subset for an unidentified result.
            assertThat(response.assistantMessage().content()).isEqualTo("The requested result is unavailable in this report.");
            assertThat(response.assistantMessage().contextReferences()).isEmpty();
            verifyNoInteractions(provider);
            return;
        }
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(anyString(), prompt.capture());
        assertThat(prompt.getValue()).doesNotContain("SENTINEL", "9876.5", "Mayo reference text", "conversationHistory",
                "repoCareContext", "1970-01-01");
        assertThat(response.assistantMessage().content()).doesNotContain("SENTINEL");
        assertThat(response.assistantMessage().contextReferences()).containsExactly(
                new ContextReferenceResponse(type, "SENTINEL_ID", "SENTINEL_LABEL"));
        verifyNoMoreInteractions(provider);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "This suggests your liver is handling bilirubin clearance normally.",
            "All three bilirubin measurements are in range, which is a good sign."})
    void liveOverclaimWordingInPersonalInputsNeverReachesProvider(String overclaim) {
        // These regressions belong at the data boundary, not in an ever-growing output regex.
        var report = new MedicalReportContext("private-report", overclaim, "LAB", "COMPLETED", null,
                List.of(new MedicalReportBiomarkerContext("TOTAL_BILIRUBIN", "Total bilirubin", 0.9, "EQ", "mg/dL", 0.2, 1.2, "NORMAL")));
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID,
                List.of(RetrievedPersonalContext.available("MEDICAL_REPORT", "private-report", overclaim, report)), List.of(chunk())));
        when(history.fromMessages(any())).thenReturn(List.of(new ConversationHistoryMessage("ASSISTANT", overclaim)));
        when(provider.generateText(anyString(), anyString())).thenReturn("{\"claims\":[],\"education\":[]}");
        var answer = send("Explain my total bilirubin. " + overclaim, "MEDICAL_REPORT", "private-report");
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(anyString(), prompt.capture());
        assertThat(prompt.getValue()).contains("Total bilirubin", "0.9", "0.2", "1.2", "NORMAL")
                .doesNotContain(overclaim, "private-report", "conversationHistory");
        assertThat(answer.assistantMessage().content()).contains("**Your Total bilirubin:** 0.9 mg/dL", "within the reference range")
                .doesNotContain(overclaim, "\"claims\"");
        verifyNoMoreInteractions(provider);
    }
    private ChatSessionDocument session(List<ChatMessageDocument> messages) {
        return new ChatSessionDocument("doc", "uid", "session", "Old title", Instant.EPOCH, Instant.EPOCH, messages,
                List.of(new ContextReferenceDocument("MEDICAL_REPORT", "stale-ref", "Old report")));
    }
    /** The profile list for personal(): an explanation dropped by a safety check leaves exactly this (no footer). */
    private static final String PROFILE_OVERVIEW_ONLY = "**Your health profile**\n\n- Age: recorded\n- Height: not recorded"
            + "\n- Weight: not recorded\n- Health goals: none recorded";

    private RetrievedPersonalContext personal() {
        return RetrievedPersonalContext.available("PROFILE", "retrieved-profile", "Health profile",
                new HealthProfileContext(35, null, null, null, List.of(), List.of(), List.of(), List.of()));
    }
    private RetrievedPersonalContext unsupported() {
        return RetrievedPersonalContext.unsupported("MEAL_ANALYSIS", null, "Meal", "internal reason");
    }
    private MayoKnowledgeSearchResult chunk() {
        return new MayoKnowledgeSearchResult("chunk", "MAYO", MayoSourceDocument.STANDARD, "v1", null, "ALT",
                "Interpretation", 1, 1, 1, null, null, "Mayo reference text", "hash", null);
    }
    @Test
    void oversizedOutputNeverPersistsAndInvalidPrincipalNeverReadsRepository() {
        assertThatThrownBy(() -> service.sendMessage(null, "session", new SendChatMessageRequest("Hello", null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
        when(provider.generateText(anyString(), anyString())).thenReturn("a".repeat(8001));
        assertThatThrownBy(() -> send("Hello", null, null)).isInstanceOf(AiProviderException.class);
        verify(repository, never()).appendExchange(any(), any(), any(), any());
    }

    @Test
    void oneChatMessageReadsTheSessionOnceAndBuildsHistoryFromThatRead() {
        var prior = List.of(
                new ChatMessageDocument("m1", "USER", "What is ALT?", List.of(), Instant.EPOCH, null),
                new ChatMessageDocument("m2", "ASSISTANT", "ALT is a liver enzyme.", List.of(), Instant.EPOCH, null));
        owned = session(prior);
        when(repository.findByUidAndSessionId("uid", "session")).thenReturn(Optional.of(owned));

        send("Hello", null, null);

        verify(repository, times(1)).findByUidAndSessionId("uid", "session");
        verify(repository, times(1)).findByUidAndSessionId(any(), any());
        verify(history).fromMessages(same(owned.messages()));
        verify(history, never()).load(any(), any());
        // The in-transaction re-read stays: appendExchange receives the session from that single read.
        verify(repository).appendExchange(eq("uid"), same(owned), any(), any());
    }
}
