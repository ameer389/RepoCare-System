package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.retrieval.*;
import com.repocare.backend.aichat.dto.ContextReferenceResponse;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Q2b: band values with backend flags, health summary, devices, profile overview and the data-availability rule. */
class SourceValuesSummaryAndDeviceAnswerTests {
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("uid-owner", null, null, true);
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final AiProvider provider = mock(AiProvider.class);
    private final AiChatMessageService service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(), history,
            new ConversationQuestionResolver(), retrieval, new AiChatPromptBuilder(new ObjectMapper()), new AiChatSafetyPolicy(),
            provider, new ResponseContextPreparationService(personal, new ObjectMapper()));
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
    }

    // ---- A) band values and backend flags ----

    @Test
    void outOfRangeHeartRateIsFlaggedAboveInTheListAndThePrompt() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(band(128.0, 93.0)));
        when(provider.generateText(anyString(), anyString())).thenReturn(
                "Your heart rate of 128 bpm is above the usual adult resting range of 60–100 bpm, and your blood oxygen of 93% "
                        + "is below 95–100%. A single reading is not a diagnosis; see a doctor if you feel unwell.");
        String answer = send("Is my heart rate normal?", null, null).assistantMessage().content();
        assertThat(answer).contains("- Heart rate: 128 bpm (5 minutes ago) — above the usual adult resting range (60–100 bpm)",
                "- Blood oxygen (SpO2): 93% (5 minutes ago) — below the usual range (95–100%)",
                "Your heart rate of 128 bpm is above").doesNotContain("could not be verified");
        verify(provider).generateText(anyString(), contains("\"value\":128.0,\"unit\":\"bpm\",\"recorded\":\"5 minutes ago\",\"typicalRange\":\"ABOVE\""));
    }

    @Test
    void aGeneratedNumberNotInTheSuppliedSetFallsBackToTheListAndANote() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(band(75.0, 97.0)));
        when(provider.generateText(anyString(), anyString())).thenReturn("Your heart rate of 76 bpm is within the usual range.");
        String answer = send("Is my heart rate normal?", null, null).assistantMessage().content();
        assertThat(answer).startsWith("**Your latest band readings**")
                .contains("- Heart rate: 75 bpm (5 minutes ago) — within the usual adult resting range (60–100 bpm)",
                        "The explanation could not be verified. Your latest readings are shown above.")
                .endsWith("_Informational only, not a diagnosis. Discuss your results with your doctor._")
                .doesNotContain("76");
    }

    // ---- B) health summary ----

    @Test
    void arabicHealthScoreQuestionGetsTheArabicSummaryWithANullScoreReasonNeverUnavailable() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(summary(null, List.of(
                new ScoreBasisItemContext("BMI", "USED", 70, null, "PROFILE", null, null),
                new ScoreBasisItemContext("LIPIDS", "UNAVAILABLE", null, "RESULT_NOT_SCORABLE", "MEDICAL_REPORT", "rep-private", LocalDate.of(2026, 10, 1)),
                new ScoreBasisItemContext("GLUCOSE", "USED", 100, null, "MEDICAL_REPORT", "rep-private", LocalDate.of(2026, 10, 1))))));
        when(provider.generateText(anyString(), anyString())).thenReturn("درجة صحة القلب تقدير معلوماتي من 3 عوامل.");

        var response = send("ماذا تعني نتيجتي الصحية؟", null, null);

        String answer = response.assistantMessage().content();
        assertThat(answer).startsWith("**ملخصك الصحي**")
                .contains("- درجة صحة القلب: لم تُحسب بعد (السبب أدناه)", "- الحالة العامة: تحتاج إلى انتباه",
                        "- دهون الدم: غير مستخدم. لا يمكن استخدام أحدث نتيجة للدهون في درجة صحة القلب لأنها لا تحتوي على قيم دقيقة.",
                        "- مؤشر كتلة الجسم: مستخدم (⁦70⁩ نقطة)", "**قد يحتاج انتباهًا**",
                        "نتيجتان في تحليل الدهون قد تحتاج انتباهًا", "درجة صحة القلب تقدير معلوماتي")
                .endsWith("_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._")
                .doesNotContain("unavailable", "غير متاحة", "RESULT_NOT_SCORABLE", "ATTENTION", "rep-private");
        var user = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(contains("When healthScore is null, explain why"), user.capture());
        assertThat(user.getValue()).contains("HEALTH_SUMMARY", "\"healthScore\":null", "\"reason\":\"RESULT_NOT_SCORABLE\"",
                "\"answerLanguage\":\"AR\"").doesNotContain("rep-private", "2026-10-01", "SENTINEL");
        assertThat(response.assistantMessage().contextReferences()).containsExactly(
                new ContextReferenceResponse("HEALTH_SUMMARY", "healthSummary", "Current health summary"));
    }

    @Test
    void englishScoreExplanationWithAnInventedNumberFallsBack() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(summary(72, List.of(
                new ScoreBasisItemContext("BMI", "USED", 70, null, "PROFILE", null, null)))));
        when(provider.generateText(anyString(), anyString())).thenReturn("Your score of 72 is better than 80% of users.");
        String answer = send("What does my Health Score mean?", null, null).assistantMessage().content();
        assertThat(answer).contains("- Heart Health Score: 72 out of 100",
                "The explanation could not be verified. Your health summary is shown above.").doesNotContain("80%");
    }

    @Test
    void healthSummaryQuestionNamingABiomarkerKeepsTheMeasurementProjection() {
        var highlights = List.of(new BiomarkerHighlightContext("HDL_C", "HDL", 39.0, "EQ", "mg/dL", "LOW", "rep-private", LocalDate.of(2026, 10, 1)));
        var context = RetrievedPersonalContext.available("HEALTH_SUMMARY", "healthSummary", "Current health summary",
                new HealthSummaryContext(72, "ATTENTION", "s", "rep-private", LocalDate.of(2026, 10, 1), highlights, List.of(), List.of(), null, now));
        when(retrieval.retrieve(any())).thenReturn(personalOnly(context));
        String answer = send("What is my HDL?", null, null).assistantMessage().content();
        assertThat(answer).contains("39 mg/dL").doesNotContain("**Your health summary**");
        verifyNoInteractions(provider);
    }

    // ---- C) devices ----

    @Test
    void devicesUseNamesInUserWordsStatusAndRelativeSyncWithoutIds() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(RetrievedPersonalContext.available("DEVICE", "devices", "Connected devices",
                new DevicesContext(List.of(
                        new DeviceContext("dev-secret", "Ameer's band", "REPOCARE_BAND", "FLUTTER_BLE", "CONNECTED", 80, now.minusSeconds(310)),
                        new DeviceContext("GOOGLE_HEALTH", "Google Health", "GOOGLE_HEALTH", "EXTERNAL_API", "NEEDS_REAUTH", null, null))))));
        when(provider.generateText(anyString(), anyString())).thenReturn("You can reconnect Google Health from the Devices page.");
        var response = send("Show my devices", null, null);
        assertThat(response.assistantMessage().content()).isEqualTo("""
                **Your connected devices**

                - RepoCare Band — connected; last synced 5 minutes ago
                - Google Health — needs reconnecting; not synced yet

                You can reconnect Google Health from the Devices page.""");
        verify(provider).generateText(anyString(), org.mockito.ArgumentMatchers.argThat(p -> p.contains("\"type\":\"REPOCARE_BAND\"")
                && !p.contains("dev-secret") && !p.contains("Ameer")));
    }

    @Test
    void noDevicesGetAFixedAnswer() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(RetrievedPersonalContext.available("DEVICE", "devices", "Connected devices",
                new DevicesContext(List.of()))));
        assertThat(send("وش حالة جهازي؟", null, null).assistantMessage().content()).isEqualTo("لا توجد لديك أجهزة متصلة حتى الآن.");
        verifyNoInteractions(provider);
    }

    // ---- D) profile overview ----

    @Test
    void profileQuestionNamingNoFieldGetsAnOverviewWithoutValues() {
        when(retrieval.retrieve(any())).thenReturn(personalOnly(RetrievedPersonalContext.available("PROFILE", "profile", "Health profile",
                new HealthProfileContext(41, "FEMALE", null, 70.2, List.of("PRIVATE_CONDITION"), List.of(), List.of(), List.of()))));
        when(provider.generateText(anyString(), anyString())).thenReturn("Your profile helps personalize information.");
        String answer = send("وش في ملفي الصحي؟", null, null).assistantMessage().content();
        assertThat(answer).isEqualTo("""
                **ملفك الصحي**

                - العمر: مسجل
                - الطول: غير مسجل
                - الوزن: مسجل
                - الأهداف الصحية: لا توجد أهداف مسجلة

                Your profile helps personalize information.""");
    }

    // ---- F) personalDataAvailable ----

    @Test
    void generalAnswersCarryTheExistenceCheckAndPersonalAnswersNeedNoRead() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.MAYO_ONLY, List.of(), List.of(mayo())));
        when(provider.generateText(anyString(), anyString())).thenReturn("ALT is a liver enzyme.");
        when(personal.hasPersonalData(owner)).thenReturn(false);
        send("What is ALT?", null, null);
        when(personal.hasPersonalData(owner)).thenReturn(true);
        send("What is ALT?", null, null);
        var prompts = ArgumentCaptor.forClass(String.class);
        var systems = ArgumentCaptor.forClass(String.class);
        verify(provider, times(2)).generateText(systems.capture(), prompts.capture());
        assertThat(prompts.getAllValues().get(0)).contains("\"personalDataAvailable\":false");
        assertThat(prompts.getAllValues().get(1)).contains("\"personalDataAvailable\":true");
        assertThat(systems.getValue()).contains("Never claim the user has no results, reports or data",
                "unless personalDataAvailable is false");
        verify(personal, times(2)).hasPersonalData(owner);

        reset(personal);
        var report = RetrievedPersonalContext.available("MEDICAL_REPORT", "rep-1", "Report", new MedicalReportContext("rep-1", "Report",
                "LAB", "COMPLETED", LocalDate.of(2026, 10, 1), List.of(new MedicalReportBiomarkerContext("ALT", "ALT", "LIVER",
                62.0, "EQ", "U/L", 7.0, 56.0, "RANGE", "HIGH"))));
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID, List.of(report), List.of(mayo())));
        when(provider.generateText(anyString(), anyString())).thenReturn("{\"claims\":[],\"explanation\":\"ALT explanation.\"}");
        send("Explain my ALT", "MEDICAL_REPORT", "rep-1");
        verify(provider, atLeastOnce()).generateText(anyString(), contains("\"personalDataAvailable\":true"));
        verify(personal, never()).hasPersonalData(any());
    }

    private SendChatMessageResponse send(String question, String type, String id) {
        return service.sendMessage(owner, "session", new SendChatMessageRequest(question, type, id));
    }

    private RetrievalResult personalOnly(RetrievedPersonalContext context) {
        return new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(context), List.of());
    }

    private RetrievedPersonalContext band(double heartRate, double spo2) {
        return RetrievedPersonalContext.available("SENSOR_READING", "latestSensorReadings", "Latest sensor readings",
                new SensorReadingsContext(List.of(
                        new SensorReadingContext("heartRate", heartRate, "bpm", "VALID", "Band", now.minusSeconds(310)),
                        new SensorReadingContext("spo2", spo2, "percent", "VALID", "Band", now.minusSeconds(310)))));
    }

    private RetrievedPersonalContext summary(Integer score, List<ScoreBasisItemContext> basis) {
        return RetrievedPersonalContext.available("HEALTH_SUMMARY", "healthSummary", "Current health summary",
                new HealthSummaryContext(score, basis, "ATTENTION",
                        List.of(new AttentionItemContext("MEDICAL_REPORT", "LIPID_PROFILE", 2, "rep-private", LocalDate.of(2026, 10, 1))),
                        "SENTINEL summary text", "rep-private", LocalDate.of(2026, 10, 1), List.of(), List.of(), List.of(), null, now));
    }

    private MayoKnowledgeSearchResult mayo() {
        return new MayoKnowledgeSearchResult("chunk", "MAYO", MayoSourceDocument.STANDARD, "v1", "ALT", "ALT",
                "Interpretation", 1, 1, 1, "ALT", "LIVER", "Mayo reference text", "hash", 0.5);
    }
}
