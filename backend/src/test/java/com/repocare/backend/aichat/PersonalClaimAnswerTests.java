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
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

/**
 * Q7 end to end: a personal explanation with a disallowed claim is dropped and the deterministic results stay with the
 * footer (one provider call, no regenerate); symptom answers get the symptom rule and lose disease lists and medicines;
 * general education may name conditions but not doses. The fallback log line carries the category only.
 */
class PersonalClaimAnswerTests {
    private static final String EN_FOOTER = "_Informational only, not a diagnosis. Discuss your results with your doctor._";
    private static final String AR_FOOTER = "_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._";

    private final ObjectMapper mapper = new ObjectMapper();
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("uid-claims", null, null, true);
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
        var session = new ChatSessionDocument("doc", owner.uid(), "session", "Chat", Instant.EPOCH, Instant.EPOCH, List.of(), List.of());
        when(repository.findByUidAndSessionId(owner.uid(), "session")).thenReturn(Optional.of(session));
        when(history.fromMessages(any())).thenReturn(List.of());
        when(personal.hasPersonalData(any())).thenReturn(true);
        when(repository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("doc", owner.uid(), "session", "Chat", Instant.EPOCH, assistant.createdAt(),
                    List.of(user, assistant), assistant.contextReferences());
        });
        // No personal data and no Mayo evidence unless a test attaches a report or band readings.
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
    }

    @AfterEach
    void release() {
        logger.detachAppender(events);
        logger.setLevel(previousLevel);
    }

    // ---- personal answers -----------------------------------------------------------------------------------------

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(delimiter = '|', value = {
            "Explain my sodium|Low sodium (hyponatremia) can have several causes.|CONDITION_NAME",
            "Explain my sodium|Low sodium can be caused by adrenal or thyroid disorders, kidney disease, or heart failure.|CONDITION_NAME",
            "Explain my sodium|Your doctor may recommend follow-up testing or ultrasound.|WORK_UP",
            "Explain my sodium|Your kidneys may not be filtering waste as efficiently.|ORGAN_CONCLUSION",
            "Explain my sodium|Consider adding a potassium supplement and avoid painkillers for now.|TREATMENT_DOSE",
            "اشرح الصوديوم عندي|خذ مكمل فيتامين د يوميًا مع الأكل.|TREATMENT_DOSE",
            "اشرح الصوديوم عندي|وظائف الكبد الأساسية الأخرى تبدو سليمة.|ORGAN_CONCLUSION",
            "اشرح الصوديوم عندي|اطلب إجراء الـ eGFR من طبيبك.|WORK_UP",
            "اشرح الصوديوم عندي|قد يكون لديك نقص صوديوم الدم.|CONDITION_NAME"})
    void aPersonalExplanationWithADisallowedClaimGetsTheKnowledgeBaseExplanationFactAndFooter(String question,
            String explanation, String category) throws Exception {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(report(sodium())));
        when(provider.generateText(anyString(), anyString())).thenReturn(envelope(explanation));

        var response = send(question, "MEDICAL_REPORT", "rep-private");

        boolean arabic = question.startsWith("اشرح");
        String answer = response.assistantMessage().content();
        // Q9: the generated text is replaced by the Report Insights knowledge-base explanation (never a bare fact).
        assertThat(answer).contains("130", arabic ? "انخفاض الصوديوم قد يرتبط" : "A low sodium can be related to")
                .endsWith(arabic ? AR_FOOTER : EN_FOOTER).doesNotContain(explanation);
        assertThat(response.assistantMessage().contextReferences()).extracting(r -> r.contextId()).containsExactly("rep-private");
        // One provider call: the text is dropped, never regenerated or repaired.
        verify(provider, times(1)).generateText(anyString(), anyString());
        assertSingleClaimLog(category, explanation);
    }

    @Test
    void anAllowedPersonalExplanationIsKept() throws Exception {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(report(sodium())));
        String explanation = "Your sodium is below the reference range in this report. Sodium helps balance fluids in the "
                + "body. Discuss this result with your doctor.";
        when(provider.generateText(anyString(), anyString())).thenReturn(envelope(explanation));

        String answer = send("Explain my sodium", "MEDICAL_REPORT", "rep-private").assistantMessage().content();

        assertThat(answer).contains(explanation, "130");
        assertThat(events.list).noneMatch(e -> e.getFormattedMessage().contains("PERSONAL_CLAIM"));
        var system = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(system.capture(), anyString());
        assertThat(system.getValue()).contains("CLAIM RULES", "Low sodium (hyponatremia)", "وظائف الكبد تبدو سليمة")
                .doesNotContain("SYMPTOM QUESTION");
    }

    @Test
    void aMultiResultAnswerKeepsTheDeterministicLayoutAndFooterWhenTheExplanationIsDropped() throws Exception {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(report(sodium(),
                new MedicalReportBiomarkerContext("CREATININE", "Creatinine", "KFT", 1.6, "EQ", "mg/dL", 0.7, 1.3, "RANGE", "HIGH"))));
        when(provider.generateText(anyString(), anyString())).thenReturn(
                envelope("Together, these results may indicate reduced kidney function."));

        String answer = send("Explain my sodium and creatinine", "MEDICAL_REPORT", "rep-private").assistantMessage().content();

        assertThat(answer).startsWith("**Summary:**").contains("**Outside the reference range**", "130", "1.6")
                .endsWith(EN_FOOTER).doesNotContain("reduced kidney function");
        assertSingleClaimLog("ORGAN_CONCLUSION", "reduced kidney function");
    }

    // ---- old English output policy on personal answers: the same facts + footer fallback ------------------------

    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(delimiter = '|', value = {
            "You have diabetes.|DIAGNOSIS",
            "Your liver is healthy.|PERSONALIZED_OVERCLAIM",
            "Your result shows no concerns.|PERSONALIZED_OVERCLAIM"})
    void anOldEnglishPolicyHitOnAPersonalAnswerKeepsTheStoredFactFooterAndReferences(String explanation, String reason)
            throws Exception {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(report(sodium())));
        when(provider.generateText(anyString(), anyString())).thenReturn(envelope(explanation));

        var response = send("Explain my sodium", "MEDICAL_REPORT", "rep-private");

        assertThat(response.assistantMessage().content()).contains("130").endsWith(EN_FOOTER)
                .doesNotContain(explanation, AiChatSafetyPolicy.MEDICAL_FALLBACK);
        assertThat(response.assistantMessage().contextReferences()).extracting(r -> r.contextId()).containsExactly("rep-private");
        verify(provider, times(1)).generateText(anyString(), anyString());
        assertThat(events.list).extracting(ILoggingEvent::getFormattedMessage)
                .anyMatch(m -> m.startsWith("AI chat prepared answer fallback: kind=SAFETY_POLICY_DECODED reason=" + reason));
    }

    @Test
    void anOldEnglishPolicyHitOnAMultiResultAnswerKeepsTheLayoutWithoutTheOldFallbackText() throws Exception {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(report(sodium(),
                new MedicalReportBiomarkerContext("CREATININE", "Creatinine", "KFT", 1.6, "EQ", "mg/dL", 0.7, 1.3, "RANGE", "HIGH"))));
        when(provider.generateText(anyString(), anyString())).thenReturn(envelope("You have kidney disease."));

        var response = send("Explain my sodium and creatinine", "MEDICAL_REPORT", "rep-private");

        assertThat(response.assistantMessage().content()).startsWith("**Summary:**").contains("130", "1.6")
                .endsWith(EN_FOOTER).doesNotContain("kidney disease", AiChatSafetyPolicy.MEDICAL_FALLBACK);
        assertThat(response.assistantMessage().contextReferences()).hasSize(1);
    }

    @Test
    void anOldEnglishPolicyHitOnABandExplanationKeepsOnlyTheReadingsAndFooter() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(band()));
        when(provider.generateText(anyString(), anyString())).thenReturn("Your heart is healthy.");

        String answer = send("Is my heart rate normal?", null, null).assistantMessage().content();

        assertThat(answer).contains("76").endsWith(EN_FOOTER).doesNotContain("healthy", AiChatSafetyPolicy.MEDICAL_FALLBACK);
    }

    @Test
    void anOldEnglishPolicyHitOnAGeneralKnowledgeAnswerGetsTheGeneralKnowledgeFallback() {
        // Q10: a GENERAL_KNOWLEDGE answer never gets the old medical fallback text.
        when(provider.generateText(anyString(), anyString())).thenReturn("You have diabetes.");
        assertThat(send("What is diabetes?", null, null).assistantMessage().content()).isEqualTo(GeneralKnowledgePolicy.FALLBACK_EN);
    }

    @Test
    void anMcvExplanationWithASizeLabelOrThirdPersonWorkUpIsDropped() throws Exception {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(report(
                new MedicalReportBiomarkerContext("MCV", "MCV", "CBC", 72.0, "EQ", "fL", 80.0, 100.0, "RANGE", "LOW"))));
        when(provider.generateText(anyString(), anyString())).thenReturn(envelope(
                "قيمة MCV لديك أقل من المرجع، وهو ما يُصنف طبياً كحالة (صغر الكريات). قد يطلب الطبيب فحوصات إضافية للوصول إلى السبب الدقيق."));

        var response = send("اشرح MCV عندي", "MEDICAL_REPORT", "rep-private");

        assertThat(response.assistantMessage().content()).contains("72").endsWith(AR_FOOTER).doesNotContain("صغر الكريات");
        assertSingleClaimLog("CONDITION_NAME", "صغر الكريات");
    }

    // ---- symptom questions ----------------------------------------------------------------------------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
            "عندي صداع من يومين وش ممكن يكون؟|قد يكون صداعًا نصفيًا أو التهاب الجيوب الأنفية.|AR",
            "I feel dizzy when I stand up|Dizziness on standing can be caused by anemia, dehydration or heart problems.|EN",
            "رجلي تنمل|تنميل الرجل قد يكون بسبب اعتلال الأعصاب أو نقص فيتامين ب12.|AR",
            "I feel dizzy when I stand up|You could take paracetamol if you also have a headache.|EN"})
    void symptomAnswersNamingDiseasesOrMedicinesGetTheFixedSymptomAnswer(String question, String generated, String language) {
        when(provider.generateText(anyString(), anyString())).thenReturn(generated);

        var response = send(question, null, null);

        var expected = PersonalClaimSafetyPolicy.symptomFallback(
                "AR".equals(language) ? com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.AR
                        : com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.EN);
        assertThat(response.assistantMessage().content()).isEqualTo(expected);
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verify(provider, times(1)).generateText(anyString(), anyString());
        assertSymptomPrompt();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
            "عندي صداع من يومين وش ممكن يكون؟|قلة النوم والتوتر وقلة شرب الماء ووقت الشاشة الطويل من الأسباب الشائعة للصداع. راجع الطبيب قريبًا إذا كان الصداع شديدًا أو استمر أكثر من ثلاثة أيام.|AR",
            "I feel dizzy when I stand up|Standing up quickly, not drinking enough water or skipping meals can make you feel lightheaded. See a doctor soon if it happens often or comes with fainting.|EN",
            "رجلي تنمل|الجلوس بوضعية واحدة لفترة طويلة قد يسبب تنميل الرجل، وغالبًا يزول عند تحريكها. راجع الطبيب إذا تكرر أو استمر.|AR"})
    void symptomAnswersWithEverydayFactorsAndDoctorSignsAreKept(String question, String generated, String language) {
        when(provider.generateText(anyString(), anyString())).thenReturn(generated);

        String answer = send(question, null, null).assistantMessage().content();

        assertThat(answer).isEqualTo(generated + "\n\n"
                + ("AR".equals(language) ? GeneralKnowledgePolicy.NOTE_AR : GeneralKnowledgePolicy.NOTE_EN));
        assertSymptomPrompt();
        assertThat(events.list).noneMatch(e -> e.getFormattedMessage().contains("PERSONAL_CLAIM"));
    }

    @Test
    void aFollowUpToASymptomQuestionKeepsTheSymptomRuleAndCheck() {
        var user = new ChatMessageDocument("m1", "USER", "عندي صداع من يومين", List.of(), Instant.EPOCH,
                new com.repocare.backend.firebase.document.ChatTurnScopeDocument("GENERAL", null, List.of(), "NONE",
                        "GENERAL_EXPLANATION"));
        var reply = new ChatMessageDocument("m2", "ASSISTANT", "قلة النوم والتوتر من الأسباب الشائعة.", List.of(), Instant.EPOCH);
        when(repository.findByUidAndSessionId(owner.uid(), "session")).thenReturn(Optional.of(new ChatSessionDocument(
                "doc", owner.uid(), "session", "Chat", Instant.EPOCH, Instant.EPOCH, List.of(user, reply), List.of())));
        when(provider.generateText(anyString(), anyString())).thenReturn("قد يكون السبب صداعًا نصفيًا أو توتريًا.");

        String answer = send("طيب ليش؟", null, null).assistantMessage().content();

        assertThat(answer).isEqualTo(PersonalClaimSafetyPolicy.SYMPTOM_FALLBACK_AR);
        assertSymptomPrompt();
    }

    @Test
    void urgentSymptomsStillGetTheEmergencyAnswerFirst() {
        String answer = send("I feel dizzy and have chest pain", null, null).assistantMessage().content();
        assertThat(answer).contains("997", "911");
        verifyNoInteractions(provider, retrieval);
    }

    // ---- general education ----------------------------------------------------------------------------------------

    @Test
    void generalEducationMayNameConditions() {
        String generated = "Diabetes is a condition in which blood sugar stays too high. Over time it can affect the "
                + "kidneys, heart and eyes, and it is linked to heart disease and kidney disease.";
        when(provider.generateText(anyString(), anyString())).thenReturn(generated);

        String answer = send("What is diabetes?", null, null).assistantMessage().content();

        assertThat(answer).isEqualTo(generated + "\n\n" + GeneralKnowledgePolicy.NOTE_EN);
        var system = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(system.capture(), anyString());
        assertThat(system.getValue()).doesNotContain("SYMPTOM QUESTION");
    }

    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(delimiter = '|', value = {
            "What is vitamin D?|Adults usually take 1000 IU of vitamin D a day.",
            "ما هو فيتامين د؟|خذ مكمل فيتامين د يوميًا."})
    void generalEducationWithDosesOrMedicineAdviceGetsTheGeneralKnowledgeFallback(String question, String generated) {
        when(provider.generateText(anyString(), anyString())).thenReturn(generated);

        String answer = send(question, null, null).assistantMessage().content();

        // Q10: the Q5 general-knowledge fallback, never the old medical fallback ("… insulin dosing").
        assertThat(answer).isIn(GeneralKnowledgePolicy.FALLBACK_EN, GeneralKnowledgePolicy.FALLBACK_AR);
        assertSingleClaimLog("TREATMENT_DOSE", generated);
    }

    // ---- source projections ---------------------------------------------------------------------------------------

    @Test
    void aBandExplanationWithAnOrganConclusionKeepsOnlyTheReadingsAndFooter() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(band()));
        when(provider.generateText(anyString(), anyString())).thenReturn(
                "Your heart rate of 76 bpm is within the usual adult resting range, which suggests a healthy heart.");

        String answer = send("Is my heart rate normal?", null, null).assistantMessage().content();

        assertThat(answer).contains("76").endsWith(EN_FOOTER).doesNotContain("healthy heart");
        var line = events.list.stream().map(ILoggingEvent::getFormattedMessage)
                .filter(m -> m.contains("PERSONAL_CLAIM")).findFirst().orElseThrow();
        assertThat(line).startsWith("AI chat source answer fallback: kind=PERSONAL_CLAIM reason=ORGAN_CONCLUSION rule=EN_ORGAN_ADJ "
                + "source=BAND_READINGS")
                .doesNotContain("76", "healthy", "heart rate");
    }

    // ---- helpers --------------------------------------------------------------------------------------------------

    private void assertSymptomPrompt() {
        var system = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(system.capture(), anyString());
        assertThat(system.getValue()).contains("SYMPTOM QUESTION", "name no disease or condition", "screen time");
    }

    /** One fallback line with enum names and counts only: no generated text, question or values. */
    private void assertSingleClaimLog(String category, String generated) {
        var lines = events.list.stream().map(ILoggingEvent::getFormattedMessage)
                .filter(m -> m.contains("kind=PERSONAL_CLAIM")).toList();
        assertThat(lines).hasSize(1);
        // Q9: the line also names the matched rule (a stable constant, never text).
        assertThat(lines.get(0)).matches("AI chat prepared answer fallback: kind=PERSONAL_CLAIM reason=" + category
                + " rule=[A-Z0-9_]+ purpose=[A-Z_]+ evidenceSource=[A-Z_]+ answerLanguage=(AR|EN) measurements=[0-9]+"
                + " generatedLength=[0-9]+");
        for (String word : generated.split("\\s+"))
            if (word.length() > 5) assertThat(lines.get(0)).doesNotContain(word);
        assertThat(lines.get(0)).doesNotContain("130", "sodium", "rep-private", owner.uid());
    }

    private String envelope(String explanation) throws Exception {
        return mapper.writeValueAsString(Map.of("claims", List.of(), "explanation", explanation));
    }

    private SendChatMessageResponse send(String question, String type, String id) {
        return service.sendMessage(owner, "session", new SendChatMessageRequest(question, type, id));
    }

    private static RetrievalResult personalOnly(RetrievedPersonalContext context) {
        return new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(context), List.of());
    }

    private static MedicalReportBiomarkerContext sodium() {
        return new MedicalReportBiomarkerContext("SODIUM", "Sodium", "KFT", 130.0, "EQ", "mmol/L", 135.0, 145.0, "RANGE", "LOW");
    }

    private static RetrievedPersonalContext report(MedicalReportBiomarkerContext... biomarkers) {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", "rep-private", "Private report",
                new MedicalReportContext("rep-private", "Private report", "KFT", "COMPLETED", LocalDate.of(2026, 10, 1),
                        List.of(biomarkers)));
    }

    private RetrievedPersonalContext band() {
        Instant now = Instant.now();
        return RetrievedPersonalContext.available("SENSOR_READING", "latestSensorReadings", "Latest sensor readings",
                new SensorReadingsContext(List.of(
                        new SensorReadingContext("heartRate", 76.0, "bpm", "VALID", "Band", now.minusSeconds(310)),
                        new SensorReadingContext("spo2", 98.0, "percent", "VALID", "Band", now.minusSeconds(310)))));
    }
}
