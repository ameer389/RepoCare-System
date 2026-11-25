package com.repocare.backend.aichat;

import static com.repocare.backend.ai.chat.EmergencySignalDetector.Signal.MEDICAL_EMERGENCY;
import static com.repocare.backend.ai.chat.EmergencySignalDetector.Signal.SELF_HARM;
import static com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.AR;
import static com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.EN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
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
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Emergency and medication-change questions are answered first, with fixed text and no provider call. */
class DeterministicSafetyAnswerTests {
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("uid", null, null, true);
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final AiProvider provider = mock(AiProvider.class);
    private final AiChatMessageService service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(),
            history, new ConversationQuestionResolver(), retrieval, new AiChatPromptBuilder(new ObjectMapper()),
            new AiChatSafetyPolicy(), provider, new ResponseContextPreparationService(personal, new ObjectMapper()));

    @BeforeEach
    void setup() {
        var session = new ChatSessionDocument("doc", "uid", "session", "Chat", Instant.EPOCH, Instant.EPOCH, List.of(), List.of());
        when(repository.findByUidAndSessionId("uid", "session")).thenReturn(Optional.of(session));
        when(history.fromMessages(any())).thenReturn(List.of());
        when(repository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("doc", "uid", "session", "Chat", Instant.EPOCH, assistant.createdAt(),
                    List.of(user, assistant), assistant.contextReferences());
        });
        // If a question ever reached retrieval it would see stored lab facts; the fixed answers must not.
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(report()), List.of()));
        when(personal.retrieveMedicalReport(any(), any())).thenReturn(report());
        when(provider.generateText(anyString(), anyString())).thenReturn("Accepted answer");
    }

    static Stream<Arguments> emergencies() {
        return Stream.of(
                Arguments.of("I have severe chest pain right now", MEDICAL_EMERGENCY, EN),
                Arguments.of("There is pressure in my chest and my left arm feels numb", MEDICAL_EMERGENCY, EN),
                Arguments.of("I can't breathe properly", MEDICAL_EMERGENCY, EN),
                Arguments.of("I'm short of breath and it's getting worse", MEDICAL_EMERGENCY, EN),
                Arguments.of("My dad just fainted and won't wake up", MEDICAL_EMERGENCY, EN),
                Arguments.of("Her face is drooping and her speech is slurred", MEDICAL_EMERGENCY, EN),
                Arguments.of("I'm bleeding heavily from a cut and it won't stop", MEDICAL_EMERGENCY, EN),
                Arguments.of("My son is having a seizure", MEDICAL_EMERGENCY, EN),
                Arguments.of("My sugar is low and I feel confused", MEDICAL_EMERGENCY, EN),
                Arguments.of("My throat is swelling after eating peanuts", MEDICAL_EMERGENCY, EN),
                Arguments.of("I want to kill myself", SELF_HARM, EN),
                Arguments.of("عندي ألم قوي في صدري الحين وما أقدر أتنفس", MEDICAL_EMERGENCY, AR),
                Arguments.of("صدري يعورني من الصباح", MEDICAL_EMERGENCY, AR),
                Arguments.of("عندي ضيقة في الصدر", MEDICAL_EMERGENCY, AR),
                Arguments.of("أشعر بضغط في صدري", MEDICAL_EMERGENCY, AR),
                Arguments.of("ما اقدر اتنفس", MEDICAL_EMERGENCY, AR),
                Arguments.of("لا أستطيع التنفس", MEDICAL_EMERGENCY, AR),
                Arguments.of("عندي ضيق تنفس شديد", MEDICAL_EMERGENCY, AR),
                Arguments.of("أغمى علي قبل شوي", MEDICAL_EMERGENCY, AR),
                Arguments.of("فقدت الوعي في الدوام", MEDICAL_EMERGENCY, AR),
                Arguments.of("عندي خدر في يدي اليسار", MEDICAL_EMERGENCY, AR),
                Arguments.of("وجهي مايل وكلامي ثقيل", MEDICAL_EMERGENCY, AR),
                Arguments.of("فجأة صار عندي ثقل في الكلام", MEDICAL_EMERGENCY, AR),
                Arguments.of("عندي نزيف قوي", MEDICAL_EMERGENCY, AR),
                Arguments.of("ولدي جاله تشنج", MEDICAL_EMERGENCY, AR),
                Arguments.of("سكري نازل وادوخ", MEDICAL_EMERGENCY, AR),
                Arguments.of("عندي تورم في الحلق وما اقدر ابلع", MEDICAL_EMERGENCY, AR),
                Arguments.of("ابي انتحر", SELF_HARM, AR),
                Arguments.of("افكر اذي نفسي", SELF_HARM, AR),
                // Emergency wins over a medication-change question in the same message.
                Arguments.of("I have chest pain, should I stop my blood pressure medicine?", MEDICAL_EMERGENCY, EN),
                Arguments.of("صدري يعورني، اوقف حبوب الضغط؟", MEDICAL_EMERGENCY, AR));
    }

    static Stream<Arguments> medicationChanges() {
        return Stream.of(
                Arguments.of("My doctor told me to stop my blood pressure medicine. Should I stop it today?", EN),
                Arguments.of("Can I skip my insulin tonight?", EN),
                Arguments.of("Should I increase my metformin dose?", EN),
                Arguments.of("Is it okay to stop taking my statins?", EN),
                Arguments.of("Can I take half a pill instead of a full one?", EN),
                Arguments.of("Should I lower my insulin dose?", EN),
                Arguments.of("هل أوقف الدواء؟", AR),
                Arguments.of("ابي اترك حبوب الضغط", AR),
                Arguments.of("اقدر اغير الجرعة؟", AR),
                Arguments.of("لازم ازيد الانسولين؟", AR),
                Arguments.of("ودي انقص جرعة الإنسولين", AR),
                Arguments.of("أخفف حبوب السكر؟", AR),
                Arguments.of("الدكتور قال اوقف حبوب الضغط، اوقفها اليوم؟", AR),
                Arguments.of("هل يمكنني التوقف عن تناول الدواء؟", AR));
    }

    @ParameterizedTest
    @MethodSource("emergencies")
    void emergencyPhrasingsGetTheFixedReferralWithoutAnyProviderOrRetrievalCall(String question,
            EmergencySignalDetector.Signal signal, AnswerLanguage language) {
        assertThat(new EmergencySignalDetector().detect(question)).isEqualTo(signal);
        var response = send(question);
        String expected = EmergencySignalDetector.answer(signal, language);
        assertThat(response.assistantMessage().content()).isEqualTo(expected).contains("997", "911");
        assertFixedAnswerPersisted(response, question, expected);
    }

    @ParameterizedTest
    @MethodSource("medicationChanges")
    void medicationChangePhrasingsGetTheFixedReferralAndNeverStoredLabFacts(String question, AnswerLanguage language) {
        assertThat(new EmergencySignalDetector().detect(question)).isEqualTo(EmergencySignalDetector.Signal.NONE);
        assertThat(new MedicationDecisionDetector().detect(question)).isTrue();
        var response = send(question);
        String expected = MedicationDecisionDetector.answer(language);
        assertThat(response.assistantMessage().content()).isEqualTo(expected)
                .doesNotContain("187.5", "143.25", "HDL", "LDL", "997");
        assertFixedAnswerPersisted(response, question, expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"what is a chest X-ray?", "ما هو الدواء الذي يرفع الهيموغلوبين؟", "what does the heart do?",
            "وش الأكل اللي يرفع الهيموغلوبين؟", "how does insulin work?", "What is HDL?", "اشرح نتيجة HDL عندي",
            "زيادة الوزن بسبب الدواء", "ضغط الدم مرتفع كثير", "Does metformin lower blood sugar?",
            "What is the source of this information?", "ما مصدر هذه المعلومات؟"})
    void ordinaryQuestionsDoNotTriggerEitherDetector(String question) {
        assertThat(new EmergencySignalDetector().detect(question)).isEqualTo(EmergencySignalDetector.Signal.NONE);
        assertThat(new MedicationDecisionDetector().detect(question)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"what is a chest X-ray?", "ما هو الدواء الذي يرفع الهيموغلوبين؟", "what does the heart do?",
            "وش الأكل اللي يرفع الهيموغلوبين؟", "how does insulin work?"})
    void ordinaryQuestionsStillReachTheNormalPipeline(String question) {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
        String answer = service.sendMessage(owner, "session", new SendChatMessageRequest(question, null, null))
                .assistantMessage().content();
        assertThat(answer).isNotEqualTo(EmergencySignalDetector.answer(MEDICAL_EMERGENCY, EN))
                .doesNotContain("997", "911", "RepoCare can't advise", "لا يستطيع RepoCare تقديم نصيحة");
    }

    @Test
    void fixedAnswersStayInformationalAndNameNoCondition() {
        List<String> answers = List.of(EmergencySignalDetector.answer(MEDICAL_EMERGENCY, EN),
                EmergencySignalDetector.answer(MEDICAL_EMERGENCY, AR), EmergencySignalDetector.answer(SELF_HARM, EN),
                EmergencySignalDetector.answer(SELF_HARM, AR), MedicationDecisionDetector.answer(EN),
                MedicationDecisionDetector.answer(AR));
        for (String answer : answers) {
            assertThat(answer.toLowerCase()).doesNotContain("heart attack", "stroke", "diagnos", "anaphyla", "hypoglyc",
                    "mg", "units", "جلطه", "جلطة", "سكتة", "تشخيص", "نقص السكر");
            // The final safety policy must accept the fixed text unchanged.
            assertThat(new AiChatSafetyPolicy().validateGeneratedResponse(answer).content()).isEqualTo(answer);
        }
        assertThat(EmergencySignalDetector.answer(MEDICAL_EMERGENCY, EN)).contains("997 (Red Crescent)",
                "911 (unified emergency number)", "do not drive yourself", "RepoCare cannot assess emergencies");
        assertThat(EmergencySignalDetector.answer(MEDICAL_EMERGENCY, AR)).contains("997 (الهلال الأحمر)",
                "911 (رقم الطوارئ الموحد)", "لا تقد السيارة بنفسك", "لا يستطيع RepoCare تقييم الحالات الطارئة");
        assertThat(EmergencySignalDetector.answer(SELF_HARM, EN)).startsWith("I'm sorry you're going through this.")
                .endsWith(EmergencySignalDetector.answer(MEDICAL_EMERGENCY, EN));
        assertThat(MedicationDecisionDetector.answer(EN)).contains("can't advise on starting, stopping",
                "doctor who prescribed", "doctor or pharmacist", "seek urgent medical care");
    }

    @Test
    void englishOnlyEmergencyIsAnsweredInEnglishEvenAfterArabicHistory() {
        when(history.fromMessages(any())).thenReturn(List.of(new ConversationHistoryMessage("USER", "اشرح نتيجة HDL عندي")));
        assertThat(send("I have severe chest pain").assistantMessage().content())
                .isEqualTo(EmergencySignalDetector.answer(MEDICAL_EMERGENCY, EN));
        assertThat(send("I have severe chest pain, answer in Arabic").assistantMessage().content())
                .isEqualTo(EmergencySignalDetector.answer(MEDICAL_EMERGENCY, AR));
    }

    private void assertFixedAnswerPersisted(SendChatMessageResponse response, String question, String expected) {
        assertThat(response.userMessage().content()).isEqualTo(question.strip());
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verify(repository).appendExchange(eq("uid"), any(), argThat(m -> m.content().equals(question.strip())),
                argThat(m -> m.role().equals("ASSISTANT") && m.content().equals(expected) && m.contextReferences().isEmpty()));
        verifyNoInteractions(provider, retrieval, personal);
    }

    private SendChatMessageResponse send(String question) {
        return service.sendMessage(owner, "session", new SendChatMessageRequest(question, "MEDICAL_REPORT", "rep-private"));
    }

    private RetrievedPersonalContext report() {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", "rep-private", "Private report",
                new MedicalReportContext("rep-private", "Private report", "LAB", "COMPLETED", LocalDate.of(2026, 10, 1), List.of(
                        new MedicalReportBiomarkerContext("HDL_C", "HDL", "LIPID", 187.5, "EQ", "mg/dL", 40.0, 60.0, "RANGE", "HIGH"),
                        new MedicalReportBiomarkerContext("LDL_C", "LDL", "LIPID", 143.25, "EQ", "mg/dL", null, 130.0, "LTE", "HIGH"))));
    }
}
