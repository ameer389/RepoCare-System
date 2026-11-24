package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.embedding.*;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class BilingualPersonalRoutingTests {
    private static final AuthenticatedFirebasePrincipal OWNER = new AuthenticatedFirebasePrincipal("owner", null, null, false);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository vectors = mock(MayoVectorKnowledgeRepository.class);
    private final AiProvider classifier = mock(AiProvider.class);

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "كم وزني؟|PROFILE", "وش وزني المسجل؟|PROFILE", "كم طولي؟|PROFILE", "كم عمري المسجل؟|PROFILE",
            "What is my weight?|PROFILE", "What's my height?|PROFILE",
            "كم درجتي الصحية؟|HEALTH_SUMMARY", "عطني الهيلث سكور حقي|HEALTH_SUMMARY", "وش حالتي الصحية؟|HEALTH_SUMMARY",
            "ليه نزلت درجتي الصحية؟|HEALTH_SUMMARY", "What's my health score?|HEALTH_SUMMARY",
            "عندي تنبيهات صحية؟|HEALTH_ALERT", "وش آخر قراءة للجهاز؟|SENSOR_READING", "وش حالة جهازي؟|DEVICE"
    })
    void personalSourceRequestsUseExactlyTheirAuthorizedSourceWithoutMayo(String question, String source) {
        var context = stub(source);
        var result = manager(true).retrieve(new RetrievalRequest(OWNER, question, null, null));
        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.personalContexts()).containsExactly(context);
        verifyNoInteractions(embedding, vectors, classifier);
        verifySource(source);
        verifyNoMoreInteractions(personal);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "كم الهيموغلوبين عندي؟|HGB", "وش نتيجة الهيموجلوبين؟|HGB", "كم الهيموغلوبين حقي؟|HGB",
            "كم السكر عندي؟|GLUCOSE_UNSPECIFIED", "وش نتيجة السكر الصايم؟|GLUCOSE_FASTING",
            "كم السكر العشوائي؟|GLUCOSE_RANDOM", "وش نتيجة السكر التراكمي؟|HBA1C",
            "كم الكوليسترول الضار عندي؟|LDL_C", "وش نسبة اللمفاويات؟|LYMPH_PCT",
            "كم العدد المطلق لللمفاويات؟|LYMPH_ABS", "وش نتيجة الكرياتينين؟|CREATININE",
            "كم ALT عندي؟|ALT", "كم AST عندي؟|AST", "كم LDL عندي؟|LDL_C", "كم حمض البول عندي؟|URIC_ACID",
            "What is my LDL result in report-HGB-123?|LDL_C"
    })
    void arabicAndSaudiLabFactsUseFullLatestReportAndBypassEvenEnabledClassifier(String question, String code) {
        var context = stub("MEDICAL_REPORT");
        var profile = MedicalQuestionProfile.analyze(question);
        assertThat(profile.canonicalBiomarkers()).containsExactly(code);
        var result = manager(true).retrieve(new RetrievalRequest(OWNER, question, null, null));
        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.personalContexts()).containsExactly(context);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, vectors, classifier);
    }

    static Stream<String> canonicalCodes() { return new BiomarkerCatalog().all().stream().map(d -> d.code()); }
    @ParameterizedTest @MethodSource("canonicalCodes")
    void everyAuthoritativeCodeRoutesItsEnglishFactToTheVerifiedReport(String code) {
        stub("MEDICAL_REPORT");
        assertThat(manager(true).retrieve(new RetrievalRequest(OWNER, "What is my " + code + " result?", null, null)).mode())
                .isEqualTo(RetrievalMode.PERSONAL_ONLY);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embedding, vectors, classifier);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "وش يعني الهيموغلوبين؟|MAYO_ONLY", "ايش وظيفة الكرياتينين؟|MAYO_ONLY", "وش معنى الكوليسترول الضار؟|MAYO_ONLY",
            "وش الفرق بين السكر الصائم والعشوائي؟|MAYO_ONLY", "وش معنى HbA1c؟|MAYO_ONLY",
            "ليش الهيموغلوبين عندي منخفض؟|HYBRID", "وش يعني ارتفاع ALT عندي؟|HYBRID",
            "اشرح لي نتيجة السكر حقي|HYBRID", "Is my السكر الصائم high?|HYBRID", "Explain نتيجة ALT عندي|HYBRID",
            "نتيجتي LDL مرتفعة، وش معناها بشكل عام؟|HYBRID"
    })
    void medicalExplanationsRetainMayoAndPersonalInterpretationsUseVerifiedReports(String question, RetrievalMode mode) {
        if (mode == RetrievalMode.HYBRID) stub("MEDICAL_REPORT");
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, new double[1536]));
        when(vectors.findNearest(any(), eq(12))).thenReturn(List.of());
        assertThat(manager(false).retrieve(new RetrievalRequest(OWNER, question, null, null)).mode()).isEqualTo(mode);
        verify(embedding, atLeastOnce()).embed(argThat(q -> !q.contains("owner") && !q.contains("PRIVATE")));
        if (mode == RetrievalMode.HYBRID) verify(personal).retrieveLatestMedicalReport(OWNER);
        else verifyNoInteractions(personal);
        verifyNoInteractions(classifier);
    }

    // Q3 follow-up 1: "وش آخر تقرير عندي؟" was a clarification; it now summarizes the fresh owned latest report.
    @Test
    void arabicLatestReportQuestionSummarizesTheFreshOwnedLatestReport() {
        stub("MEDICAL_REPORT");
        var result = manager(false).retrieve(new RetrievalRequest(OWNER, "وش آخر تقرير عندي؟", null, null));
        assertThat(result.questionDecision().purpose()).isEqualTo("FULL_REPORT_SUMMARY");
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoInteractions(embedding, vectors, classifier);
    }

    @ParameterizedTest @ValueSource(strings = {"كم وزن الشنطة؟", "اشرح كود جافا حقي", "My salary is high", "I got a new job", "What is the weather?"})
    void nonMedicalRequestsNeverReadPersonalOrMayoData(String question) {
        assertThat(manager(false).retrieve(new RetrievalRequest(OWNER, question, null, null)).mode()).isEqualTo(RetrievalMode.NONE);
        verifyNoInteractions(personal, embedding, vectors, classifier);
    }

    @ParameterizedTest @ValueSource(strings = {"What is my PDW-SD result?", "What is my urine creatinine result?",
            "What are my HGB ALT AST GGT ALP results?", "What is my urine glucose result?",
            "What is my RDW result?", "What is my bilirubin value?", "What is my pleural fluid glucose result?",
            "What is my unknown biomarker result?", "وش نتيجة الفيريتين عندي؟", "وش نتيجة الفيريتين؟", "What are my results?"})
    void essentialAmbiguityOrAnExceededIdentityBudgetStopsBeforeAnyReads(String question) {
        assertThatThrownBy(() -> manager(false).retrieve(new RetrievalRequest(OWNER, question, null, null)))
                .isInstanceOf(IntentClarificationRequiredException.class);
        verifyNoInteractions(personal, embedding, vectors, classifier);
    }

    private HybridRetrievalManager manager(boolean enabled) {
        return new HybridRetrievalManager(personal, embedding, vectors, new QueryEmbeddingInputFormatter(),
                new MayoEvidenceSelector(), new SelectiveIntentUnderstandingService(classifier, new ObjectMapper(), enabled));
    }
    private RetrievedPersonalContext stub(String source) {
        var context = RetrievedPersonalContext.available(source, "owned", "PRIVATE", "synthetic");
        switch (source) {
            case "PROFILE" -> when(personal.retrieveHealthProfile(OWNER)).thenReturn(context);
            case "HEALTH_SUMMARY" -> when(personal.retrieveHealthSummary(OWNER)).thenReturn(context);
            case "HEALTH_ALERT" -> when(personal.retrieveHealthAlerts(OWNER)).thenReturn(context);
            case "SENSOR_READING" -> when(personal.retrieveBandReadings(OWNER)).thenReturn(context);
            case "DEVICE" -> when(personal.retrieveDevices(OWNER)).thenReturn(context);
            default -> when(personal.retrieveLatestMedicalReport(OWNER)).thenReturn(context);
        }
        return context;
    }
    private void verifySource(String source) {
        switch (source) {
            case "PROFILE" -> verify(personal).retrieveHealthProfile(OWNER);
            case "HEALTH_SUMMARY" -> verify(personal).retrieveHealthSummary(OWNER);
            case "HEALTH_ALERT" -> verify(personal).retrieveHealthAlerts(OWNER);
            case "SENSOR_READING" -> verify(personal).retrieveBandReadings(OWNER);
            case "DEVICE" -> verify(personal).retrieveDevices(OWNER);
        }
    }
}
