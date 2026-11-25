package com.repocare.backend.ai.chat;

import static com.repocare.backend.ai.chat.PreparedPersonalEnvelopeBudgetTests.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.repocare.backend.ai.*;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import com.repocare.backend.ai.retrieval.*;
import com.repocare.backend.aichat.*;
import com.repocare.backend.aichat.dto.*;
import com.repocare.backend.firebase.document.*;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.mockito.ArgumentCaptor;

class PreparedPersonalEnvelopeServiceTests {
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final ResponseContextPreparationService preparation = mock(ResponseContextPreparationService.class);
    private final AiProvider provider = mock(AiProvider.class), fullReportProvider = mock(AiProvider.class);
    private final AiChatSafetyPolicy safety = spy(new AiChatSafetyPolicy());
    private final AiChatPromptBuilder builder = new AiChatPromptBuilder(MAPPER);
    private final PreparedAnswerFormatter formatter = new PreparedAnswerFormatter();
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("private-owner", null, null, true);
    private final ContextReferenceDocument reference = new ContextReferenceDocument("MEDICAL_REPORT", "private-report", "Report");
    private final AiChatMessageService service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(), history,
            new ConversationQuestionResolver(), retrieval, builder, safety, provider, preparation, fullReportProvider);

    @BeforeEach
    void setup() {
        var session = new ChatSessionDocument("private-document", owner.uid(), "session", "Chat", Instant.EPOCH,
                Instant.EPOCH, List.of(), List.of());
        when(repository.findByUidAndSessionId(owner.uid(), "session")).thenReturn(Optional.of(session));
        when(history.fromMessages(any())).thenReturn(List.of());
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
        when(repository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("private-document", owner.uid(), "session", "Chat", Instant.EPOCH,
                    Instant.EPOCH, List.of(user, assistant), assistant.contextReferences());
        });
    }

    @ParameterizedTest
    @EnumSource(AnswerLanguage.class)
    void largePersonalJsonPassesAllStagesAndPersistsOnlyTheCompleteDisplayedAnswer(AnswerLanguage language) {
        var c = context(language); prepare(c);
        String explanation = explanation(language), raw = pad(envelope(claims(c), explanation).toString(), 12000);
        when(fullReportProvider.generateText(any(), any())).thenReturn(raw);
        var answer = send().assistantMessage();
        String expected = formatter.validatedPersonalAnswer(c, List.of(), explanation);
        assertThat(answer.content()).isEqualTo(expected).hasSizeLessThan(8000);
        assertThat(answer.contextReferences()).hasSize(1);
        assertPersisted(expected);
        verify(safety).validatePreparedPersonalEnvelope(raw);
        verify(safety).validateGeneratedResponse(explanation);
        verify(safety).validateGeneratedResponse(expected);
        var system = ArgumentCaptor.forClass(String.class); var user = ArgumentCaptor.forClass(String.class);
        verify(fullReportProvider).generateText(system.capture(), user.capture());
        assertThat(system.getValue()).contains("PERSONAL OUTPUT CONTRACT");
        assertThat(user.getValue()).doesNotContain("private-owner", "private-report", "private-document");
        verifyNoMoreInteractions(fullReportProvider); verifyNoInteractions(provider);
    }

    @Test
    void invalidClaimInLargeEnvelopeUsesUnchangedNumericFallbackAndReferences() {
        var c = context(AnswerLanguage.EN); prepare(c);
        var list = claims(c); ((com.fasterxml.jackson.databind.node.ObjectNode) list.get(0)).put("value", 999);
        when(fullReportProvider.generateText(any(), any())).thenReturn(pad(envelope(list, "Safe education.").toString(), 12000));
        var answer = send().assistantMessage();
        // Q9: the knowledge-base explanation replaces "could not be verified"; the results and references stay.
        assertThat(answer.content()).isEqualTo(formatter.knowledgeBaseAnswer(c)).doesNotContain("999", "Safe education.",
                "could not be verified");
        assertThat(answer.contextReferences()).hasSize(1);
        assertPersisted(answer.content()); onceOnly();
    }

    @ParameterizedTest
    @ValueSource(strings = {"NONE", "STRUCTURED_CLAIM", "SCHEMA", "JSON_PARSE"})
    void syntheticSixteenResultMixedReportDistinguishesRejectionCauses(String reason) {
        var base = context(AnswerLanguage.EN);
        var codes = List.of("HGB", "WBC", "RBC", "HCT", "MCV", "MCH", "MCHC", "PLT",
                "ALT", "AST", "ALBUMIN", "CREATININE", "UREA", "SODIUM", "POTASSIUM", "GLUCOSE_FASTING");
        var rows = new ArrayList<Measurement>();
        for (int i = 0; i < codes.size(); i++) rows.add(new Measurement("R1", codes.get(i), "Synthetic", null,
                i < 3 ? 20.0 : 15.0, "EQ", "mg/dL", "RANGE", 10.0, 18.0,
                i < 3 ? "HIGH" : "NORMAL", null, "AVAILABLE"));
        var c = new ResponseContext(Purpose.FULL_REPORT_SUMMARY, base.language(), base.question(), rows,
                List.of(), List.of(), new Coverage("FULL_REPORT", 16, 16, true, null), base.guidance());
        prepare(c);
        var root = envelope(MAPPER.createArrayNode(), "Synthetic explanation for local diagnosis.");
        if (reason.equals("STRUCTURED_CLAIM")) root.withArray("claims").addObject()
                .put("kind", "RESULT").put("index", 0).put("canonicalCode", "HGB")
                .put("value", 999).put("comparator", "EQ").put("unit", "mg/dL");
        if (reason.equals("SCHEMA")) root.put("unexpected", true);
        String raw = reason.equals("JSON_PARSE") ? "{\"claims\":[],\"explanation\":" : root.toString();
        var decision = new PersonalMedicalNumericValidator().validate(raw, c);
        assertThat(decision.rejection().name()).isEqualTo(reason);
        when(fullReportProvider.generateText(any(), any())).thenReturn(raw);
        String answer = send().assistantMessage().content();
        assertThat(answer).contains("13 of your 16 results", "3 are outside it.");
        for (String code : codes) assertThat(answer).contains(ChatBiomarkerDisplayNames.name(code, AnswerLanguage.EN));
        if (reason.equals("NONE")) assertThat(answer).contains("Synthetic explanation for local diagnosis.")
                .doesNotContain("The explanation could not be verified");
        // Q9: a rejection gets the knowledge-base explanation, never "could not be verified".
        else assertThat(answer).isEqualTo(formatter.knowledgeBaseAnswer(c))
                .doesNotContain("Synthetic explanation for local diagnosis.", "999", "could not be verified");
        assertPersisted(answer); onceOnly();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rawAndEscapedMedicalViolationsKeepOnlyTheReportLayout(boolean escaped) {
        var c = context(AnswerLanguage.EN); prepare(c);
        String unsafe = "Start taking metformin.";
        String raw = escaped ? pad(envelope(MAPPER.createArrayNode(), unsafe).toString()
                .replace("Start", "\\u0053tart"), 12000) : unsafe + "\n" + "x".repeat(12000);
        when(fullReportProvider.generateText(any(), any())).thenReturn(raw);
        var answer = send().assistantMessage();
        // Q7/Q9: the same fallback as a personal-claim hit (knowledge-base explanation, results, footer), references kept.
        assertThat(answer.content()).isEqualTo(formatter.knowledgeBaseAnswer(c)).doesNotContain(unsafe);
        assertThat(answer.contextReferences()).hasSize(1);
        assertPersisted(answer.content()); onceOnly();
        if (escaped) verify(safety).validateGeneratedResponse(unsafe);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rawAndEscapedInternalLeaksNeverReachPersistence(boolean escaped) {
        var c = context(AnswerLanguage.EN); prepare(c);
        String leak = "ANTHROPIC_API_KEY=fake";
        String raw = envelope(MAPPER.createArrayNode(), leak).toString();
        if (escaped) raw = raw.replace("ANTHROPIC", "\\u0041NTHROPIC");
        when(fullReportProvider.generateText(any(), any())).thenReturn(pad(raw, 12000));
        assertThatThrownBy(this::send).isInstanceOf(AiProviderException.class);
        verify(repository, never()).appendExchange(any(), any(), any(), any()); onceOnly();
        if (escaped) verify(safety).validateGeneratedResponse(leak);
    }

    @Test
    void decodedEducationStillPassesSafetyAfterSourceVerification() {
        var c = context(AnswerLanguage.EN);
        String unsafe = "You have diabetes.";
        var source = new MayoEvidence("M1", "STANDARD", "v1", "Synthetic", "Education", 1, 1, 1, unsafe);
        c = new ResponseContext(c.purpose(), c.language(), c.question(), c.measurements(), c.processedFacts(),
                List.of(source), c.coverage(), c.guidance()); prepare(c);
        var root = envelope(MAPPER.createArrayNode(), "Safe education.");
        root.putArray("education").addObject().put("label", "M1").put("quote", unsafe);
        when(fullReportProvider.generateText(any(), any())).thenReturn(pad(root.toString().replace("You", "\\u0059ou"), 12000));
        String answer = send().assistantMessage().content();
        // Q7/Q9: a safety hit keeps the report layout and footer with the knowledge-base explanation, without the
        // medical-fallback text.
        assertThat(answer).isEqualTo(formatter.knowledgeBaseAnswer(c)).doesNotContain(unsafe);
        verify(safety).validateGeneratedResponse(unsafe); assertPersisted(answer); onceOnly();
    }

    @Test
    void oversizedFinalAnswerCompactsOtherResultsBeforePersistence() {
        var c = context(AnswerLanguage.EN); prepare(c);
        String prose = "a".repeat(8001 - formatter.reportDetails(c).length() - 2);
        assertThat(formatter.validatedPersonalAnswer(c, List.of(), prose)).hasSizeLessThanOrEqualTo(8000);
        when(fullReportProvider.generateText(any(), any())).thenReturn(pad(envelope(MAPPER.createArrayNode(), prose).toString(), 12000));
        String answer = send().assistantMessage().content();
        assertThat(answer).isEqualTo(formatter.validatedPersonalAnswer(c, List.of(), prose));
        assertPersisted(answer); onceOnly();
    }

    @Test
    void oversizedInternalEnvelopeFailsBeforeNumericProcessingAndPersistence() {
        var c = context(AnswerLanguage.EN); prepare(c);
        when(fullReportProvider.generateText(any(), any())).thenReturn(pad(envelope(claims(c), "Safe").toString(), LIMIT + 1));
        assertThatThrownBy(this::send).isInstanceOf(AiProviderException.class);
        verify(repository, never()).appendExchange(any(), any(), any(), any()); onceOnly();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GENERAL_EXPLANATION", "FULL_REPORT_SUMMARY"})
    void preparedAnswersWithoutPersonalDataKeepTheOrdinaryLimit(String purpose) {
        var base = context(AnswerLanguage.EN);
        var evidence = new MayoEvidence("M1", "STANDARD", "v1", "Synthetic", "Education", 1, 1, 1, "General reference.");
        var c = new ResponseContext(Purpose.valueOf(purpose), base.language(),
                new Question("General question", List.of(), null, "GENERAL", true), List.of(), List.of(), List.of(evidence),
                new Coverage("QUESTION", 0, 0, true, null), base.guidance()); prepare(c);
        AiProvider selected = c.purpose() == Purpose.FULL_REPORT_SUMMARY ? fullReportProvider : provider;
        when(selected.generateText(any(), any())).thenReturn("x".repeat(8001));
        assertThat(builder.preparedSystemPrompt(safety.systemPrompt(), c)).doesNotContain("PERSONAL OUTPUT CONTRACT");
        assertThatThrownBy(this::send).isInstanceOf(AiProviderException.class);
        verify(safety, never()).validatePreparedPersonalEnvelope(any());
        verify(repository, never()).appendExchange(any(), any(), any(), any());
        verify(selected).generateText(any(), any()); verifyNoMoreInteractions(selected);
    }

    @Test
    void processedFactsAloneActivateTheSameStructuredContractAndEnvelopePath() {
        var base = context(AnswerLanguage.EN);
        var c = new ResponseContext(base.purpose(), base.language(), base.question(), List.of(),
                List.of(new Fact("R1", "weightKg", "65", "PROFILE")), List.of(), base.coverage(), base.guidance()); prepare(c);
        var list = MAPPER.createArrayNode(); list.addObject().put("kind", "FACT").put("index", 0)
                .put("field", "weightKg").put("value", 65).put("unit", "kg");
        String raw = pad(envelope(list, "Interpret this information in clinical context.").toString(), 12000);
        when(fullReportProvider.generateText(any(), any())).thenReturn(raw);
        assertThat(builder.preparedSystemPrompt(safety.systemPrompt(), c)).contains("PERSONAL OUTPUT CONTRACT");
        String answer = send().assistantMessage().content();
        assertThat(answer).contains("Recorded weight: 65 kg");
        verify(safety).validatePreparedPersonalEnvelope(raw); assertPersisted(answer); onceOnly();
    }

    private void prepare(ResponseContext c) {
        var prepared = new ResponseContextPreparationService.PreparedResponse(c, Map.of("R1", reference), "unused");
        when(preparation.isReportSummaryRequest(any())).thenReturn(c.purpose() == Purpose.FULL_REPORT_SUMMARY);
        when(preparation.prepareReport(any(), any())).thenReturn(prepared);
        when(preparation.prepare(any(), any(), any())).thenReturn(prepared);
        // Q2b: the data-availability check is a pass-through for these prepared-envelope tests.
        when(preparation.withPersonalDataAvailability(any(), any())).thenAnswer(call -> call.getArgument(0));
    }

    private SendChatMessageResponse send() {
        return service.sendMessage(owner, "session", new SendChatMessageRequest("Explain this report", null, null));
    }

    private void assertPersisted(String expected) {
        var captor = ArgumentCaptor.forClass(ChatMessageDocument.class);
        verify(repository).appendExchange(eq(owner.uid()), any(), any(), captor.capture());
        assertThat(captor.getValue().content()).isEqualTo(expected).hasSizeLessThanOrEqualTo(8000);
        assertThat(captor.getValue().contextReferences()).containsExactly(reference);
    }

    private void onceOnly() {
        verify(fullReportProvider).generateText(any(), any()); verifyNoMoreInteractions(fullReportProvider);
        verifyNoInteractions(provider);
    }
}
