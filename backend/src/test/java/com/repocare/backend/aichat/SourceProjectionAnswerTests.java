package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.retrieval.*;
import com.repocare.backend.aichat.dto.ContextReferenceResponse;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.aichat.dto.SendChatMessageResponse;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** REPORT_INSIGHT, SENSOR_READING and HEALTH_ALERT answers use their own projections, never the legacy path. */
class SourceProjectionAnswerTests {
    private static final String INSIGHT = "INSIGHT-SENTINEL creatinine and sodium are also abnormal; hepatic necrosis.";
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("uid-owner", null, null, true);
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final AiProvider provider = mock(AiProvider.class);
    private final AiChatPromptBuilder builder = spy(new AiChatPromptBuilder(new ObjectMapper()));
    private final AiChatMessageService service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(), history,
            new ConversationQuestionResolver(), retrieval, builder, new AiChatSafetyPolicy(), provider,
            new ResponseContextPreparationService(personal, new ObjectMapper()));
    private final Instant now = Instant.now();

    @BeforeEach
    void setup() {
        var session = new ChatSessionDocument("doc", owner.uid(), "session", "Chat", Instant.EPOCH, Instant.EPOCH, List.of(), List.of());
        when(repository.findByUidAndSessionId(owner.uid(), "session")).thenReturn(Optional.of(session));
        when(history.fromMessages(any())).thenReturn(List.of());
        when(repository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("doc", owner.uid(), "session", "Chat", Instant.EPOCH, assistant.createdAt(),
                    List.of(user, assistant), assistant.contextReferences());
        });
        when(provider.generateText(anyString(), anyString())).thenReturn("EXPLANATION-SENTINEL general education only.");
    }

    // ---- SENSOR_READING ----

    @Test
    void englishBandAnswerListsValuesWithBackendFlagsThenExplanationThenFooter() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(band()));

        var response = send("What are my latest band readings? Is my heart rate normal?", null, null);

        String date = LocalDate.ofInstant(now.minus(Duration.ofDays(2)), ZoneId.of("Asia/Riyadh"))
                .format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH));
        assertThat(response.assistantMessage().content()).isEqualTo("""
                **Your latest band readings**

                - Heart rate: 75 bpm (5 minutes ago) — within the usual adult resting range (60–100 bpm)
                - Blood oxygen (SpO2): 97%% (3 hours ago) — within the usual range (95–100%%)
                - Wrist temperature: 33.5 °C (on %s) — not classified; wrist temperature varies with the environment

                Your newest heart-rate reading looked unreliable and was not used.

                EXPLANATION-SENTINEL general education only.

                _Informational only, not a diagnosis. Discuss your results with your doctor._""".formatted(date));
        assertThat(response.assistantMessage().contextReferences()).containsExactly(
                new ContextReferenceResponse("SENSOR_READING", "latestSensorReadings", "Latest sensor readings"));
        var system = ArgumentCaptor.forClass(String.class);
        var user = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(system.capture(), user.capture());
        // Q2b: minimized values with backend range flags reach the model; identifiers and unreliable readings never do.
        assertThat(user.getValue()).contains("BAND_READINGS", "\"answerLanguage\":\"EN\"", "Is my heart rate normal?",
                        "{\"type\":\"HEART_RATE\",\"value\":75.0,\"unit\":\"bpm\",\"recorded\":\"5 minutes ago\",\"typicalRange\":\"WITHIN\",\"typicalRangeMin\":60.0,\"typicalRangeMax\":100.0}",
                        "\"type\":\"WRIST_TEMPERATURE\",\"value\":33.5", "\"typicalRange\":\"NOT_CLASSIFIED\"")
                .doesNotContain("190", "DEVICE-SENTINEL", "latestSensorReadings", "uid-owner", "SUSPECT", "deviceId", "bodyTemperature");
        assertThat(system.getValue()).contains("Use the flag exactly and never compute your own classification",
                "not body or core temperature", "RepoCare AI Chat is informational only.",
                "Never claim the user has no results");
    }

    @Test
    void arabicBandQuestionIsAnsweredInArabic() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(band()));
        String answer = send("وش آخر قراءات السوار حقي؟ نبضي طبيعي؟", null, null).assistantMessage().content();
        assertThat(answer).startsWith("**آخر قراءات السوار**")
                .contains("- معدل النبض: ⁦75 bpm⁩ (قبل 5 دقائق) — ضمن المعدل المعتاد للبالغين أثناء الراحة", "- حرارة الرسغ:",
                        "بدت أحدث قراءة لمعدل النبض غير موثوقة ولم تُستخدم.")
                .endsWith("_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._")
                .doesNotContain("190", "Heart rate", "body temperature");
        verify(provider).generateText(anyString(), org.mockito.ArgumentMatchers.contains("\"answerLanguage\":\"AR\""));
    }

    @Test
    void noValidBandReadingsGetAFixedAnswerWithoutAProviderCall() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(RetrievedPersonalContext.available("SENSOR_READING",
                "latestSensorReadings", "Latest sensor readings", new SensorReadingsContext(List.of(
                        new SensorReadingContext("heartRate", 190.0, "bpm", "SUSPECT", "Band", now))))));
        var response = send("What are my latest band readings?", "SENSOR_READING", null);
        assertThat(response.assistantMessage().content()).isEqualTo("No recent valid readings from your band yet.");
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verifyNoInteractions(provider);
    }

    // ---- HEALTH_ALERT ----

    @Test
    void arabicAlertQuestionGetsALocalizedListWithoutRawSeverityAndAShortExplanation() {
        var alerts = List.of(
                new HealthAlertContext("alert-1", "Medical report needs attention", "2 results in this report are outside their reference ranges.",
                        "MEDIUM", "MEDICAL_REPORT", "rep-1", "UNREAD", now, "ABNORMAL_BIOMARKER", LocalDate.of(2026, 11, 2)),
                new HealthAlertContext("alert-2", "Report processing failed", "We couldn't process this medical report. You can try again.",
                        "HIGH", "MEDICAL_REPORT", "rep-2", "READ", now.minusSeconds(60), "REPORT_PROCESSING_FAILED", null));
        when(retrieval.retrieve(any())).thenReturn(personalOnly(RetrievedPersonalContext.available("HEALTH_ALERT", "healthAlerts",
                "Active health alerts", alerts)));

        String answer = send("عندي تنبيهات صحية؟", null, null).assistantMessage().content();

        assertThat(answer).startsWith("**تنبيهاتك الصحية النشطة**")
                .contains("- **تقرير طبي يحتاج انتباهًا** — يحتاج انتباهًا. نتيجتان في هذا التقرير خارج المرجع.",
                        "تاريخ التقرير ⁦2026-11-02⁩", "- **تعذرت معالجة التقرير** — مهم.",
                        "EXPLANATION-SENTINEL", "_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._")
                .doesNotContain("MEDIUM", "HIGH", "Stored health alert", "Medical report needs attention", "severity");
        var user = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(org.mockito.ArgumentMatchers.contains("active RepoCare health alerts"), user.capture());
        assertThat(user.getValue()).contains("HEALTH_ALERTS", "\"shownAlertCount\":2", "\"answerLanguage\":\"AR\"")
                .doesNotContain("Medical report needs attention", "outside", "rep-1", "alert-1", "2026-11-02", "MEDIUM");
    }

    @Test
    void noActiveAlertsGetAFixedAnswer() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(RetrievedPersonalContext.available("HEALTH_ALERT", "healthAlerts",
                "Active health alerts", List.of())));
        assertThat(send("List my alerts", "HEALTH_ALERT", null).assistantMessage().content())
                .isEqualTo("You have no active health alerts right now.");
        verifyNoInteractions(provider);
    }

    // ---- REPORT_INSIGHT ----

    @Test
    void insightQuestionFocusesOnTheNamedBiomarkerOfTheOwnedReportAndNeverEchoesInsightText() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID, List.of(report()), List.of(mayo())));
        when(provider.generateText(anyString(), anyString()))
                .thenReturn("{\"claims\":[],\"explanation\":\"ALT is an enzyme found mainly in the liver.\"}");
        String question = "Please explain the following information about Alanine Aminotransferase from my medical report in more detail: " + INSIGHT;

        var response = send(question, "REPORT_INSIGHT", "rep-owned");

        var request = ArgumentCaptor.forClass(RetrievalRequest.class);
        verify(retrieval).retrieve(request.capture());
        assertThat(request.getValue().contextType()).isEqualTo("MEDICAL_REPORT");
        assertThat(request.getValue().contextId()).isEqualTo("rep-owned");
        assertThat(request.getValue().question()).isEqualTo("Please explain Alanine Aminotransferase in my medical report in more detail.");
        String answer = response.assistantMessage().content();
        assertThat(answer).contains("62 U/L", "ALT is an enzyme found mainly in the liver.")
                .doesNotContain("INSIGHT-SENTINEL", "hepatic necrosis", "1.4", "131", "Creatinine", "Sodium");
        assertThat(response.userMessage().content()).isEqualTo(question);
        assertThat(response.assistantMessage().contextReferences()).containsExactly(
                new ContextReferenceResponse("MEDICAL_REPORT", "rep-owned", "Owned report"));
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(anyString(), prompt.capture());
        assertThat(prompt.getValue()).contains("\"ALT\"").doesNotContain("INSIGHT-SENTINEL", "hepatic necrosis",
                "CREATININE", "SODIUM", "1.4", "131");
    }

    @Test
    void arabicInsightQuestionIsAnsweredInArabicForTheNamedBiomarkerOnly() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID, List.of(report()), List.of(mayo())));
        when(provider.generateText(anyString(), anyString())).thenReturn("{\"claims\":[],\"explanation\":\"الكرياتينين ناتج طبيعي لنشاط العضلات.\"}");
        String answer = send("اشرح لي بشكل أوسع المعلومة التالية عن Creatinine الموجودة في تقريري الطبي: " + INSIGHT,
                "REPORT_INSIGHT", "rep-owned").assistantMessage().content();
        assertThat(answer).contains("1.4", "الكرياتينين ناتج طبيعي").doesNotContain("62", "131", "INSIGHT-SENTINEL");
        verify(provider).generateText(anyString(), org.mockito.ArgumentMatchers.contains("\"answerLanguage\":\"AR\""));
    }

    @Test
    void insightQuestionNamingNoBiomarkerSummarizesTheOwnedReportWithAbnormalResultsFirst() {
        when(personal.retrieveMedicalReport(owner, "rep-owned")).thenReturn(report());
        when(provider.generateText(anyString(), anyString())).thenReturn("{\"claims\":[],\"explanation\":\"Overview.\"}");
        String answer = send("وش معنى النتائج", "REPORT_INSIGHT", "rep-owned").assistantMessage().content();
        assertThat(answer).startsWith("**الخلاصة:**").contains("**نتائج خارج المرجع**", "Overview.");
        assertThat(answer.indexOf("**نتائج خارج المرجع**")).isLessThan(answer.indexOf("Overview."));
        verify(personal).retrieveMedicalReport(owner, "rep-owned");
        verifyNoInteractions(retrieval);
    }

    @Test
    void anotherUsersReportIdIsNotFoundAndNothingIsPersisted() {
        when(personal.retrieveMedicalReport(owner, "someone-elses-report"))
                .thenThrow(new ResourceNotFoundException("Medical report not found."));
        assertThatThrownBy(() -> send("explain these insights", "REPORT_INSIGHT", "someone-elses-report"))
                .isInstanceOf(ResourceNotFoundException.class);
        when(retrieval.retrieve(any())).thenThrow(new ResourceNotFoundException("Medical report not found."));
        assertThatThrownBy(() -> send("Please explain the following information about ALT from my medical report in more detail: x",
                "REPORT_INSIGHT", "someone-elses-report")).isInstanceOf(ResourceNotFoundException.class);
        verify(repository, never()).appendExchange(any(), any(), any(), any());
        verifyNoInteractions(provider);
    }

    @Test
    void aReportInsightContextThatStillReachesPreparationFailsClosedInsteadOfUsingLegacy() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID, List.of(RetrievedPersonalContext.available(
                "REPORT_INSIGHT", "rep-owned", "Report insight", "unprojected insight payload")),
                List.of(mayo())));
        assertThatThrownBy(() -> send("Explain my report insight", null, null)).isInstanceOf(AiProviderException.class);
        verify(repository, never()).appendExchange(any(), any(), any(), any());
        verifyNoInteractions(provider);
    }

    private SendChatMessageResponse send(String question, String type, String id) {
        return service.sendMessage(owner, "session", new SendChatMessageRequest(question, type, id));
    }

    private RetrievalResult personalOnly(RetrievedPersonalContext context) {
        return new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(context), List.of());
    }

    private RetrievedPersonalContext band() {
        return RetrievedPersonalContext.available("SENSOR_READING", "latestSensorReadings", "Latest sensor readings",
                new SensorReadingsContext(List.of(
                        new SensorReadingContext("heartRate", 190.0, "bpm", "SUSPECT", "DEVICE-SENTINEL", now.minusSeconds(60)),
                        new SensorReadingContext("heartRate", 75.0, "bpm", "VALID", "DEVICE-SENTINEL", now.minusSeconds(310)),
                        new SensorReadingContext("spo2", 97.0, "percent", "VALID", "DEVICE-SENTINEL", now.minus(Duration.ofHours(3)).minusSeconds(600)),
                        new SensorReadingContext("bodyTemperature", 33.5, "celsius", "VALID", "DEVICE-SENTINEL", now.minus(Duration.ofDays(2))))));
    }

    private RetrievedPersonalContext report() {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", "rep-owned", "Owned report",
                new MedicalReportContext("rep-owned", "Owned report", "LAB", "COMPLETED", LocalDate.of(2026, 11, 1), List.of(
                        new MedicalReportBiomarkerContext("ALT", "ALT", "LIVER", 62.0, "EQ", "U/L", 7.0, 56.0, "RANGE", "HIGH"),
                        new MedicalReportBiomarkerContext("CREATININE", "Creatinine", "KIDNEY", 1.4, "EQ", "mg/dL", 0.6, 1.2, "RANGE", "HIGH"),
                        new MedicalReportBiomarkerContext("SODIUM", "Sodium", "ELECTROLYTES", 131.0, "EQ", "mmol/L", 135.0, 145.0, "RANGE", "LOW"))));
    }

    private MayoKnowledgeSearchResult mayo() {
        return new MayoKnowledgeSearchResult("chunk", "MAYO", MayoSourceDocument.STANDARD, "v1", "ALT", "ALT",
                "Interpretation", 1, 1, 1, "ALT", "LIVER", "Mayo reference text", "hash", 0.5);
    }
}
