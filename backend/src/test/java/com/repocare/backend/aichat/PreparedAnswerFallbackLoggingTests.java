package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.retrieval.*;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/** A prepared-answer fallback logs one INFO line with enum names and counts only, never content. */
class PreparedAnswerFallbackLoggingTests {
    private static final String QUESTION = "Explain my HDL and LDL, Jane Doe here, QUESTION-SENTINEL";
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("uid-log", null, null, true);
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final AiProvider provider = mock(AiProvider.class);
    private final AiChatMessageService service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(),
            history, new ConversationQuestionResolver(), retrieval, new AiChatPromptBuilder(new ObjectMapper()),
            new AiChatSafetyPolicy(), provider,
            new ResponseContextPreparationService(mock(PersonalContextRetrievalService.class), new ObjectMapper()));

    private final Logger logger = (Logger) LoggerFactory.getLogger(AiChatMessageService.class);
    private final ListAppender<ILoggingEvent> events = new ListAppender<>();
    private Level previousLevel;

    @BeforeEach
    void setup() {
        previousLevel = logger.getLevel();
        logger.setLevel(Level.INFO);
        events.start();
        logger.addAppender(events);
        MDC.put("requestId", "req-fallback-1");
        var session = new ChatSessionDocument("doc", owner.uid(), "session", "Chat", Instant.EPOCH, Instant.EPOCH, List.of(), List.of());
        when(repository.findByUidAndSessionId(owner.uid(), "session")).thenReturn(Optional.of(session));
        when(history.fromMessages(any())).thenReturn(List.of());
        when(repository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("doc", owner.uid(), "session", "Chat", Instant.EPOCH, assistant.createdAt(),
                    List.of(user, assistant), assistant.contextReferences());
        });
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID, List.of(report()),
                List.of(new MayoKnowledgeSearchResult("chunk", "MAYO", MayoSourceDocument.STANDARD, "v1", "HDL", "HDL",
                        "Interpretation", 1, 1, 1, "HDL_C", "LIPID", "MAYO-SENTINEL general HDL text.", "hash", 0.5))));
    }

    @AfterEach
    void release() {
        logger.detachAppender(events);
        logger.setLevel(previousLevel);
        MDC.clear();
    }

    @Test
    void numericValidationFallbackLogsRejectionWithoutContent() {
        String generated = "{\"claims\":[{\"kind\":\"RESULT\",\"index\":0,\"canonicalCode\":\"HDL_C\",\"value\":\"999\","
                + "\"comparator\":\"EQ\",\"unit\":\"mg/dL\"}],\"education\":[],\"explanation\":\"GENERATED-SENTINEL\"}";
        when(provider.generateText(any(), any())).thenReturn(generated);

        String answer = send().assistantMessage().content();

        // Q9: the knowledge-base explanation replaces "could not be verified"; the line names the failed check.
        assertThat(answer).doesNotContain("could not be verified", "GENERATED-SENTINEL", "999");
        ILoggingEvent event = singleFallbackEvent();
        assertThat(event.getFormattedMessage()).matches("AI chat prepared answer fallback: kind=NUMERIC_VALIDATION "
                + "reason=STRUCTURED_CLAIM rule=STRUCTURED_CLAIM_RESULT_VALUE purpose=[A-Z_]+ evidenceSource=[A-Z_]+ "
                + "answerLanguage=EN measurements=[0-9]+ generatedLength="
                + generated.length());
        assertNoContent(event, answer);
    }

    @Test
    void decodedSafetyFallbackLogsPolicyReasonWithoutContent() {
        String generated = "{\"claims\":[],\"education\":[],\"explanation\":\"You have diabetes.\"}";
        when(provider.generateText(any(), any())).thenReturn(generated);

        String answer = send().assistantMessage().content();

        // Q7: personal answers keep their results and footer instead of the medical-fallback text.
        assertThat(answer).endsWith("_Informational only, not a diagnosis. Discuss your results with your doctor._").doesNotContain(AiChatSafetyPolicy.MEDICAL_FALLBACK, "You have diabetes");
        ILoggingEvent event = singleFallbackEvent();
        assertThat(event.getFormattedMessage()).matches("AI chat prepared answer fallback: kind=SAFETY_POLICY_DECODED "
                + "reason=DIAGNOSIS rule=DIAGNOSIS purpose=[A-Z_]+ evidenceSource=[A-Z_]+ answerLanguage=EN measurements=[0-9]+ generatedLength="
                + generated.length());
        assertThat(event.getFormattedMessage()).doesNotContain("diabetes");
        assertNoContent(event, answer);
    }

    @Test
    void acceptedAnswerLogsNoFallbackLine() {
        when(provider.generateText(any(), any())).thenReturn("{\"claims\":[],\"education\":[],\"explanation\":\"Fine.\"}");
        send();
        assertThat(events.list).noneMatch(e -> e.getFormattedMessage().contains("fallback"));
    }

    @Test
    void deterministicSafetyAnswerLogsCategoryOnly() {
        send("عندي ألم قوي في صدري الحين وما أقدر أتنفس");
        send("Should I stop my blood pressure medicine?");
        assertThat(events.list).extracting(ILoggingEvent::getFormattedMessage).containsExactly(
                "AI chat deterministic safety answer: category=MEDICAL_EMERGENCY answerLanguage=AR",
                "AI chat deterministic safety answer: category=MEDICATION_DECISION answerLanguage=EN");
        verifyNoInteractions(provider, retrieval);
    }

    private ILoggingEvent singleFallbackEvent() {
        var fallbacks = events.list.stream().filter(e -> e.getFormattedMessage().contains("prepared answer fallback")).toList();
        assertThat(fallbacks).hasSize(1);
        ILoggingEvent event = fallbacks.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.INFO);
        assertThat(event.getMDCPropertyMap()).containsEntry("requestId", "req-fallback-1");
        return event;
    }

    private void assertNoContent(ILoggingEvent event, String answer) {
        var prompts = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(prompts.capture(), prompts.capture());
        String line = event.getFormattedMessage();
        // No question text, measurement values, generated text, Mayo text or answer text.
        assertThat(line).doesNotContain("QUESTION-SENTINEL", "Jane", "HDL", "LDL", "187", "143", "999",
                "GENERATED-SENTINEL", "MAYO-SENTINEL", "mg/dL", "could not be verified", "uid-log");
        // No prompt text: no line of either prompt appears in the log message.
        for (String prompt : prompts.getAllValues()) {
            prompt.lines().map(String::strip).filter(l -> l.length() > 12).forEach(l -> assertThat(line).doesNotContain(l));
        }
        assertThat(answer.lines().map(String::strip).filter(l -> l.length() > 12)).noneMatch(line::contains);
        for (ILoggingEvent any : events.list) assertThat(any.getFormattedMessage()).doesNotContain("QUESTION-SENTINEL", "187.5", "143.25");
    }

    private com.repocare.backend.aichat.dto.SendChatMessageResponse send() { return send(QUESTION); }

    private com.repocare.backend.aichat.dto.SendChatMessageResponse send(String question) {
        return service.sendMessage(owner, "session", new SendChatMessageRequest(question, "MEDICAL_REPORT", "rep-private"));
    }

    private RetrievedPersonalContext report() {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", "rep-private", "Private report",
                new MedicalReportContext("rep-private", "Private report", "LAB", "COMPLETED", LocalDate.of(2026, 10, 1), List.of(
                        new MedicalReportBiomarkerContext("HDL_C", "HDL", "LIPID", 187.5, "EQ", "mg/dL", 40.0, 60.0, "RANGE", "HIGH"),
                        new MedicalReportBiomarkerContext("LDL_C", "LDL", "LIPID", 143.25, "EQ", "mg/dL", null, 130.0, "LTE", "HIGH"))));
    }
}
