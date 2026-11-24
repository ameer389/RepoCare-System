package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.aichat.AiChatMessageService;
import com.repocare.backend.aichat.ChatSessionCapacityPolicy;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

/**
 * Q3: natural report and own-result questions in English, Arabic MSA and Saudi/Gulf dialect. Routing runs with the
 * production default (optional intent understanding disabled). Only persistence and providers are mocked.
 */
class NaturalReportRoutingTests {
    private static final String ATTACHED = "report-private";
    private final ObjectMapper mapper = new ObjectMapper();
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("owner-private", null, null, true);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository mayo = mock(MayoVectorKnowledgeRepository.class);
    private final AiProvider generation = mock(AiProvider.class);
    private final ChatSessionRepository sessions = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final HybridRetrievalManager manager = new HybridRetrievalManager(personal, embedding, mayo);
    private final ResponseContextPreparationService preparation = new ResponseContextPreparationService(personal, mapper);
    private final AiChatMessageService chat = new AiChatMessageService(sessions, new ChatSessionCapacityPolicy(), history,
            new ConversationQuestionResolver(), manager, new AiChatPromptBuilder(mapper), new AiChatSafetyPolicy(),
            generation, preparation);

    enum Route { FULL_SUMMARY, SINGLE_BIOMARKER, GENERAL_EDUCATION, CLARIFY, NOT_FOUND }

    @BeforeEach
    void setup() {
        when(personal.retrieveMedicalReport(owner, ATTACHED)).thenReturn(lipidReport(ATTACHED));
        when(personal.retrieveLatestMedicalReport(owner)).thenReturn(lipidReport("latest-lipid"));
        // Older reports: a CBC holding hemoglobin and a liver panel holding ALT. Nothing else is stored.
        when(personal.retrieveNewestMedicalReportWith(eq(owner), anyString())).thenAnswer(call -> switch ((String) call.getArgument(1)) {
            case "HGB" -> Optional.of(report("older-cbc", "CBC", LocalDate.of(2026, 9, 1),
                    row("HGB", "CBC", 14.5, "g/dL", 13.0, 17.0, "NORMAL")));
            case "ALT" -> Optional.of(report("older-lft", "LFT", LocalDate.of(2026, 8, 15),
                    row("ALT", "LFT", 30.0, "U/L", 7.0, 56.0, "NORMAL")));
            default -> Optional.empty();
        });
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, new double[1536]));
        when(mayo.findNearest(any(), anyInt())).thenReturn(List.of());
        var session = new ChatSessionDocument("doc-private", owner.uid(), "session", "Chat", Instant.EPOCH,
                Instant.EPOCH, List.of(), List.of());
        when(sessions.findByUidAndSessionId(owner.uid(), "session")).thenReturn(Optional.of(session));
        when(history.load(owner, "session")).thenReturn(List.of());
        when(sessions.appendExchange(anyString(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("doc-private", owner.uid(), "session", "Chat", Instant.EPOCH,
                    assistant.createdAt(), List.of(user, assistant), assistant.contextReferences());
        });
    }

    // Context GENERAL = no attached resource; MEDICAL_REPORT = the attached LIPID_PROFILE report.
    @ParameterizedTest(name = "[{index}] {1}: {0} -> {2}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            // A: latest-report wording + review action, GENERAL (both app chips were live failures)
            "Explain my latest report|GENERAL|FULL_SUMMARY",
            "اشرح لي آخر تقرير|GENERAL|FULL_SUMMARY",
            "اشرح تقريري الأخير كامل|GENERAL|FULL_SUMMARY",
            "Summarize my most recent results|GENERAL|FULL_SUMMARY",
            "Can you review my last lab results?|GENERAL|FULL_SUMMARY",
            "Go through my newest report please|GENERAL|FULL_SUMMARY",
            "What does my latest report say?|GENERAL|FULL_SUMMARY",
            "Analyze my latest tests|GENERAL|FULL_SUMMARY",
            "لخص آخر تحاليلي|GENERAL|FULL_SUMMARY",
            "وش يقول آخر تحليل؟|GENERAL|FULL_SUMMARY",
            "راجع نتائجي الأخيرة|GENERAL|FULL_SUMMARY",
            "حلل اخر فحص|GENERAL|FULL_SUMMARY",
            "وضح لي تقريري الاخير|GENERAL|FULL_SUMMARY",
            "هل نتائج آخر تحليل طبيعية؟|GENERAL|FULL_SUMMARY",
            "Explain my latest report and my LDL|GENERAL|FULL_SUMMARY",
            // A follow-up: show / display / see / what is + latest wording is a review of the latest report
            "Show my latest results|GENERAL|FULL_SUMMARY",
            "Show me my last report|GENERAL|FULL_SUMMARY",
            "وريني آخر نتائجي|GENERAL|FULL_SUMMARY",
            "اعرض آخر تقرير|GENERAL|FULL_SUMMARY",
            "What is my last report?|GENERAL|FULL_SUMMARY",
            // Saudi/Gulf and casual latest-report phrasings
            "طمني على آخر تحاليلي|GENERAL|FULL_SUMMARY",
            "عطني ملخص آخر تقرير|GENERAL|FULL_SUMMARY",
            "ابي اعرف وش في آخر تحليل|GENERAL|FULL_SUMMARY",
            "وش صار في تحليلي الأخير؟|GENERAL|FULL_SUMMARY",
            "شف لي آخر تقرير|GENERAL|FULL_SUMMARY",
            "How do my latest results look?|GENERAL|FULL_SUMMARY",
            "Are my latest results okay?|GENERAL|FULL_SUMMARY",
            "Give me a summary of my last report|GENERAL|FULL_SUMMARY",
            // A, other direction: latest wording without a review ask, or a single biomarker
            "When was my last test?|GENERAL|CLARIFY",
            "What were my last results for LDL?|GENERAL|SINGLE_BIOMARKER",
            "Show me my latest LDL|GENERAL|SINGLE_BIOMARKER",
            "Explain my LDL in my latest report|GENERAL|SINGLE_BIOMARKER",
            // B: attached report or panel as a whole (lipid phrasings were live failures)
            "حلل لي تقرير الدهون حقي، الكوليسترول عندي زين؟|MEDICAL_REPORT|FULL_SUMMARY",
            "حلل لي تقرير الدهون حقي|MEDICAL_REPORT|FULL_SUMMARY",
            "Analyze my lipid profile report. Are my results okay?|MEDICAL_REPORT|FULL_SUMMARY",
            "Explain my full report.|MEDICAL_REPORT|FULL_SUMMARY",
            "Explain my report|MEDICAL_REPORT|FULL_SUMMARY",
            "اشرح لي هذا التقرير الطبي|MEDICAL_REPORT|FULL_SUMMARY",
            "Are my results okay?|MEDICAL_REPORT|FULL_SUMMARY",
            "Is everything normal?|MEDICAL_REPORT|FULL_SUMMARY",
            "هل نتائجي طبيعية؟|MEDICAL_REPORT|FULL_SUMMARY",
            "تحاليلي زينة؟|MEDICAL_REPORT|FULL_SUMMARY",
            "وش وضعي؟|MEDICAL_REPORT|FULL_SUMMARY",
            "Is my cholesterol panel ok?|MEDICAL_REPORT|FULL_SUMMARY",
            "الدهون عندي زينة؟|MEDICAL_REPORT|FULL_SUMMARY",
            "Review my lipid panel|MEDICAL_REPORT|FULL_SUMMARY",
            "Explain my CBC results|MEDICAL_REPORT|FULL_SUMMARY",
            "اشرح صورة الدم|MEDICAL_REPORT|FULL_SUMMARY",
            "حلل وظائف الكلى|MEDICAL_REPORT|FULL_SUMMARY",
            "هل وظائف الكبد سليمة؟|MEDICAL_REPORT|FULL_SUMMARY",
            "Is my sugar panel normal?|MEDICAL_REPORT|FULL_SUMMARY",
            "راجع تحليل السكر|MEDICAL_REPORT|FULL_SUMMARY",
            "Explain this report and my HDL|MEDICAL_REPORT|FULL_SUMMARY",
            "وش فيه التقرير؟|MEDICAL_REPORT|FULL_SUMMARY",
            "عطني ملخص التقرير|MEDICAL_REPORT|FULL_SUMMARY",
            "وش رايك في نتائجي؟|MEDICAL_REPORT|FULL_SUMMARY",
            "طمني على التحليل|MEDICAL_REPORT|FULL_SUMMARY",
            // C: one specific biomarker with a specific ask stays single; negations keep working
            "what is my LDL?|MEDICAL_REPORT|SINGLE_BIOMARKER",
            "is my cholesterol ok?|MEDICAL_REPORT|SINGLE_BIOMARKER",
            "الكوليسترول عندي زين؟|MEDICAL_REPORT|SINGLE_BIOMARKER",
            "كم HDL عندي؟|MEDICAL_REPORT|SINGLE_BIOMARKER",
            "اشرح نتيجة HDL عندي|MEDICAL_REPORT|SINGLE_BIOMARKER",
            "Explain my LDL results|MEDICAL_REPORT|SINGLE_BIOMARKER",
            "Don't summarize, what is my LDL?|MEDICAL_REPORT|SINGLE_BIOMARKER",
            "لا تلخص التقرير، كم الكوليسترول الضار عندي؟|MEDICAL_REPORT|SINGLE_BIOMARKER",
            "Don't summarize my latest report, just tell me my LDL|GENERAL|SINGLE_BIOMARKER",
            "لا تلخص آخر تقرير، كم LDL عندي؟|GENERAL|SINGLE_BIOMARKER",
            "What is my LDL?|GENERAL|SINGLE_BIOMARKER",
            // D: "my <biomarker>" in GENERAL finds the newest report holding it (hemoglobin was a live failure)
            "What is my hemoglobin?|GENERAL|SINGLE_BIOMARKER",
            "كم الهيموغلوبين عندي؟|GENERAL|SINGLE_BIOMARKER",
            "وش مستوى الهيموغلوبين؟|GENERAL|SINGLE_BIOMARKER",
            "نتيجتي في الهيموغلوبين كم؟|GENERAL|SINGLE_BIOMARKER",
            "is my ALT high?|GENERAL|SINGLE_BIOMARKER",
            "What is my creatinine?|GENERAL|NOT_FOUND",
            "كم الكرياتينين حقي؟|GENERAL|NOT_FOUND",
            // General education stays general (no personal read)
            "What is LDL?|GENERAL|GENERAL_EDUCATION",
            "Explain what a CBC is|GENERAL|GENERAL_EDUCATION",
            "ما هو الهيموغلوبين؟|GENERAL|GENERAL_EDUCATION",
            "What does a lipid profile measure?|GENERAL|GENERAL_EDUCATION",
            "ما هو مستوى الهيموغلوبين الطبيعي؟|GENERAL|GENERAL_EDUCATION",
            "Explain cholesterol|GENERAL|GENERAL_EDUCATION",
            "وش هو تحليل الدهون؟|GENERAL|GENERAL_EDUCATION",
            "What is a normal LDL level?|GENERAL|GENERAL_EDUCATION"})
    void naturalPhrasingsRouteToTheirExpectedAnswer(String question, String context, Route expected) {
        assertThat(route(question, context)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Explain my latest report", "اشرح لي آخر تقرير"})
    void appSuggestionChipsSummarizeTheLatestCompletedReport(String chip) throws Exception {
        boolean arabic = chip.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.ARABIC);
        String explanation = arabic ? "تصف هذه النتائج دهون الدم. ناقشها مع طبيبك." : "These results describe blood fats. Discuss them with your doctor.";
        when(generation.generateText(anyString(), anyString())).thenReturn(mapper.writeValueAsString(
                Map.of("claims", List.of(), "explanation", explanation)));
        var response = send(chip, null, null);
        String answer = response.assistantMessage().content();
        assertThat(answer).contains(explanation, "190 mg/dL", "50 mg/dL")
                .doesNotContain("Which result or health topic", "أي نتيجة أو موضوع صحي تقصد", "unavailable");
        assertThat(response.assistantMessage().contextReferences()).extracting(r -> r.contextId()).containsExactly("latest-lipid");
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(generation).generateText(anyString(), prompt.capture());
        assertThat(mapper.readTree(prompt.getValue()).path("purpose").asText()).isEqualTo("FULL_REPORT_SUMMARY");
        assertThat(prompt.getValue()).doesNotContain(owner.uid(), "latest-lipid", "PRIVATE_NAME");
        verify(personal).retrieveLatestMedicalReport(owner);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "حلل لي تقرير الدهون حقي، الكوليسترول عندي زين؟|TOTAL_CHOLESTEROL",
            "حلل لي تقرير الدهون حقي|",
            "Analyze my lipid profile report. Are my results okay?|"})
    void attachedLipidReportPhrasingsSummarizeTheWholeReportAndFocusANamedMarker(String question, String focus) throws Exception {
        when(generation.generateText(anyString(), anyString())).thenReturn(mapper.writeValueAsString(
                Map.of("claims", List.of(), "explanation", "Your lipid results are listed here.")));
        String answer = send(question, "MEDICAL_REPORT", ATTACHED).assistantMessage().content();
        assertThat(answer).contains("190 mg/dL", "50 mg/dL", "< 160 mg/dL")
                .doesNotContain("unavailable in the selected source", "غير متوفرة في المصدر", "no approved reference");
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(generation).generateText(anyString(), prompt.capture());
        var context = mapper.readTree(prompt.getValue());
        assertThat(context.path("purpose").asText()).isEqualTo("FULL_REPORT_SUMMARY");
        assertThat(context.path("coverage").path("complete").asBoolean()).isTrue();
        assertThat(context.path("measurements").size()).isEqualTo(8);
        var codes = new ArrayList<String>();
        context.path("question").path("canonicalCodes").forEach(code -> codes.add(code.asText()));
        assertThat(codes).isEqualTo(focus == null ? List.of() : List.of(focus));
    }

    @Test
    void insightQuestionThatReviewsThePanelAlsoSummarizes() throws Exception {
        when(generation.generateText(anyString(), anyString())).thenReturn(mapper.writeValueAsString(
                Map.of("claims", List.of(), "explanation", "Your lipid results are listed here.")));
        String answer = send("Analyze my lipid report, is my cholesterol ok?", "REPORT_INSIGHT", ATTACHED)
                .assistantMessage().content();
        assertThat(answer).contains("190 mg/dL", "50 mg/dL", "< 160 mg/dL");
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(generation).generateText(anyString(), prompt.capture());
        assertThat(mapper.readTree(prompt.getValue()).path("purpose").asText()).isEqualTo("FULL_REPORT_SUMMARY");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "What is my hemoglobin?|**Your Hemoglobin:** 14.5 g/dL|From your report dated 2026-09-01.",
            "كم الهيموغلوبين عندي؟|**نتيجة الهيموغلوبين:** ⁦14.5 g/dL⁩|من تقريرك بتاريخ ⁦2026-09-01⁩."})
    void myBiomarkerMissingFromTheLatestReportIsTakenFromTheNewestReportHoldingIt(String question, String value, String date) {
        var response = send(question, null, null);
        String answer = response.assistantMessage().content();
        assertThat(answer).contains(value, date).doesNotContain("unavailable", "غير متوفرة", "190 mg/dL");
        assertThat(response.assistantMessage().contextReferences()).extracting(r -> r.contextId()).containsExactly("older-cbc");
        verify(personal).retrieveLatestMedicalReport(owner);
        verify(personal).retrieveNewestMedicalReportWith(owner, "HGB");
        verifyNoInteractions(generation);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "What is my creatinine?|I couldn't find Creatinine in your reports.",
            "كم الكرياتينين حقي؟|لم أجد الكرياتينين في تقاريرك."})
    void myBiomarkerInNoReportIsALocalizedNotFound(String question, String expected) {
        var response = send(question, null, null);
        assertThat(response.assistantMessage().content()).isEqualTo(expected);
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verify(personal).retrieveNewestMedicalReportWith(owner, "CREATININE");
        verifyNoInteractions(generation, embedding, mayo);
    }

    // A user with no COMPLETED report got HTTP 404 "Medical report not found." (and nothing was saved); now a chat answer.
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "Explain my latest report|You don't have a completed medical report yet.",
            "What is my hemoglobin?|You don't have a completed medical report yet.",
            "اشرح لي آخر تقرير|لا يوجد لديك تقرير طبي مكتمل حتى الآن.",
            "كم الهيموغلوبين عندي؟|لا يوجد لديك تقرير طبي مكتمل حتى الآن."})
    void userWithoutACompletedReportGetsALocalizedChatAnswer(String question, String expected) {
        when(personal.retrieveLatestMedicalReport(owner)).thenThrow(new NoCompletedMedicalReportException());
        var response = send(question, null, null);
        assertThat(response.assistantMessage().content()).isEqualTo(expected);
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verify(sessions).appendExchange(eq(owner.uid()), any(), any(), argThat(m -> expected.equals(m.content())));
        verify(personal, never()).retrieveNewestMedicalReportWith(any(), anyString());
        verifyNoInteractions(generation, embedding, mayo);
    }

    @Test
    void aMissingAttachedReportIsStillNotFoundRatherThanTheNoReportAnswer() {
        when(personal.retrieveMedicalReport(owner, ATTACHED))
                .thenThrow(new com.repocare.backend.common.exception.ResourceNotFoundException("Medical report not found."));
        assertThatThrownBy(() -> send("Explain my report", "MEDICAL_REPORT", ATTACHED))
                .isInstanceOf(com.repocare.backend.common.exception.ResourceNotFoundException.class)
                .isNotInstanceOf(NoCompletedMedicalReportException.class);
        verifyNoInteractions(generation);
    }

    @Test
    void notFoundNamesComeFromTheReviewedDisplayNameTable() {
        assertThat(ChatBiomarkerDisplayNames.name("CREATININE", ResponseContext.AnswerLanguage.EN)).isEqualTo("Creatinine");
        assertThat(ChatBiomarkerDisplayNames.name("CREATININE", ResponseContext.AnswerLanguage.AR)).isEqualTo("الكرياتينين");
    }

    @Test
    void panelWordsAreNotSpecificBiomarkersButNamedMarkersAre() {
        assertThat(MedicalQuestionProfile.analyze("Is my cholesterol panel ok?").specificBiomarkers()).isEmpty();
        assertThat(MedicalQuestionProfile.analyze("راجع تحليل السكر").specificBiomarkers()).isEmpty();
        assertThat(MedicalQuestionProfile.analyze("حلل لي تقرير الدهون حقي، الكوليسترول عندي زين؟").specificBiomarkers())
                .containsExactly("TOTAL_CHOLESTEROL");
        assertThat(MedicalQuestionProfile.analyze("كم السكر عندي؟").specificBiomarkers()).containsExactly("GLUCOSE_UNSPECIFIED");
        // A lipid profile is report vocabulary, never the user's health profile.
        assertThat(MedicalQuestionProfile.analyze("Analyze my lipid profile report").personalSource()).isNull();
        assertThat(MedicalQuestionProfile.analyze("What is my weight in my profile?").personalSource()).isEqualTo("PROFILE");
    }

    private Route route(String question, String context) {
        String contextType = "GENERAL".equals(context) ? null : context;
        var request = new RetrievalRequest(owner, question, contextType, contextType == null ? null : ATTACHED);
        try {
            if (preparation.isReportSummaryRequest(request)) {
                var prepared = preparation.prepareReport(request, List.of());
                assertThat(prepared.context().purpose()).isEqualTo(ResponseContext.Purpose.FULL_REPORT_SUMMARY);
                assertThat(prepared.context().coverage().complete()).isTrue();
                return Route.FULL_SUMMARY;
            }
            var retrieval = manager.retrieve(request);
            if ("FULL_REPORT_SUMMARY".equals(retrieval.questionDecision().purpose())) return Route.FULL_SUMMARY;
            if (retrieval.personalContexts().isEmpty()) return Route.GENERAL_EDUCATION;
            assertThat(retrieval.questionDecision().canonicalCodes()).hasSize(1);
            var prepared = preparation.prepare(request, List.of(), retrieval);
            assertThat(prepared.context().measurements()).extracting(ResponseContext.Measurement::canonicalCode)
                    .containsExactlyElementsOf(retrieval.questionDecision().canonicalCodes());
            return Route.SINGLE_BIOMARKER;
        } catch (IntentClarificationRequiredException ambiguity) {
            return Route.CLARIFY;
        } catch (RequestedResultNotFoundException missing) {
            return Route.NOT_FOUND;
        }
    }

    private com.repocare.backend.aichat.dto.SendChatMessageResponse send(String question, String type, String id) {
        return chat.sendMessage(owner, "session", new SendChatMessageRequest(question, type, id));
    }

    private RetrievedPersonalContext lipidReport(String reportId) {
        var rows = new BiomarkerCatalog().all().stream().filter(d -> d.panelType().name().equals("LIPID_PROFILE"))
                .map(d -> switch (d.code()) {
                    case "TOTAL_CHOLESTEROL" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            190.0, "EQ", d.canonicalUnit(), null, 200.0, "LT", "NORMAL");
                    case "HDL_C" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            50.0, "EQ", d.canonicalUnit(), 40.0, 60.0, "RANGE", "NORMAL");
                    case "LDL_C" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            130.0, "EQ", d.canonicalUnit(), null, 100.0, "LT", "HIGH");
                    case "NON_HDL_C" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            160.0, "LT", d.canonicalUnit(), null, 130.0, "LT", null);
                    default -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            null, null, d.canonicalUnit(), null, null, "NONE", null);
                }).toList();
        return RetrievedPersonalContext.available("MEDICAL_REPORT", reportId, "PRIVATE_NAME",
                new MedicalReportContext(reportId, "PRIVATE_NAME", "LIPID_PROFILE", "COMPLETED", LocalDate.of(2026, 10, 1), rows));
    }

    private static RetrievedPersonalContext report(String reportId, String type, LocalDate date, MedicalReportBiomarkerContext row) {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", reportId, "PRIVATE_NAME",
                new MedicalReportContext(reportId, "PRIVATE_NAME", type, "COMPLETED", date, List.of(row)));
    }

    private static MedicalReportBiomarkerContext row(String code, String panel, double value, String unit,
            double min, double max, String flag) {
        return new MedicalReportBiomarkerContext(code, code, panel, value, "EQ", unit, min, max, "RANGE", flag);
    }
}
