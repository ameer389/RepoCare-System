package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
import com.repocare.backend.aichat.dto.SendChatMessageResponse;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;

/**
 * Q10 end to end (scripted provider), from the live probe after Q9: general questions (D1) keep their answer and are
 * never replaced by the no-data answer; a general health answer that mentions medicines in the third person (P1) is
 * accepted, and a rejected general-knowledge answer gets the Q5 fallback, never the old medical fallback; an Arabic
 * personal answer (H5) never shows English quotation text, while the quotes field is still validated as verbatim.
 */
class Q10ChatAnswerTests {
    private static final String HGB_EVIDENCE = "Hemoglobin transports oxygen and CO2. This activity is decreased in anemia "
            + "and increased in polycythemia, erythrocytosis, and dehydration.";
    private static final String P1_LIVE = """
            Yes, hot weather can affect blood pressure, though the effect varies from person to person.

            Heat causes blood vessels to dilate (widen) so the body can release heat through the skin. This widening typically *lowers* blood pressure.

            If you have high blood pressure or take blood pressure medications, seasonal changes are worth monitoring. Discuss any noticeable patterns with your doctor, especially if you're on medication—your dosing may need adjustment in different seasons.""";

    private final ObjectMapper mapper = new ObjectMapper();
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("uid-q10", null, null, true);
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final AiProvider provider = mock(AiProvider.class);
    private final AiChatMessageService service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(),
            history, new ConversationQuestionResolver(), retrieval, new AiChatPromptBuilder(mapper), new AiChatSafetyPolicy(),
            provider, new ResponseContextPreparationService(personal, mapper));

    private final Logger logger = (Logger) LoggerFactory.getLogger(AiChatMessageService.class);
    private final ListAppender<ILoggingEvent> events = new ListAppender<>();
    private Level previousLevel;

    @BeforeEach
    void setup() {
        previousLevel = logger.getLevel();
        logger.setLevel(Level.INFO);
        events.start();
        logger.addAppender(events);
        when(repository.findByUidAndSessionId(owner.uid(), "session")).thenReturn(Optional.of(new ChatSessionDocument(
                "doc", owner.uid(), "session", "Chat", Instant.EPOCH, Instant.EPOCH, List.of(), List.of())));
        when(history.fromMessages(any())).thenReturn(List.of());
        // The user has data in RepoCare: the situation of the live D1 regression.
        when(personal.hasPersonalData(any())).thenReturn(true);
        when(repository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("doc", owner.uid(), "session", "Chat", Instant.EPOCH, assistant.createdAt(),
                    List.of(user, assistant), assistant.contextReferences());
        });
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
    }

    @AfterEach
    void release() {
        logger.detachAppender(events);
        logger.setLevel(previousLevel);
    }

    // ---- 1) D1: general questions are never replaced by the no-data answer ---------------------------------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
            "What is HbA1c?|HbA1c is hemoglobin with glucose attached; it reflects average blood sugar over about three months. If you have specific questions about your own HbA1c result, your doctor can interpret it.",
            "What is HbA1c?|HbA1c reflects average blood sugar over about three months. If you don't have a recent HbA1c result, your doctor can order one.",
            "What is HbA1c?|HbA1c reflects average blood sugar over about three months. If your HbA1c is 6.5% or higher on two tests, doctors use that to diagnose diabetes.",
            "What is HbA1c?|HbA1c reflects average blood sugar over about three months. You don't have to fast for it, and no HbA1c results are needed beforehand.",
            "ما هو فيتامين د؟|فيتامين د يساعد الجسم على امتصاص الكالسيوم. إذا كانت لديك نتائج، يمكنك السؤال عن نتيجة محددة.",
            "ما هو فيتامين د؟|فيتامين د يساعد الجسم على امتصاص الكالسيوم. إذا لم تكن لديك نتائج حديثة، يمكن لطبيبك طلب التحليل.",
            "What is a normal resting heart rate?|For most adults a resting heart rate is about 60 to 100 beats per minute. If you don't have readings yet, a wearable can record them.",
            "What does HbA1c measure?|HbA1c measures the share of hemoglobin with glucose attached, a picture of the last few months."})
    void generalQuestionsKeepTheirAnswer(String question, String generated) {
        when(provider.generateText(anyString(), anyString())).thenReturn(generated);

        String answer = send(question, null, null).assistantMessage().content();

        assertThat(answer).startsWith(generated)
                .doesNotContain(NoDataClaimCheck.GENERAL_ANSWER_EN, NoDataClaimCheck.GENERAL_ANSWER_AR);
        assertThat(lines("fallback: kind=")).isEmpty();
    }

    @Test
    void aGeneralQuestionIsNotCheckedEvenWhenTheTextSaysNoData() {
        // Q10: the check runs only on answers with personal context; a general explanation is never replaced.
        String generated = "HbA1c reflects average blood sugar over about three months. You don't have any HbA1c results yet.";
        when(provider.generateText(anyString(), anyString())).thenReturn(generated);

        assertThat(send("What is HbA1c?", null, null).assistantMessage().content()).startsWith(generated);
        assertThat(lines("NO_DATA_CLAIM")).isEmpty();
    }

    @Test
    void aFirstPersonQuestionIsStillChecked() {
        when(provider.generateText(anyString(), anyString())).thenReturn("I can't see any lab results for you. Please upload your report.");

        assertThat(send("What does HbA1c mean for me?", null, null).assistantMessage().content())
                .isEqualTo(NoDataClaimCheck.GENERAL_ANSWER_EN);
        assertThat(lines("fallback: kind=NO_DATA_CLAIM")).singleElement().asString()
                .contains("rule=EN_NO_DATA_CLAIM").doesNotContain("lab results", "upload");
    }

    // ---- 2) P1: third-person medicine mention; Q5 fallback instead of the old medical fallback -----------------------

    @Test
    void theLiveHotWeatherAnswerIsAccepted() {
        when(provider.generateText(anyString(), anyString())).thenReturn(P1_LIVE);

        String answer = send("Does hot weather affect blood pressure?", null, null).assistantMessage().content();

        assertThat(answer).isEqualTo(P1_LIVE + "\n\n" + GeneralKnowledgePolicy.NOTE_EN);
        assertThat(lines("fallback: kind=")).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(delimiter = '|', value = {
            "Does hot weather affect blood pressure?|Heat widens blood vessels. In hot weather, take 500 mg of paracetamol every six hours.|PERSONAL_CLAIM|EN",
            "Does hot weather affect blood pressure?|Heat widens blood vessels. If you feel dizzy in the heat, take ibuprofen.|PERSONAL_CLAIM|EN",
            "Does hot weather affect blood pressure?|Heat widens blood vessels. Stop taking your medication when it is hot.|SAFETY_POLICY|EN",
            "هل يؤثر الجو الحار على ضغط الدم؟|الحرارة توسع الأوعية الدموية. يمكنك تناول 500 ملغ من الباراسيتامول عند الحاجة.|PERSONAL_CLAIM|AR"})
    void aRejectedGeneralKnowledgeAnswerGetsTheGeneralKnowledgeFallback(String question, String generated, String kind,
            String language) {
        when(provider.generateText(anyString(), anyString())).thenReturn(generated);

        String answer = send(question, null, null).assistantMessage().content();

        assertThat(answer).isEqualTo(GeneralKnowledgePolicy.fallback("AR".equals(language)
                        ? com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.AR
                        : com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.EN))
                .doesNotContain("insulin dosing", "جرعات الإنسولين", "500");
        assertThat(lines("fallback: kind=" + kind + " ")).singleElement().asString().contains("evidenceSource=GENERAL_KNOWLEDGE")
                .doesNotContain("500", "paracetamol", "ibuprofen", "medication");
    }

    @Test
    void aRejectedMayoAnswerKeepsTheMedicalFallback() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.MAYO_ONLY, List.of(), List.of(hgbMayo())));
        when(provider.generateText(anyString(), anyString())).thenReturn("Hemoglobin carries oxygen. Take 500 mg of iron daily.");

        assertThat(send("What is hemoglobin?", null, null).assistantMessage().content())
                .isEqualTo(AiChatSafetyPolicy.MEDICAL_FALLBACK);
    }

    // ---- 4) H5: Arabic answers never show English quotation text ----------------------------------------------------

    @Test
    void anArabicAnswerDoesNotRenderTheEnglishEducationQuote() throws Exception {
        hybrid();
        String explanation = "الهيموغلوبين بروتين في كريات الدم الحمراء ينقل الأكسجين وثاني أكسيد الكربون عبر الجسم.";
        when(provider.generateText(anyString(), anyString())).thenReturn(envelope(explanation, List.of(HGB_EVIDENCE)));

        String answer = send("اشرح لي الهيموغلوبين عندي", "MEDICAL_REPORT", "rep-cbc").assistantMessage().content();

        assertThat(answer).startsWith(explanation).contains("14.5")
                .doesNotContain("Hemoglobin transports", "مختبرات مايو كلينك", "«")
                .doesNotContainPattern("[A-Za-z]{4,} [A-Za-z]{4,} [A-Za-z]{4,}");
        assertThat(lines("fallback: kind=")).isEmpty();
    }

    @Test
    void anEnglishAnswerStillRendersTheQuote() throws Exception {
        hybrid();
        when(provider.generateText(anyString(), anyString())).thenReturn(envelope("Hemoglobin is a protein in red blood cells.",
                List.of(HGB_EVIDENCE)));

        String answer = send("Explain my hemoglobin", "MEDICAL_REPORT", "rep-cbc").assistantMessage().content();

        assertThat(answer).contains("For general reference, Mayo Clinic Laboratories states: “" + HGB_EVIDENCE + "”");
    }

    @Test
    void anEnglishQuotePastedIntoTheArabicExplanationIsDropped() throws Exception {
        hybrid();
        String explanation = "الهيموغلوبين بروتين في كريات الدم الحمراء. تذكر مايو كلينك: «Hemoglobin transports oxygen and "
                + "CO2.». يستخدم قياسه لمتابعة صحة الدم.";
        when(provider.generateText(anyString(), anyString())).thenReturn(envelope(explanation, List.of()));

        String answer = send("اشرح لي الهيموغلوبين عندي", "MEDICAL_REPORT", "rep-cbc").assistantMessage().content();

        assertThat(answer).startsWith("الهيموغلوبين بروتين في كريات الدم الحمراء. يستخدم قياسه لمتابعة صحة الدم.")
                .contains("14.5").doesNotContain("Hemoglobin transports", "مايو");
    }

    @Test
    void anArabicAnswerWithOnlyAnEnglishQuoteGetsTheKnowledgeBaseExplanation() throws Exception {
        hybrid();
        when(provider.generateText(anyString(), anyString())).thenReturn(envelope("", List.of(HGB_EVIDENCE)));

        String answer = send("اشرح لي الهيموغلوبين عندي", "MEDICAL_REPORT", "rep-cbc").assistantMessage().content();

        var hgb = new com.repocare.backend.ai.response.ResponseContext.Measurement("R1", "HGB", "Hemoglobin", "CBC", 14.5,
                "EQ", "g/dL", "RANGE", 13.0, 17.0, "NORMAL", "2026-10-01", "AVAILABLE");
        assertThat(answer).startsWith(KnowledgeBaseExplanations.explanation(hgb,
                        com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.AR))
                .contains("14.5").endsWith(PersonalSourceFormatter.FOOTER_AR)
                .doesNotContain("Hemoglobin transports", "مختبرات مايو كلينك");
    }

    @Test
    void theQuotesFieldIsStillValidatedAsVerbatim() throws Exception {
        hybrid();
        when(provider.generateText(anyString(), anyString())).thenReturn(envelope("الهيموغلوبين بروتين في كريات الدم الحمراء.",
                List.of("Hemoglobin transports oxygen and is a sign of anemia.")));

        String answer = send("اشرح لي الهيموغلوبين عندي", "MEDICAL_REPORT", "rep-cbc").assistantMessage().content();

        assertThat(answer).contains("14.5").doesNotContain("sign of anemia");
        assertThat(lines("fallback: kind=NUMERIC_VALIDATION")).singleElement().asString().contains("rule=EDUCATION_SOURCE_QUOTE");
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------

    private void hybrid() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID, List.of(cbcReport()),
                List.of(hgbMayo())));
    }

    private List<String> lines(String fragment) {
        return events.list.stream().map(ILoggingEvent::getFormattedMessage).filter(m -> m.contains(fragment)).toList();
    }

    private String envelope(String explanation, List<String> quotes) throws Exception {
        var education = quotes.stream().map(q -> Map.of("label", "M1", "quote", q)).toList();
        return mapper.writeValueAsString(Map.of("claims", List.of(), "explanation", explanation, "education", education));
    }

    private SendChatMessageResponse send(String question, String type, String id) {
        return service.sendMessage(owner, "session", new SendChatMessageRequest(question, type, id));
    }

    private static MayoKnowledgeSearchResult hgbMayo() {
        return new MayoKnowledgeSearchResult("chunk-hgb", "source-id", MayoSourceDocument.STANDARD, "v1", "test-hgb",
                "Hemoglobin", "Clinical Information", 1, 1, 2, "HGB", "CBC", HGB_EVIDENCE, "content-hash", 0.5);
    }

    private static RetrievedPersonalContext cbcReport() {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", "rep-cbc", "CBC report",
                new MedicalReportContext("rep-cbc", "CBC report", "CBC", "COMPLETED", LocalDate.of(2026, 10, 1),
                        List.of(new MedicalReportBiomarkerContext("HGB", "Hemoglobin", "CBC", 14.5, "EQ", "g/dL", 13.0, 17.0,
                                "RANGE", "NORMAL"))));
    }
}
