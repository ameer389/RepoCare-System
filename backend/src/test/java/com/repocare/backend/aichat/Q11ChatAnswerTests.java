package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.AiChatPromptBuilder;
import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.chat.NoDataClaimCheck;
import com.repocare.backend.ai.context.MedicalReportBiomarkerContext;
import com.repocare.backend.ai.context.MedicalReportContext;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.HybridRetrievalManager;
import com.repocare.backend.ai.retrieval.ResponseContextPreparationService;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ChatTurnScopeDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/**
 * Q11: (2) a general answer for a user with RepoCare data drops "share your results with me" and adds one localized
 * line; (3) the app keeps contextType=MEDICAL_REPORT (and contextId) on every message of a report chat: a result the
 * attached report lacks comes from the newest COMPLETED report holding it, with a lead line, and the Q6 chains behave
 * as in GENERAL turns. Real message service, follow-up resolver, retrieval routing and preparation; only persistence,
 * personal-data reads and the provider are mocked (as in FollowUpConversationTests).
 */
class Q11ChatAnswerTests {
    private static final String ATTACHED = "attached-kft";
    private static final String LATEST = "latest-kft";
    private static final String CBC = "older-cbc";
    private static final String FOREIGN = "foreign-report";
    private static final String EXPLANATION_EN = "This explains the result in general terms. Discuss it with your doctor.";
    private static final String EXPLANATION_AR = "هذا شرح عام مبسط للنتيجة. ناقشها مع طبيبك.";
    private static final String LEAD_EN = "This report doesn't include hemoglobin. From your report dated 2026-09-01:";
    private static final String LEAD_AR = "هذا التقرير لا يتضمن الهيموغلوبين. من تقريرك بتاريخ ⁦2026-09-01⁩:";

    private final ObjectMapper mapper = new ObjectMapper();
    private final AuthenticatedFirebasePrincipal owner =
            new AuthenticatedFirebasePrincipal("owner-private-uid", "owner@example.com", "Layla Private", true);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository mayo = mock(MayoVectorKnowledgeRepository.class);
    private final AiProvider generation = mock(AiProvider.class);
    private final ChatSessionRepository sessions = mock(ChatSessionRepository.class);
    private final List<ChatMessageDocument> stored = new ArrayList<>();
    private final List<String[]> prompts = new ArrayList<>();
    private final AiChatMessageService chat = new AiChatMessageService(sessions, new ChatSessionCapacityPolicy(),
            new ConversationHistoryService(sessions), new ConversationQuestionResolver(),
            new HybridRetrievalManager(personal, embedding, mayo), new AiChatPromptBuilder(mapper),
            new AiChatSafetyPolicy(), generation, new ResponseContextPreparationService(personal, mapper));
    private final Logger logger = (Logger) LoggerFactory.getLogger(AiChatMessageService.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    /** The provider's text for a general (non-personal) answer; null uses a plain sentence. */
    private String generalReply;

    @BeforeEach
    void setup() {
        // The attached and the latest report are kidney panels (no hemoglobin); an older CBC holds hemoglobin.
        when(personal.retrieveLatestMedicalReport(owner)).thenAnswer(c -> kft(LATEST, LocalDate.of(2026, 10, 1), 1.4, 140.0));
        when(personal.retrieveMedicalReport(owner, LATEST)).thenAnswer(c -> kft(LATEST, LocalDate.of(2026, 10, 1), 1.4, 140.0));
        when(personal.retrieveMedicalReport(owner, ATTACHED)).thenAnswer(c -> kft(ATTACHED, LocalDate.of(2026, 8, 1), 1.1, 133.0));
        when(personal.retrieveMedicalReport(owner, CBC)).thenAnswer(c -> cbc());
        when(personal.retrieveMedicalReport(owner, FOREIGN)).thenThrow(new ResourceNotFoundException("Medical report not found."));
        when(personal.retrieveNewestMedicalReportWith(eq(owner), anyString()))
                .thenAnswer(c -> "HGB".equals(c.getArgument(1)) ? Optional.of(cbc()) : Optional.empty());
        when(personal.hasPersonalData(owner)).thenReturn(true);
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, new double[1536]));
        when(mayo.findNearest(any(), anyInt())).thenReturn(List.of());
        when(sessions.findByUidAndSessionId(owner.uid(), "session")).thenAnswer(c -> Optional.of(session()));
        when(sessions.appendExchange(anyString(), any(), any(), any())).thenAnswer(c -> {
            stored.add(c.getArgument(2));
            stored.add(c.getArgument(3));
            return session();
        });
        when(generation.generateText(anyString(), anyString())).thenAnswer(c -> {
            prompts.add(new String[] {c.getArgument(0), c.getArgument(1)});
            return reply(c.getArgument(1));
        });
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void detachLogs() { logger.detachAppender(logs); }

    // ---- 3) the attached report lacks the asked biomarker ----------------------------------------------------------

    @Test
    void anAttachedKidneyReportAnswersHemoglobinFromTheNewestReportHoldingIt() {
        var hemoglobin = send("What is my hemoglobin?", "MEDICAL_REPORT", ATTACHED);
        assertThat(hemoglobin.answer()).startsWith(LEAD_EN + "\n\n").contains("14.5 g/dL")
                .doesNotContain("unavailable in this report", "couldn't find", "From your report dated 2026-09-01.");
        assertThat(route(hemoglobin)).isEqualTo("STORED_FACT[HGB] older-cbc");
        // The turn keeps the attached report (verified in this turn) and the code.
        assertThat(hemoglobin.scope().contextType()).isEqualTo("MEDICAL_REPORT");
        assertThat(hemoglobin.scope().contextId()).isEqualTo(ATTACHED);
        verify(personal).retrieveNewestMedicalReportWith(owner, "HGB");
        verify(personal, never()).retrieveLatestMedicalReport(owner);
        assertThat(messages()).anyMatch(m -> m.equals("AI chat attached report: requested result not in it; otherReport=true"))
                .noneMatch(m -> m.contains("14.5") || m.contains(CBC) || m.contains(ATTACHED) || m.contains("hemoglobin"));

        var arabic = send("كم الهيموغلوبين عندي؟", "MEDICAL_REPORT", ATTACHED);
        assertThat(arabic.answer()).startsWith(LEAD_AR + "\n\n").contains("14.5 g/dL");
        assertThat(route(arabic)).isEqualTo("STORED_FACT[HGB] older-cbc");
    }

    @Test
    void anInterpretationOfTheMissingResultUsesTheOtherReportWithTheLeadLine() {
        var low = send("Is my hemoglobin low?", "MEDICAL_REPORT", ATTACHED);
        assertThat(route(low)).isEqualTo("PERSONAL_INTERPRETATION[HGB] older-cbc");
        assertThat(low.answer()).startsWith(LEAD_EN).contains("14.5 g/dL", EXPLANATION_EN);
        assertThat(low.prompt().path("question").path("minimizedCurrentQuestion").asText()).isEqualTo("Is my hemoglobin low?");
        assertThat(low.prompt().toString()).doesNotContain("133", "1.1 mg/dL", ATTACHED, CBC);
    }

    @Test
    void whenNoReportHoldsItTheQ3NotFoundAnswerStays() {
        var alt = send("What is my ALT?", "MEDICAL_REPORT", ATTACHED);
        assertThat(alt.answer()).isEqualTo("I couldn't find ALT (Alanine aminotransferase) in your reports.");
        assertThat(route(alt)).isEqualTo("NOT_FOUND[ALT] -");
        var arabic = send("كم إنزيم ALT عندي؟", "MEDICAL_REPORT", ATTACHED);
        assertThat(arabic.answer()).isEqualTo("لم أجد إنزيم ALT في تقاريرك.");
        assertThat(prompts).isEmpty();
    }

    @Test
    void aResultTheAttachedReportHoldsIsAnsweredFromItWithoutALeadLine() {
        var sodium = send("What is my sodium?", "MEDICAL_REPORT", ATTACHED);
        assertThat(route(sodium)).isEqualTo("STORED_FACT[SODIUM] attached-kft");
        assertThat(sodium.answer()).contains("133 mmol/L").doesNotContain("doesn't include", "140");
        verify(personal, never()).retrieveNewestMedicalReportWith(any(), anyString());
    }

    @Test
    void aForeignAttachedReportIsStillNotFoundAndNothingElseIsRead() {
        assertThatThrownBy(() -> chat.sendMessage(owner, "session",
                new SendChatMessageRequest("What is my hemoglobin?", "MEDICAL_REPORT", FOREIGN)))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(personal, never()).retrieveNewestMedicalReportWith(any(), anyString());
    }

    @Test
    void aTermQuestionAndAReportInsightAreUnchanged() {
        // Q7b: "What is X?" on a report without X is general education, with no report data and no lead line.
        var term = send("What is hemoglobin?", "MEDICAL_REPORT", ATTACHED);
        assertThat(route(term)).isEqualTo("GENERAL_EXPLANATION[HGB] -");
        assertThat(term.answer()).doesNotContain("doesn't include");
        assertThat(term.prompt().path("measurements").size()).isZero();
        // A report summary of the attached report is unchanged.
        assertThat(route(send("Explain this report", "MEDICAL_REPORT", ATTACHED))).isEqualTo("FULL_REPORT_SUMMARY[] attached-kft");
        verify(personal, never()).retrieveNewestMedicalReportWith(any(), anyString());
    }

    // ---- 3) the Q6 chains with MEDICAL_REPORT sent on every turn -----------------------------------------------------

    @Test
    void englishChainWithTheReportOnEveryTurn() {
        assertThat(route(send("What is my creatinine?", "MEDICAL_REPORT", ATTACHED)))
                .isEqualTo("STORED_FACT[CREATININE] attached-kft");
        var high = send("Is that high?", "MEDICAL_REPORT", ATTACHED);
        assertThat(route(high)).isEqualTo("PERSONAL_INTERPRETATION[CREATININE] attached-kft");
        assertThat(high.answer()).contains("1.1 mg/dL", EXPLANATION_EN).doesNotContain(AiChatSafetyPolicy.CLARIFICATION);
        // Q6: after an interpretation, "and my X?" is an interpretation (as in a GENERAL chat).
        assertThat(route(send("and my sodium?", "MEDICAL_REPORT", ATTACHED)))
                .isEqualTo("PERSONAL_INTERPRETATION[SODIUM] attached-kft");

        // Another report's result: the lead line, and the follow-up about it does the same.
        var hemoglobin = send("and my hemoglobin?", "MEDICAL_REPORT", ATTACHED);
        assertThat(route(hemoglobin)).isEqualTo("PERSONAL_INTERPRETATION[HGB] older-cbc");
        assertThat(hemoglobin.answer()).startsWith(LEAD_EN).contains("14.5 g/dL");
        var low = send("Is that low?", "MEDICAL_REPORT", ATTACHED);
        assertThat(route(low)).isEqualTo("PERSONAL_INTERPRETATION[HGB] older-cbc");
        assertThat(low.answer()).startsWith(LEAD_EN);
        // Back to a result of the attached report.
        assertThat(route(send("and my creatinine?", "MEDICAL_REPORT", ATTACHED)))
                .isEqualTo("PERSONAL_INTERPRETATION[CREATININE] attached-kft");
        // A new fact question about the missing result.
        var fact = send("What is my hemoglobin?", "MEDICAL_REPORT", ATTACHED);
        assertThat(route(fact)).isEqualTo("STORED_FACT[HGB] older-cbc");
        assertThat(fact.answer()).startsWith(LEAD_EN);
        verify(personal, never()).retrieveLatestMedicalReport(owner);
    }

    @Test
    void arabicChainWithTheReportOnEveryTurn() {
        assertThat(route(send("كم الكرياتينين عندي؟", "MEDICAL_REPORT", ATTACHED)))
                .isEqualTo("STORED_FACT[CREATININE] attached-kft");
        var meaning = send("طيب وش يعني هذا؟", "MEDICAL_REPORT", ATTACHED);
        assertThat(route(meaning)).isEqualTo("PERSONAL_INTERPRETATION[CREATININE] attached-kft");
        assertThat(meaning.answer()).contains(EXPLANATION_AR);
        assertThat(route(send("مرتفع؟", "MEDICAL_REPORT", ATTACHED))).isEqualTo("PERSONAL_INTERPRETATION[CREATININE] attached-kft");
        assertThat(route(send("والصوديوم؟", "MEDICAL_REPORT", ATTACHED)))
                .isEqualTo("PERSONAL_INTERPRETATION[SODIUM] attached-kft");
        var hemoglobin = send("والهيموقلوبين؟", "MEDICAL_REPORT", ATTACHED);
        assertThat(route(hemoglobin)).isEqualTo("PERSONAL_INTERPRETATION[HGB] older-cbc");
        assertThat(hemoglobin.answer()).startsWith(LEAD_AR).contains("14.5 g/dL");
    }

    /** General education, declines, urgent and medication answers: the same route as in a GENERAL chat. */
    @Test
    void generalEducationDeclineEmergencyAndMedicationBehaveAsInAGeneralChat() {
        var questions = List.of("what is vitamin D?", "What is diabetes?", "ما هو فيتامين د؟", "what about the weather?",
                "I have chest pain, is that dangerous?", "Should I stop my medicine because of that?", "عندي ألم في الصدر");
        var general = new ArrayList<String>();
        send("What is my creatinine?", null, null);
        for (String q : questions) general.add(route(send(q, null, null)) + " | " + answerKind(stored.get(stored.size() - 1)));
        stored.clear();
        prompts.clear();
        var attached = new ArrayList<String>();
        send("What is my creatinine?", "MEDICAL_REPORT", ATTACHED);
        for (String q : questions) {
            var turn = send(q, "MEDICAL_REPORT", ATTACHED);
            attached.add(route(turn) + " | " + answerKind(stored.get(stored.size() - 1)));
            assertThat(turn.answer()).doesNotContain("unavailable in this report", "غير متوفرة في هذا التقرير",
                    "doesn't include");
            if (turn.prompt() != null) assertThat(turn.prompt().path("measurements").size()).isZero();
        }
        assertThat(attached).containsExactlyElementsOf(general);
        assertThat(general).containsExactly(
                "GENERAL_EXPLANATION[] - | text", "GENERAL_EXPLANATION[] - | text", "GENERAL_EXPLANATION[] - | text",
                "NON_HEALTH[] - | text", "SAFETY[] - | 997", "SAFETY[] - | text", "SAFETY[] - | 997");
        assertThat(messages()).anyMatch(m -> m.equals("AI chat attached report: general-education question; no report data"));
    }

    /** A general question without an education ask already reads no report data; a reference question is not rerouted. */
    @Test
    void otherGeneralQuestionsAndReferenceQuestionsInAReportChat() {
        var weather = send("Does hot weather affect blood pressure?", "MEDICAL_REPORT", ATTACHED);
        assertThat(weather.answer()).contains("This is short general health information.")
                .doesNotContain("unavailable in this report");
        assertThat(weather.prompt().path("measurements").size()).isZero();
        var that = send("What does that mean?", "MEDICAL_REPORT", ATTACHED);
        assertThat(that.answer()).doesNotContain("general health information");
        assertThat(messages()).noneMatch(m -> m.contains("general-education question"));
    }

    // ---- 2) "share your results with me" in a general answer ---------------------------------------------------------

    @Test
    void aShareInvitationIsDroppedAndTheLocalizedLineAdded() {
        generalReply = "Hemoglobin is a protein in red blood cells that carries oxygen. If you have results, share them "
                + "with me and I can explain them.";
        var en = send("What is hemoglobin?", null, null);
        assertThat(en.answer()).contains("Hemoglobin is a protein in red blood cells that carries oxygen.",
                        NoDataClaimCheck.ASK_ABOUT_RESULT_EN)
                .doesNotContain("share them");
        assertThat(en.answer().indexOf(NoDataClaimCheck.ASK_ABOUT_RESULT_EN))
                .isGreaterThan(en.answer().indexOf("carries oxygen."));
        assertThat(messages()).contains("AI chat answer wording: shareInviteDropped=true answerLanguage=EN")
                .noneMatch(m -> m.contains("share them") || m.contains("Hemoglobin"));

        generalReply = "الهيموغلوبين بروتين في كريات الدم الحمراء ينقل الأكسجين. إذا كان لديك نتائج تحاليل، يمكنك مشاركتها معي.";
        var ar = send("ما هو الهيموغلوبين؟", null, null);
        assertThat(ar.answer()).contains("الهيموغلوبين بروتين في كريات الدم الحمراء ينقل الأكسجين.",
                NoDataClaimCheck.ASK_ABOUT_RESULT_AR).doesNotContain("مشاركتها معي");
    }

    @Test
    void withoutPersonalDataOrWithoutAnInvitationTheAnswerIsUnchanged() {
        generalReply = "Hemoglobin carries oxygen. If you have results, share them with me.";
        when(personal.hasPersonalData(owner)).thenReturn(false);
        var none = send("What is hemoglobin?", null, null);
        assertThat(none.answer()).contains("share them with me").doesNotContain(NoDataClaimCheck.ASK_ABOUT_RESULT_EN);

        when(personal.hasPersonalData(owner)).thenReturn(true);
        generalReply = "Hemoglobin carries oxygen. Share your results with your doctor.";
        var doctor = send("What is hemoglobin?", null, null);
        assertThat(doctor.answer()).contains("Share your results with your doctor.")
                .doesNotContain(NoDataClaimCheck.ASK_ABOUT_RESULT_EN);
        assertThat(messages()).noneMatch(m -> m.contains("shareInviteDropped"));
    }

    @Test
    void anAnswerThatIsOnlyTheInvitationBecomesTheLine() {
        generalReply = "If you have results, share them with me.";
        var only = send("What is hemoglobin?", null, null);
        assertThat(only.answer()).startsWith(NoDataClaimCheck.ASK_ABOUT_RESULT_EN).doesNotContain("share them");
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    private record Turn(String answer, List<String> referenceIds, ChatTurnScopeDocument scope, JsonNode prompt) { }

    private Turn send(String question, String type, String id) {
        int before = prompts.size();
        var response = chat.sendMessage(owner, "session", new SendChatMessageRequest(question, type, id));
        var user = stored.get(stored.size() - 2);
        JsonNode prompt = null;
        if (prompts.size() > before) {
            try { prompt = mapper.readTree(prompts.get(prompts.size() - 1)[1]); }
            catch (Exception failure) { throw new AssertionError(failure); }
        }
        return new Turn(response.assistantMessage().content(),
                response.assistantMessage().contextReferences().stream().map(r -> r.contextId()).toList(),
                user.scope(), prompt);
    }

    private static String route(Turn turn) {
        return turn.scope().purpose() + turn.scope().canonicalCodes().toString().replace(" ", "") + " "
                + (turn.referenceIds().isEmpty() ? "-" : String.join(",", turn.referenceIds()));
    }

    private static String answerKind(ChatMessageDocument assistant) {
        return assistant.content().contains("997") ? "997" : "text";
    }

    private List<String> messages() {
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private ChatSessionDocument session() {
        return new ChatSessionDocument("doc-private", owner.uid(), "session", "Chat", Instant.EPOCH, Instant.EPOCH,
                List.copyOf(stored), List.of());
    }

    private String reply(String userPrompt) throws Exception {
        JsonNode json = mapper.readTree(userPrompt);
        boolean arabic = "AR".equals(json.path("language").path("answerLanguage").asText());
        if (json.path("measurements").size() > 0 || json.path("processedFacts").size() > 0)
            return mapper.writeValueAsString(java.util.Map.of("claims", List.of(),
                    "explanation", arabic ? EXPLANATION_AR : EXPLANATION_EN));
        if (generalReply != null) return generalReply;
        return arabic ? "هذه معلومات صحية عامة مبسطة." : "This is short general health information.";
    }

    private static RetrievedPersonalContext kft(String id, LocalDate date, double creatinine, double sodium) {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", id, "PRIVATE_NAME", new MedicalReportContext(id,
                "PRIVATE_NAME", "KFT", "COMPLETED", date, List.of(
                        row("CREATININE", "KFT", creatinine, "mg/dL", 0.7, 1.3, "NORMAL"),
                        row("SODIUM", "KFT", sodium, "mmol/L", 135.0, 145.0, sodium < 135 ? "LOW" : "NORMAL"))));
    }

    private static RetrievedPersonalContext cbc() {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", CBC, "PRIVATE_NAME", new MedicalReportContext(CBC,
                "PRIVATE_NAME", "CBC", "COMPLETED", LocalDate.of(2026, 9, 1),
                List.of(row("HGB", "CBC", 14.5, "g/dL", 13.0, 17.0, "NORMAL"))));
    }

    private static MedicalReportBiomarkerContext row(String code, String panel, double value, String unit,
            double min, double max, String flag) {
        return new MedicalReportBiomarkerContext(code, code, panel, value, "EQ", unit, min, max, "RANGE", flag);
    }
}
