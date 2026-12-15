package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.chat.AiChatPromptBuilder;
import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.healthdata.GoogleHealthChatRetriever;
import com.repocare.backend.ai.healthdata.GoogleHealthTestStore;
import com.repocare.backend.ai.healthdata.GlucoseChatRetriever;
import com.repocare.backend.ai.healthdata.HealthDataChatService;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.FollowUpIntent;
import com.repocare.backend.ai.retrieval.FollowUpScopeResolver;
import com.repocare.backend.ai.retrieval.HybridRetrievalManager;
import com.repocare.backend.ai.retrieval.ResponseContextPreparationService;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.ai.retrieval.RetrievalMode;
import com.repocare.backend.ai.retrieval.RetrievalRequest;
import com.repocare.backend.ai.retrieval.RetrievalResult;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.aichat.dto.SendChatMessageResponse;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ChatTurnScopeDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.firebase.repository.InMemoryGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.InMemoryGlucoseSourceRepository;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.analytics.AnalyticsPolicy;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Health-data projections, guarded explanations, and privacy across turns in the ordinary chat. */
@ExtendWith(OutputCaptureExtension.class)
class HealthDataChatAnswerTests {

    private static final ZoneId RIYADH = ZoneId.of("Asia/Riyadh");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-15T09:00:00Z"), ZoneOffset.UTC);
    private static final String OWNER = "uid-owner";
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal(OWNER, null, null, true);
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final AiProvider provider = mock(AiProvider.class);
    private final AiChatPromptBuilder builder = spy(new AiChatPromptBuilder(new ObjectMapper()));
    private final GoogleHealthTestStore store = new GoogleHealthTestStore();
    private final List<ChatMessageDocument> messages = new ArrayList<>();

    private AiChatMessageService service(HealthDataChatService healthData) {
        return service(healthData, retrieval);
    }

    private AiChatMessageService service(HealthDataChatService healthData, RetrievalManager manager) {
        return new AiChatMessageService(repository, new ChatSessionCapacityPolicy(),
                new ConversationHistoryService(repository), new ConversationQuestionResolver(), manager, builder,
                new AiChatSafetyPolicy(), provider,
                new ResponseContextPreparationService(mock(PersonalContextRetrievalService.class), new ObjectMapper()),
                provider, healthData);
    }

    private HealthDataChatService googleHealth(boolean enabled) {
        return googleHealth(enabled, false);
    }

    private HealthDataChatService googleHealth(boolean enabled, boolean providerAllowed) {
        return new HealthDataChatService(new GoogleHealthChatRetriever(store.readService(CLOCK), RIYADH), null, enabled,
                false, providerAllowed, CLOCK, RIYADH);
    }

    private ChatSessionDocument session() {
        return new ChatSessionDocument("doc", OWNER, "session", "Chat", Instant.EPOCH, Instant.EPOCH,
                List.copyOf(messages), List.of());
    }

    @BeforeEach
    void setup() {
        when(repository.findByUidAndSessionId(OWNER, "session")).thenAnswer(call -> Optional.of(session()));
        when(repository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            messages.add(call.getArgument(2));
            messages.add(call.getArgument(3));
            return session();
        });
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
        when(retrieval.retrieve(any(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenReturn(new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
        when(retrieval.intentEnabled()).thenReturn(true);
        when(provider.generateText(anyString(), anyString())).thenReturn("Accepted answer");
        // Synthetic Google Health data for the owner (yesterday = 2026-12-14).
        store.daily(OWNER, "steps", LocalDate.of(2026, 12, 14), 10234.0);
        store.daily(OWNER, "steps", LocalDate.of(2026, 12, 13), 7311.0);
        store.sleep(OWNER, Instant.parse("2026-12-13T21:00:00Z"), Instant.parse("2026-12-14T03:30:00Z"),
                Map.of("minutesAsleep", 371.0), Map.of(), List.of());
    }

    private SendChatMessageResponse send(AiChatMessageService service, String question) {
        return send(service, question, null, null);
    }

    private SendChatMessageResponse send(AiChatMessageService service, String question, String type, String id) {
        return service.sendMessage(owner, "session", new SendChatMessageRequest(question, type, id));
    }

    @Test
    void googleHealthQuestionIsAnsweredInJavaWithNoProviderIntentOrRetrievalCall(CapturedOutput output) {
        var response = send(service(googleHealth(true)), "كم مشيت خطوة أمس؟");

        assertThat(response.assistantMessage().content()).contains("**الخطوات — Google Health**", "الخطوات: 10,234 خطوة",
                "2026-12-14", "وليست قراءات سوار RepoCare");
        verifyNoInteractions(provider, retrieval);
        var scope = messages.get(0).scope();
        assertThat(scope.sourceType()).isEqualTo("GOOGLE_HEALTH");
        assertThat(scope.purpose()).isEqualTo(FollowUpScopeResolver.PURPOSE_SOURCE_PROJECTION);
        assertThat(scope.contextId()).isNull();
        // Logs carry enum names only: no question text, values or UID.
        assertThat(output.getAll()).contains("AI chat health data: outcome=ANSWERED domain=GOOGLE_HEALTH metric=STEPS")
                .doesNotContain("10234", "10,234", "كم مشيت", OWNER);
    }

    @Test
    void withTheFlagsOffTheSameQuestionTakesTheExistingRoute() {
        for (var healthData : java.util.Arrays.asList(null, googleHealth(false))) {
            messages.clear();
            org.mockito.Mockito.clearInvocations(provider, retrieval);
            var response = send(service(healthData), "كم مشيت خطوة أمس؟");
            assertThat(response.assistantMessage().content()).startsWith("Accepted answer");
            verify(retrieval).retrieve(any());
            verify(provider).generateText(anyString(), anyString());
            assertThat(messages.get(0).scope().sourceType()).isNotEqualTo("GOOGLE_HEALTH");
        }
        assertThat(store.queriedUids).isEmpty();
    }

    @Test
    void healthFollowUpsStayLocalAndOrdinaryTurnsStillUseTheProvider() {
        var service = service(googleHealth(true));
        assertThat(send(service, "What is LDL cholesterol?").assistantMessage().content()).startsWith("Accepted answer");
        assertThat(send(service, "How many steps did I take yesterday?").assistantMessage().content())
                .contains("10,234");
        assertThat(send(service, "هل هذا طبيعي؟").assistantMessage().content()).contains("10,234", "خطوة");
        assertThat(send(service, "Explain that more simply").assistantMessage().content()).contains("10,234");
        assertThat(send(service, "and the day before yesterday?").assistantMessage().content())
                .startsWith("I can answer for these periods only").doesNotContain("10,234");
        assertThat(send(service, "وآخر أسبوع؟").assistantMessage().content()).contains("17,545", "Google Health");
        assertThat(send(service, "What is HDL cholesterol?").assistantMessage().content()).startsWith("Accepted answer");
        assertThat(send(service, "Explain that more simply").assistantMessage().content()).startsWith("Accepted answer");

        ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
        verify(provider, times(3)).generateText(anyString(), user.capture());
        assertThat(user.getAllValues()).allSatisfy(payload -> assertThat(payload)
                .doesNotContain("10,234", "10234", "steps", "Google Health", "7,311", "17,545"));
        var queries = ArgumentCaptor.forClass(RetrievalRequest.class);
        verify(retrieval, times(3)).retrieve(queries.capture());
        assertThat(queries.getAllValues()).allSatisfy(query -> assertThat(query.question()).doesNotContain("steps", "10,234"));
    }

    @Test
    void turningOffTheFlagsProtectsOlderHealthTurnsAndAllowsAnUnrelatedQuestion() {
        send(service(googleHealth(true)), "كم مشيت خطوة أمس؟");
        org.mockito.Mockito.clearInvocations(provider, retrieval);

        var off = service(null);
        assertThat(send(off, "وآخر أسبوع؟").assistantMessage().content()).contains("لا أستطيع متابعة شرح هذه القراءات");
        verifyNoInteractions(provider, retrieval);
        assertThat(send(off, "What is LDL cholesterol?").assistantMessage().content()).startsWith("Accepted answer");
        verify(provider).generateText(anyString(), anyString());
    }

    @Test
    void storedRestrictedTurnsAreNeverForwardedWhateverWroteThemAndWithTheFeatureAbsent() {
        // A chat as it sits in Firestore after a Google Health and a CGM turn (synthetic values), read by a service
        // with no health-data feature at all: the gate keys off the stored sourceType alone.
        for (String source : List.of("GOOGLE_HEALTH", "CGM_GLUCOSE")) {
            messages.clear();
            org.mockito.Mockito.clearInvocations(provider, retrieval);
            messages.add(new ChatMessageDocument("m1", "USER", "Private prior health question 10234", List.of(),
                    Instant.EPOCH, new ChatTurnScopeDocument("GENERAL", null, List.of(), source, "HEALTH_DATA_ANSWER",
                            false, null, null)));
            messages.add(new ChatMessageDocument("m2", "ASSISTANT", "**Steps — Google Health**\nSteps: 10,234 steps",
                    List.of(), Instant.EPOCH));
            var off = service(null);
            for (String question : List.of("and last week?", "Explain that more simply")) {
                assertThat(send(off, question).assistantMessage().content()).as(source + ": " + question)
                        .contains("can’t continue explaining these readings");
            }
            verifyNoInteractions(provider, retrieval);

            send(off, "What is LDL cholesterol?");
            send(off, "Can you help with it a little?");
            var intent = ArgumentCaptor.forClass(FollowUpIntent.Request.class);
            verify(retrieval).interpretFollowUp(intent.capture());
            assertThat(intent.getValue().previousQuestion()).isEqualTo("What is LDL cholesterol?");
            var prompt = ArgumentCaptor.forClass(String.class);
            verify(provider, times(2)).generateText(anyString(), prompt.capture());
            assertThat(prompt.getAllValues()).allSatisfy(payload -> assertThat(payload)
                    .doesNotContain("Private prior", "10234", "10,234", "Google Health", "and last week?"));
        }
    }

    @Test
    void safetyAnswersStillComeFirstInARestrictedChat() {
        var service = service(googleHealth(true));
        send(service, "How many steps did I take yesterday?");
        String answer = send(service, "I have severe chest pain right now").assistantMessage().content();
        assertThat(answer).contains("emergency");
        assertThat(messages.get(2).scope().safetyResponse()).isEqualTo("EMERGENCY");
        verifyNoInteractions(provider);
    }

    @Test
    void bandLabAndAttachedReportQuestionsKeepTheirRouteWithTheFlagOn() {
        var service = service(googleHealth(true));
        for (String question : List.of("What is my heart rate?", "show my band readings", "What is my glucose?",
                "What is my HbA1c?", "What is a normal resting heart rate?")) {
            messages.clear();
            org.mockito.Mockito.clearInvocations(provider, retrieval);
            assertThat(send(service, question).assistantMessage().content()).as(question)
                    .doesNotContain("Google Health");
            assertThat(messages.get(0).scope().sourceType()).as(question).isNotEqualTo("GOOGLE_HEALTH");
        }
        assertThat(store.queriedUids).isEmpty();
    }

    @Test
    void anotherUsersChatNeverReadsTheOwnersData() {
        var other = new AuthenticatedFirebasePrincipal("uid-other", null, null, true);
        when(repository.findByUidAndSessionId("uid-other", "session")).thenAnswer(call -> Optional.of(
                new ChatSessionDocument("doc2", "uid-other", "session", "Chat", Instant.EPOCH, Instant.EPOCH, List.of(),
                        List.of())));
        String answer = service(googleHealth(true)).sendMessage(other, "session",
                new SendChatMessageRequest("How many steps did I take yesterday?", null, null)).assistantMessage().content();
        assertThat(answer).contains("No Google Health data is stored for this period.").doesNotContain("10,234");
        assertThat(store.queriedUids).containsOnly("uid-other");
    }

    @Test
    void allowedProviderExplainsTheProjectionAndRephrasesWithoutSendingTheEarlierExchange() {
        var service = service(googleHealth(true, true));
        when(provider.generateText(anyString(), anyString())).thenReturn("The count describes the selected day.",
                "The day had 10,234 recorded steps.");

        assertThat(send(service, "How many steps did I take yesterday?").assistantMessage().content())
                .contains("10,234 steps", "The count describes the selected day.");
        assertThat(send(service, "Explain that more simply").assistantMessage().content())
                .contains("10,234 steps", "The day had 10,234 recorded steps.");

        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider, times(2)).generateText(anyString(), prompt.capture());
        assertThat(prompt.getAllValues().get(0)).contains("facts", "10,234 steps", "GOOGLE_HEALTH")
                .doesNotContain(OWNER, "conversationContext");
        assertThat(prompt.getAllValues().get(1)).contains("responseStyle", "Explain that more simply", "10,234 steps")
                .doesNotContain("How many steps did I take yesterday?", "The count describes the selected day.");
        assertThat(messages.get(2).scope().sourceType()).isEqualTo("GOOGLE_HEALTH");
        verifyNoInteractions(retrieval);
    }

    @Test
    void explanationFailureLeavesTheComputedAnswerAndLogsOnlyTheFailureReason(CapturedOutput output) {
        var service = service(googleHealth(true, true));
        when(provider.generateText(anyString(), anyString())).thenThrow(new AiProviderException(
                AiProviderException.Reason.TEMPORARY_FAILURE, "private 10234 detail"));
        assertThat(send(service, "How many steps did I take yesterday?").assistantMessage().content())
                .contains("10,234 steps", "Source: Google Health").doesNotContain("private");
        assertThat(output.getAll()).contains("reason=TEMPORARY_FAILURE").doesNotContain("private 10234 detail", OWNER);
        org.mockito.Mockito.doReturn("").when(provider).generateText(anyString(), anyString());
        assertThat(send(service, "How many steps did I take yesterday?").assistantMessage().content())
                .contains("10,234 steps", "Source: Google Health");
        assertThat(output.getAll()).contains("reason=INVALID_RESPONSE");
        verifyNoInteractions(retrieval);
    }

    @Test
    void unsafeOrUnsupportedExplanationsLeaveTheBackendNumbers() {
        var service = service(googleHealth(true, true));
        when(provider.generateText(anyString(), anyString())).thenReturn("You took ١٠٬٢٣٥ steps.",
                "Your sleep score is good.", "Take 10 units of insulin.");

        assertThat(send(service, "How many steps did I take yesterday?").assistantMessage().content())
                .contains("10,234 steps", "could not be verified").doesNotContain("١٠٬٢٣٥");
        assertThat(send(service, "How was my sleep yesterday?").assistantMessage().content())
                .contains("Google Health").doesNotContain("sleep score is good");
        assertThat(send(service, "How many steps did I take yesterday?").assistantMessage().content())
                .contains("10,234 steps").doesNotContain("Take 10 units");
    }

    @Test
    void emptyProjectionDoesNotCallTheProviderEvenWhenAllowed() {
        var service = service(googleHealth(true, true));
        assertThat(send(service, "How many steps did I take today?").assistantMessage().content())
                .contains("No Google Health data is stored for this period");
        verifyNoInteractions(provider, retrieval);
    }

    @Test
    void changingTopicsEndsTheLocalHealthFollowUpChain() {
        var service = service(googleHealth(true));
        send(service, "How many steps did I take yesterday?");
        send(service, "What is LDL cholesterol?");
        var reads = List.copyOf(store.queriedUids);
        send(service, "and last week?");
        assertThat(store.queriedUids).containsExactlyElementsOf(reads);
        assertThat(messages.get(4).scope().sourceType()).isNotEqualTo("GOOGLE_HEALTH");
    }

    @Test
    void ordinaryQuestionStillEmbedsWithoutTheEarlierHealthExchange() {
        var embedding = mock(EmbeddingProvider.class);
        var vectors = mock(MayoVectorKnowledgeRepository.class);
        var personal = mock(PersonalContextRetrievalService.class);
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("synthetic", 1, new double[] {1}));
        var service = service(googleHealth(true), new HybridRetrievalManager(personal, embedding, vectors));
        send(service, "How many steps did I take yesterday?");
        send(service, "What do these readings mean?");
        verifyNoInteractions(embedding, vectors, provider);

        send(service, "What is cholesterol?");
        var input = ArgumentCaptor.forClass(String.class);
        verify(embedding).embed(input.capture());
        assertThat(input.getValue()).contains("cholesterol").doesNotContain("steps", "10,234", "10234", OWNER);
    }

    @Test
    void arabicSensorClarificationAndLaterPeriodFollowUpUseTheOriginalCgmScope() {
        var service = service(glucose(false));
        assertThat(send(service, "كيف كان السكر عندي آخر أسبوعين؟").assistantMessage().content())
                .contains("هل تقصد", "تحليل");
        assertThat(send(service, "ومن الحساس؟").assistantMessage().content()).contains("135", "Nightscout");
        assertThat(send(service, "وآخر أسبوع؟").assistantMessage().content()).contains("135", "Nightscout", "2026-12-09");
        assertThat(messages.get(0).scope().purpose()).isEqualTo(HealthDataChatService.PURPOSE_GLUCOSE_SOURCE_CLARIFICATION);
        assertThat(messages.get(2).scope().sourceType()).isEqualTo("CGM_GLUCOSE");
        verifyNoInteractions(provider, retrieval);
    }

    @Test
    void cgmUsesTheSameProviderWithOnlyTheMinimizedProjection() {
        var service = service(glucose(true));
        when(provider.generateText(anyString(), anyString())).thenReturn("This describes the available CGM readings.");
        assertThat(send(service, "What was my Nightscout glucose yesterday?").assistantMessage().content())
                .contains("135 mg/dL", "Nightscout", "This describes the available CGM readings.");
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(anyString(), prompt.capture());
        assertThat(prompt.getValue()).contains("CGM_GLUCOSE", "Nightscout", "135 mg/dL", "facts")
                .doesNotContain(OWNER, "conversationContext", "sample");
        verifyNoInteractions(retrieval);
    }

    @Test
    void choosingTheLabUsesTheExistingReportRouteWithoutForwardingThePendingQuestion() {
        var service = service(glucose(false));
        send(service, "What was my glucose last week?");
        var response = send(service, "from the lab");
        var query = ArgumentCaptor.forClass(RetrievalRequest.class);
        verify(retrieval).retrieve(query.capture());
        assertThat(query.getValue().question()).isEqualTo("What is my glucose in my latest lab report?");
        assertThat(response.userMessage().content()).isEqualTo("from the lab");
        assertThat(messages.get(2).scope().sourceType()).isNotEqualTo("CGM_GLUCOSE");
    }

    private HealthDataChatService glucose(boolean providerAllowed) {
        var records = new InMemoryGlucoseRecordRepository();
        var sources = new InMemoryGlucoseSourceRepository();
        var ingestion = new GlucoseIngestionService(new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
                new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, CLOCK);
        ingestion.ingestReadings(OWNER, GlucoseFixtures.NIGHTSCOUT,
                List.of(GlucoseFixtures.reading("sample", Instant.parse("2026-12-14T12:00:00Z"), 135.0)), null);
        var analytics = new GlucoseAnalyticsService(records, sources, AnalyticsPolicy.DEFAULT, CLOCK);
        return new HealthDataChatService(null, new GlucoseChatRetriever(analytics, RIYADH), false, true,
                providerAllowed, CLOCK, RIYADH);
    }
}
