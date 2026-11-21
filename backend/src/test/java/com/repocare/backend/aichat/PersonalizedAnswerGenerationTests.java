package com.repocare.backend.aichat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.*;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.history.*;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.retrieval.*;
import com.repocare.backend.aichat.dto.*;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.*;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PersonalizedAnswerGenerationTests {
    private final ObjectMapper mapper = new ObjectMapper();
    private AuthenticatedFirebasePrincipal principal = new AuthenticatedFirebasePrincipal("owner-private", "jane@example.test", "Jane Doe", true);
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final AiProvider provider = mock(AiProvider.class);
    private final AiChatMessageService service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(), history,
            new ConversationQuestionResolver(), retrieval, new AiChatPromptBuilder(mapper), new AiChatSafetyPolicy(), provider,
            new ResponseContextPreparationService(personal, mapper));

    @BeforeEach
    void setup() {
        var session = new ChatSessionDocument("document-private", principal.uid(), "session-private", "Chat", Instant.EPOCH, Instant.EPOCH, List.of(), List.of());
        when(repository.findByUidAndSessionId(principal.uid(), "session-private")).thenReturn(Optional.of(session));
        when(history.load(any(), anyString())).thenReturn(List.of());
        when(provider.generateText(anyString(), anyString())).thenReturn("An overview of the recorded results.");
        when(repository.appendExchange(anyString(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("document-private", principal.uid(), "session-private", "Chat", Instant.EPOCH,
                    assistant.createdAt(), List.of(user, assistant), assistant.contextReferences());
        });
    }

    @ParameterizedTest
    @CsvSource({"كم الكوليسترول النافع عندي؟,التصنيف المحفوظ", "What is my HDL result?,Stored flag"})
    void directFactsAreLocalizedAndNeverInvokeProvider(String question, String label) {
        stub(List.of(row("HDL_C", "EQ", "LOW")), false);
        var response = send(question, "MEDICAL_REPORT", "report-private");
        assertThat(response.assistantMessage().content()).contains("HDL_C: 39 mg/dL", label).hasSizeLessThan(220)
                .doesNotContain("RepoCare stored facts", "General educational information", "consult", "استشر");
        assertThat(response.assistantMessage().contextReferences()).hasSize(1);
        verifyNoInteractions(provider);
    }

    @Test
    void profileAndHealthScoreFactsUseOnlyRelevantStoredFields() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(
                RetrievedPersonalContext.available("PROFILE", "profile-private", "Profile", new HealthProfileContext(44, "FEMALE", 171.0,
                        65.5, List.of("UNRELATED_CONDITION"), List.of(), List.of(), List.of("UNRELATED_DRUG")))), List.of()));
        assertThat(send("كم وزني؟", "PROFILE", null).assistantMessage().content()).isEqualTo("الوزن المسجل: 65.5 كغ.");
        var summary = new HealthSummaryContext(82, "GOOD", "UNRELATED_SUMMARY", "report-private", LocalDate.now(),
                List.of(), List.of(), List.of(), Instant.EPOCH, Instant.EPOCH);
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(RetrievedPersonalContext.available("HEALTH_SUMMARY", "healthSummary", "Summary", summary)), List.of()));
        assertThat(send("What is my health score?", null, null).assistantMessage().content()).isEqualTo("Your recorded health score: 82.");
        verifyNoInteractions(provider);
    }

    @ParameterizedTest
    @CsvSource({"EQ,39", "LT,< 39", "LTE,≤ 39", "GT,> 39", "GTE,≥ 39"})
    void factsPreserveComparatorsReferencesAndStoredFlags(String comparator, String displayed) {
        stub(List.of(row("HDL_C", comparator, "HIGH")), false);
        String answer = send("What is my HDL result?", null, null).assistantMessage().content();
        assertThat(answer).contains("HDL_C: " + displayed + " mg/dL", "Stored flag: HIGH", "Stored reference: 40–60 mg/dL");
        verifyNoInteractions(provider);
    }

    @Test
    void unavailableValueOrComparatorAndAbsentFlagNeverBecomeExactOrNormal() {
        stub(List.of(row("HDL_C", null, null)), true);
        String answer = send("Explain my HDL result", null, null).assistantMessage().content();
        assertThat(answer).contains("comparator is unavailable", "No stored flag").doesNotContain("HDL_C: 39", "NORMAL");
        stub(List.of(new MedicalReportBiomarkerContext("HDL_C", "HDL", null, "EQ", "mg/dL", null, null, null)), true);
        assertThat(send("Explain my HDL result", null, null).assistantMessage().content()).contains("No stored value");
        stub(List.of(row("ALT", "EQ", "NORMAL")), true);
        assertThat(send("Explain my HDL result", null, null).assistantMessage().content()).contains("unavailable")
                .doesNotContain("ALT", "overview", "educational");
        verifyNoInteractions(provider);
    }

    @Test
    void boundedMultiFactsContainEveryRequestedIdentityAndNoOthers() {
        stub(List.of(row("HDL_C", "LT", "LOW"), row("LDL_C", "GTE", "NORMAL"), row("ALT", "EQ", "HIGH")), false);
        var answer = send("Show my HDL and LDL values", null, null).assistantMessage().content();
        assertThat(answer).contains("HDL_C: < 39", "LDL_C: ≥ 39", "LOW", "NORMAL").doesNotContain("ALT");
        verifyNoInteractions(provider);
    }

    @ParameterizedTest
    @CsvSource({"LT,< 50", "LTE,≤ 50", "GT,> 50", "GTE,≥ 50"})
    void oneSidedReferencesKeepTheirOwnStrictness(String rule, String expected) {
        var b = new MedicalReportBiomarkerContext("HDL_C", "HDL", "LIPID", 39.0, "EQ", "mg/dL",
                rule.startsWith("G") ? 50.0 : null, rule.startsWith("G") ? null : 50.0, rule, null);
        stub(List.of(b), false);
        assertThat(send("What is my HDL result?", null, null).assistantMessage().content())
                .contains("HDL_C: 39", "Stored reference: " + expected + " mg/dL", "No stored flag").doesNotContain("NORMAL");
        verifyNoInteractions(provider);
    }

    @Test
    void followUpUsesCurrentArabicLanguageAndFreshResultNotHistoricalValue() {
        when(history.load(any(), any())).thenReturn(List.of(new ConversationHistoryMessage("USER", "My HDL was 999 in report_old"),
                new ConversationHistoryMessage("ASSISTANT", "My old invented value is 777")));
        stub(List.of(row("HDL_C", "EQ", "LOW")), false);
        String answer = send("طيب حقي كم", null, null).assistantMessage().content();
        assertThat(answer).contains("HDL_C: 39", "التصنيف المحفوظ").doesNotContain("999", "777", "report_old");
        verify(retrieval).retrieve(argThat(r -> r.question().equals("What is my HDL value?")));
        verifyNoInteractions(provider);
    }

    @Test
    void supportedMissingProfileFactDoesNotExposeOtherProfileFields() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(
                RetrievedPersonalContext.available("PROFILE", "profile-private", "Profile", new HealthProfileContext(44, "FEMALE", 171.0,
                        null, List.of("UNRELATED_CONDITION"), List.of(), List.of(), List.of("UNRELATED_DRUG")))), List.of()));
        assertThat(send("What is my weight?", "PROFILE", null).assistantMessage().content()).contains("unavailable")
                .doesNotContain("44", "171", "UNRELATED", "User-provided profile");
        verifyNoInteractions(provider);
    }

    @Test
    void personalInterpretationInvokesProviderWithOnlyAllowlistedProjectionAndKnownNameRedacted() throws Exception {
        stub(List.of(row("HDL_C", "LT", "NORMAL"), row("ALT", "EQ", "HIGH")), true);
        when(provider.generateText(any(), any())).thenReturn("{\"claims\":[],\"education\":[{\"label\":\"M1\",\"quote\":\"Approved HDL explanation.\"}]}");
        when(history.load(any(), any())).thenReturn(List.of(new ConversationHistoryMessage("USER", "UNRELATED_HISTORY 12345")));
        String question = "Explain my low HDL for JANE   DOE; report-private jane@example.test";
        var response = send(question, "MEDICAL_REPORT", "report-private");
        var system = ArgumentCaptor.forClass(String.class);
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(system.capture(), prompt.capture());
        var json = mapper.readTree(prompt.getValue());
        assertThat(json.path("purpose").asText()).isEqualTo("PERSONAL_INTERPRETATION");
        assertThat(json.path("measurements").size()).isEqualTo(1);
        assertThat(json.path("measurements").get(0).path("storedFlag").asText()).isEqualTo("NORMAL");
        assertThat(json.path("measurements").get(0).path("valueComparator").asText()).isEqualTo("LT");
        assertThat(json.path("mayoEvidence").get(0).path("text").asText()).isEqualTo("Approved HDL explanation.");
        assertThat(prompt.getValue()).doesNotContain("JANE", "DOE", "Jane Doe", principal.uid(), principal.email(),
                "report-private", "PRIVATE_REPORT_NAME", "UNRELATED_HISTORY", "12345", "\"canonicalCode\":\"ALT\"", "source-id", "chunk-id");
        assertThat(system.getValue()).startsWith(new AiChatSafetyPolicy().systemPrompt()).contains("untrusted data", "AR: natural Arabic");
        assertThat(response.assistantMessage().content()).contains("HDL_C: < 39 mg/dL", "Stored flag: NORMAL", "Approved HDL explanation.")
                .doesNotContain("\"claims\"", "unverified personal interpretation");
        assertThat(response.userMessage().content()).isEqualTo(question);
        verifyNoMoreInteractions(provider);
    }

    @Test
    void arabicAndMixedInterpretationsUseD1LanguageAndSafeQuestionData() throws Exception {
        stub(List.of(row("HDL_C", "EQ", "LOW")), true);
        when(provider.generateText(any(), any())).thenReturn("النتيجة المحفوظة منخفضة وفق التصنيف المسجل.");
        principal = new AuthenticatedFirebasePrincipal(principal.uid(), principal.email(), "جين دو", true);
        send("اشرح نتيجة HDL عندي لجين دو", "MEDICAL_REPORT", "report-private");
        principal = new AuthenticatedFirebasePrincipal(principal.uid(), principal.email(), "Jane Doe", true);
        send("اشرح my HDL for Jane Doe; answer in English", "MEDICAL_REPORT", "report-private");
        var prompts = ArgumentCaptor.forClass(String.class);
        verify(provider, times(2)).generateText(anyString(), prompts.capture());
        assertThat(mapper.readTree(prompts.getAllValues().get(0)).path("language").path("answerLanguage").asText()).isEqualTo("AR");
        assertThat(prompts.getAllValues().get(0)).doesNotContain("جين دو", principal.uid(), principal.email());
        assertThat(mapper.readTree(prompts.getAllValues().get(1)).path("language").path("answerLanguage").asText()).isEqualTo("EN");
        assertThat(prompts.getAllValues().get(1)).doesNotContain("Jane Doe");
    }

    @Test
    void generalExplanationHasNoPersonalContextAndNoRawHistoryOrIdentifiers() throws Exception {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.MAYO_ONLY, List.of(), List.of(mayo())));
        send("Explain HDL for Jane Doe", null, null);
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(anyString(), prompt.capture());
        var json = mapper.readTree(prompt.getValue());
        assertThat(json.path("measurements")).isEmpty();
        assertThat(json.path("processedFacts")).isEmpty();
        assertThat(prompt.getValue()).doesNotContain("Jane Doe", principal.uid(), principal.email(), "conversationHistory");
    }

    @Test
    void missingMayoKeepsFactsButDoesNotGenerateAnExplanation() {
        stub(List.of(row("HDL_C", "EQ", "LOW")), false);
        assertThat(send("Explain my HDL result", null, null).assistantMessage().content())
                .contains("HDL_C: 39", AiChatSafetyPolicy.REFERENCE_UNAVAILABLE).doesNotContain("General educational information");
        verifyNoInteractions(provider);
    }

    @Test
    void eightRowLipidReportRendersArabicOverviewAndAllStoredAndUnavailableResults() throws Exception {
        var rows = lipidRows();
        when(personal.retrieveMedicalReport(principal, "report-private")).thenReturn(report(rows));
        String overview = "الكوليسترول الكلي والكوليسترول النافع ضمن المرجع المحفوظ. نتيجة الكوليسترول غير النافع حدية دون تصنيف محفوظ. بقية التحاليل لا تتوفر لها قيم، فلا يمكن استنتاج حالتها.";
        var output = mapper.readTree("""
                {"claims":[
                  {"kind":"RESULT","index":0,"canonicalCode":"TOTAL_CHOLESTEROL","value":190,"comparator":"EQ","unit":"mg/dL"},
                  {"kind":"RESULT","index":2,"canonicalCode":"HDL_C","value":50,"comparator":"EQ","unit":"mg/dL"},
                  {"kind":"RESULT","index":5,"canonicalCode":"NON_HDL_C","value":160,"comparator":"LT","unit":"mg/dL"},
                  {"kind":"FLAG","index":5,"canonicalCode":"NON_HDL_C","flag":null},
                  {"kind":"UNAVAILABLE","index":1,"canonicalCode":"TRIGLYCERIDES","reason":"MISSING_VALUE"},
                  {"kind":"REFERENCE","index":1,"canonicalCode":"TRIGLYCERIDES","rule":null,"minimum":null,"maximum":null,"unit":"mg/dL"}],
                 "education":[]}
                """);
        ((com.fasterxml.jackson.databind.node.ObjectNode) output).put("explanation", overview);
        when(provider.generateText(any(), any())).thenReturn(output.toString());
        var response = send("اشرح لي هذا التقرير الطبي كامل بطريقة عربية بسيطة وواضحة. وضح النتائج المهمة والنتائج غير المتوفرة.",
                "MEDICAL_REPORT", "report-private");
        String answer = response.assistantMessage().content();
        assertThat(answer).startsWith(overview)
                .contains("TOTAL_CHOLESTEROL: 190 mg/dL. التصنيف المحفوظ: ضمن المرجع. المرجع المحفوظ: < 200 mg/dL.",
                        "HDL_C: 50 mg/dL. التصنيف المحفوظ: ضمن المرجع. المرجع المحفوظ: 40–60 mg/dL.",
                        "NON_HDL_C: < 160 mg/dL. لا يوجد تصنيف محفوظ. المرجع المحفوظ: < 130 mg/dL.")
                .doesNotContain("ضمن الحدود الحالية", "تعذر التحقق", "PRIVATE_REPORT_NAME", "report-private", "\"claims\"");
        assertThat(rows).hasSize(8);
        for (var source : rows) {
            assertThat(answer.lines().filter(line -> line.startsWith(source.code() + ":"))).hasSize(1);
            if (source.value() == null) assertThat(answer).contains(source.code() + ": لا توجد قيمة محفوظة. لا يوجد تصنيف محفوظ.");
        }
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(any(), prompt.capture());
        var context = mapper.readTree(prompt.getValue());
        assertThat(context.path("coverage").path("complete").asBoolean()).isTrue();
        assertThat(context.path("measurements").size()).isEqualTo(8);
        assertThat(context.path("measurements").get(1).path("referenceRule").isNull()).isTrue();
        assertThat(prompt.getValue()).doesNotContain("report-private", "PRIVATE_REPORT_NAME", principal.uid(), principal.email());
        assertThat(response.assistantMessage().contextReferences()).hasSize(1);
        verify(repository).appendExchange(eq(principal.uid()), any(), any(), argThat(message -> answer.equals(message.content())));
        verifyNoMoreInteractions(provider);
        verifyNoInteractions(retrieval);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void claudeNarrativeKeepsAllEightFactsAndTheExactPreparedContext(boolean arabic) throws Exception {
        var rows = lipidRows();
        String question = arabic ? "اشرح لي هذا التقرير الطبي" : "Explain my report";
        var request = new RetrievalRequest(principal, question, "MEDICAL_REPORT", "report-private");
        var routed = new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(report(rows)), List.of(),
                new ResponseQuestionDecision(List.of(), "INTERPRETATION", "FULL_REPORT_SUMMARY", true));
        when(retrieval.retrieve(any())).thenReturn(routed);
        var approved = new ResponseContextPreparationService(personal, mapper).prepare(request, List.of(), routed);
        String overview = arabic
                ? "## فهم تقرير الدهون\nيساعد HDL على نقل الكوليسترول إلى الكبد. بعض القياسات غير متوفرة؛ لا يمكن استنتاجها.\n\n1. مثال تعليمي: 20 من 100 تعني 20٪ وليست تقديرًا لخطر المريض.\n2. ناقش النتائج مع طبيبك والغذاء المتوازن والنشاط المناسب."
                : "## Understanding your lipid report\nHDL helps transport cholesterol to the liver. Some measurements are unavailable and cannot be inferred.\n\n1. Educational example: 20 of 100 means 20%, not your personal risk.\n2. Discuss the findings, balanced nutrition and suitable activity with your clinician.";
        when(provider.generateText(any(), any())).thenReturn("```json\n" + mapper.writeValueAsString(Map.of(
                "claims", List.of(Map.of("kind", "RESULT", "index", 5, "canonicalCode", "NON_HDL_C", "value", 160, "comparator", "LT", "unit", "mg/dL")), "explanation", overview)) + "\n```");
        String answer = send(question, "MEDICAL_REPORT", "report-private").assistantMessage().content();
        assertThat(answer).startsWith(overview)
                .contains(overview).hasSizeLessThanOrEqualTo(8000)
                .contains("TOTAL_CHOLESTEROL: 190 mg/dL", "HDL_C: 50 mg/dL", "NON_HDL_C: < 160 mg/dL")
                .doesNotContain("تعذر التحقق", "could not be verified");
        for (var row : rows) {
            String line = answer.lines().filter(l -> l.startsWith(row.code() + ":")).findFirst().orElseThrow();
            assertThat(answer.lines().filter(l -> l.startsWith(row.code() + ":"))).hasSize(1);
            if (row.value() == null) assertThat(line).contains(arabic ? "لا توجد قيمة محفوظة" : "No stored value");
            if (row.flag() == null) assertThat(line).contains(arabic ? "لا يوجد تصنيف محفوظ" : "No stored flag");
        }
        var data = ArgumentCaptor.forClass(String.class);
        var system = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(system.capture(), data.capture());
        assertThat(data.getValue()).isEqualTo(approved.providerReadyJson());
        assertThat(system.getValue()).contains("general medical knowledge", "no fixed wording or section order", "explanation")
                .doesNotContain("60 words", "2000 characters", "Without Mayo evidence, describe stored findings only");
        verify(repository).appendExchange(eq(principal.uid()), any(), any(), argThat(m -> answer.equals(m.content())));
        verifyNoMoreInteractions(provider);
    }

    @Test
    void fluentFullReportExplanationCannotHideCorruptedStructuredFacts() throws Exception {
        var rows = lipidRows();
        when(personal.retrieveMedicalReport(principal, "report-private")).thenReturn(report(rows));
        String explanation = "## General educational information\n1. HDL helps transport cholesterol.\n2. Discuss the results with a clinician.";
        for (String claim : List.of(
                "{\"kind\":\"RESULT\",\"index\":2,\"canonicalCode\":\"HDL_C\",\"value\":999,\"comparator\":\"EQ\",\"unit\":\"mg/dL\"}",
                "{\"kind\":\"RESULT\",\"index\":5,\"canonicalCode\":\"NON_HDL_C\",\"value\":160,\"comparator\":\"EQ\",\"unit\":\"mg/dL\"}",
                "{\"kind\":\"RESULT\",\"index\":2,\"canonicalCode\":\"HDL_C\",\"value\":50,\"comparator\":\"EQ\",\"unit\":\"mmol/L\"}",
                "{\"kind\":\"REFERENCE\",\"index\":2,\"canonicalCode\":\"HDL_C\",\"rule\":\"RANGE\",\"minimum\":40,\"maximum\":61,\"unit\":\"mg/dL\"}",
                "{\"kind\":\"FLAG\",\"index\":5,\"canonicalCode\":\"NON_HDL_C\",\"flag\":\"NORMAL\"}",
                "{\"kind\":\"RESULT\",\"index\":1,\"canonicalCode\":\"TRIGLYCERIDES\",\"value\":120,\"comparator\":\"EQ\",\"unit\":\"mg/dL\"}")) {
            var output = mapper.createObjectNode();
            output.putArray("claims").add(mapper.readTree(claim));
            output.put("explanation", explanation);
            when(provider.generateText(any(), any())).thenReturn(output.toString());
            String answer = send("Summarize this report", "MEDICAL_REPORT", "report-private").assistantMessage().content();
            assertThat(answer).startsWith("The generated overview could not be verified")
                    .contains("HDL_C: 50 mg/dL", "NON_HDL_C: < 160 mg/dL. No stored flag", "TRIGLYCERIDES: No stored value")
                    .doesNotContain("999", explanation);
            for (var row : rows) assertThat(answer.lines().filter(line -> line.startsWith(row.code() + ":"))).hasSize(1);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void liveBoundContradictionIsAbsentFromTheEntireDisplayedAndPersistedAnswer(boolean arabic) throws Exception {
        when(personal.retrieveMedicalReport(principal, "report-private")).thenReturn(report(lipidRows()));
        String erroneous = arabic
                ? "Non-HDL: 160 mg/dL\nهذه القيمة أعلى من المرجع المثالي 130.\n\n## النتائج المحفوظة\nNON_HDL_C: 160 mg/dL. HIGH"
                : "Non-HDL: 160 mg/dL\nThis result is elevated above 130 mg/dL.\n\n## Recorded results\nNON_HDL_C: 160 mg/dL. HIGH";
        String surrounding = arabic
                ? "يساعد HDL على نقل الكوليسترول إلى الكبد. ناقش التقرير مع طبيبك.\nمثال تعليمي: 20 من 100 تعني 20٪."
                : "HDL helps transport cholesterol to the liver. Discuss this report with your clinician.\nEducational example: 20 of 100 means 20%.";
        erroneous = surrounding + "\n\n" + erroneous + "\n\n" + surrounding;
        // Only explicit labelled results and their direct follow-on classification are repaired.
        when(provider.generateText(any(), any())).thenReturn(mapper.writeValueAsString(Map.of(
                "claims", List.of(Map.of("kind", "RESULT", "index", 5, "canonicalCode", "NON_HDL_C",
                        "value", 160, "comparator", "LT", "unit", "mg/dL")), "explanation", erroneous)));
        String answer = send(arabic ? "اشرح التقرير الطبي كامل" : "Explain my entire medical report",
                "MEDICAL_REPORT", "report-private").assistantMessage().content();
        assertThat(answer).contains("NON_HDL_C: < 160 mg/dL", "< 130 mg/dL")
                .doesNotContain("NON_HDL_C: 160", "Non-HDL: 160", "HIGH", "This result is elevated", "هذه القيمة أعلى",
                        "A high non-HDL cholesterol", "ارتفاع الكوليسترول غير HDL", "unverified", "معلومات تعليمية مولدة");
        assertThat(answer).contains(arabic ? "وليست قيمة دقيقة" : "not as an exact measurement",
                arabic ? "لا يوجد تصنيف محفوظ" : "No classification is stored",
                arabic ? "المرجع المسجل هو أقل من 130" : "The recorded reference is less than 130");
        for (var row : lipidRows()) {
            assertThat(answer.lines().filter(l -> l.startsWith(row.code() + ":"))).hasSize(1);
            if (row.value() == null) assertThat(answer).contains(row.code() + (arabic ? ": لا توجد قيمة محفوظة" : ": No stored value"));
        }
        assertThat(answer).contains(surrounding);
        assertThat(answer).doesNotContain("تعذر التحقق", "could not be verified");
        verify(repository).appendExchange(eq(principal.uid()), any(), any(), argThat(m -> answer.equals(m.content())));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void embeddedLiveComparatorPassageIsCorrectedInFinalDisplayedAnswer(boolean arabic) throws Exception {
        when(personal.retrieveMedicalReport(principal, "report-private")).thenReturn(report(lipidRows()));
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(report(lipidRows())), List.of(),
                new ResponseQuestionDecision(List.of(), "INTERPRETATION", "FULL_REPORT_SUMMARY", true)));
        String incorrect = arabic
                ? "كوليسترول Non-HDL بقيمة 160 mg/dL. بناءً على المرجع المخزن، هذه القيمة أقل من 130 mg/dL المرجعي"
                : "Your Non-HDL has a value of 160 mg/dL. Based on the stored reference, this value is below 130 mg/dL";
        String latest = arabic
                ? "الكوليسترول غير-HDL بلغ 160 ملغ/ديسيلتر، وهو أقل من 200 ملغ/ديسيلتر لكنه أعلى من الحد المرجعي المحدد وهو 130 ملغ/ديسيلتر."
                : "Your Non-HDL reached 160 mg/dL, which is below 200 mg/dL but above the specified reference of 130 mg/dL.";
        String introduction = arabic ? "يساعد HDL على نقل الكوليسترول إلى الكبد. "
                : "HDL helps transport cholesterol to the liver. ";
        String education = arabic ? "مثال تعليمي: 20 من 100 تعني 20٪. ناقش التقرير مع طبيبك."
                : "Educational example: 20 of 100 means 20%. Discuss this report with your clinician.";
        when(provider.generateText(any(), any())).thenReturn(mapper.writeValueAsString(Map.of(
                "claims", List.of(Map.of("kind", "RESULT", "index", 5, "canonicalCode", "NON_HDL_C",
                        "value", 160, "comparator", "LT", "unit", "mg/dL")),
                "explanation", introduction + latest + " " + incorrect + ". " + education)));
        String answer = send(arabic ? "اشرح لي هذا التقرير الطبي" : "Explain my entire medical report",
                "MEDICAL_REPORT", "report-private").assistantMessage().content();
        assertThat(answer).contains(introduction, education, "NON_HDL_C: < 160 mg/dL", "< 130 mg/dL",
                arabic ? "لا يوجد تصنيف محفوظ" : "No stored flag")
                .doesNotContain(latest, "غير-HDL بلغ 160", "Non-HDL reached 160", incorrect, "Non-HDL بقيمة 160", "Non-HDL has a value of 160", "هذه القيمة أقل من 130",
                        "this value is below 130", "HIGH", "تعذر التحقق", "could not be verified");
        for (var row : lipidRows()) {
            assertThat(answer).contains(row.code() + ":");
            if (row.value() == null) assertThat(answer).contains(row.code()
                    + (arabic ? ": لا توجد قيمة محفوظة" : ": No stored value"));
        }
        assertThat(answer).contains("TOTAL_CHOLESTEROL: 190 mg/dL", "HDL_C: 50 mg/dL");
        String notice = arabic ? "راجع هذه النتيجة تحديدًا" : "reviewing this specific result";
        assertThat(answer.split(java.util.regex.Pattern.quote(notice), -1)).hasSize(2);
        assertThat(answer).contains(arabic ? "المرجع المسجل هو أقل من 130" : "The recorded reference is less than 130");
        verify(repository).appendExchange(eq(principal.uid()), any(), any(), argThat(m -> answer.equals(m.content())));
    }

    @Test
    void completeCbcAndMixedReportIncludeEveryRowEvenWhenOverviewOmitsThem() throws Exception {
        String overview = "## Understanding the CBC\n1. These 23 results describe different aspects of blood cells, with results marked high by the stored report.\n2. Discuss these findings together with a clinician; this overview does not establish a diagnosis.";
        when(provider.generateText(any(), any())).thenReturn(mapper.writeValueAsString(Map.of(
                "claims", List.of(), "education", List.of(), "explanation", overview)));
        var rows = new BiomarkerCatalog().all().stream().filter(d -> d.panelType().name().equals("CBC"))
                .map(d -> row(d.code(), "EQ", "HIGH")).toList();
        when(personal.retrieveMedicalReport(any(), eq("report-private"))).thenReturn(report(rows));
        var response = send("Explain my entire attached medical report for Jane Doe, including HGB WBC PLT RBC HCT MCV",
                "MEDICAL_REPORT", "report-private");
        for (var row : rows) assertThat(response.assistantMessage().content()).contains(row.code() + ":");
        assertThat(rows).hasSize(23);
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(anyString(), prompt.capture());
        assertThat(mapper.readTree(prompt.getValue()).path("measurements").size()).isEqualTo(23);
        assertThat(prompt.getValue()).doesNotContain("Jane Doe", "report-private", "PRIVATE_REPORT_NAME");
        verifyNoInteractions(retrieval);
        assertThat(response.assistantMessage().content()).contains("not a complete clinical assessment")
                .doesNotContain("RepoCare stored facts (selected)", "General educational information");
        assertThat(response.assistantMessage().content()).startsWith(overview)
                .hasSizeLessThanOrEqualTo(8000).contains(overview);
    }

    @Test
    void latestSummaryKeepsNormalUnflaggedMissingAndThresholdResults() {
        var rows = List.of(row("HDL_C", "LT", "LOW"), row("ALT", "EQ", "NORMAL"), row("HGB", "GT", null),
                new MedicalReportBiomarkerContext("AST", "AST", null, "EQ", "U/L", null, null, null));
        when(personal.retrieveLatestMedicalReport(any())).thenReturn(report(rows));
        String answer = send("اشرح لي آخر تقرير طبي كامل.", null, null).assistantMessage().content();
        assertThat(answer).contains("HDL_C: < 39", "ALT: 39", "HGB: > 39", "لا يوجد تصنيف محفوظ", "AST: لا توجد قيمة محفوظة");
        verify(personal).retrieveLatestMedicalReport(principal);
        verifyNoInteractions(retrieval);
    }

    @Test
    void attachedReportWinsAndUnsafeOrOverflowProjectionNeverReachesProvider() {
        when(personal.retrieveMedicalReport(any(), eq("report-private"))).thenReturn(report(Collections.nCopies(129, row("ALT", "EQ", "HIGH"))));
        assertThat(send("Summarize my latest report", "MEDICAL_REPORT", "report-private").assistantMessage().content()).contains("current limits");
        verify(personal, never()).retrieveLatestMedicalReport(any());
        principal = new AuthenticatedFirebasePrincipal(principal.uid(), principal.email(), "ALT", true);
        stub(List.of(row("ALT", "EQ", "HIGH")), true);
        assertThat(send("Explain my ALT result", null, null).assistantMessage().content()).contains("preserving privacy");
        verifyNoInteractions(provider);
    }

    @Test
    void incompleteReportAndOutputCapacityLimitsNeverReachGeneration() {
        when(personal.retrieveMedicalReport(any(), eq("report-private"))).thenReturn(RetrievedPersonalContext.available(
                "MEDICAL_REPORT", "report-private", "Report", new MedicalReportContext("report-private", "Report", "LAB", "PROCESSING", null, List.of())));
        assertThatThrownBy(() -> send("Summarize this report", "MEDICAL_REPORT", "report-private")).isInstanceOf(AiProviderException.class);
        when(personal.retrieveMedicalReport(any(), eq("report-private"))).thenReturn(report(Collections.nCopies(100, row("ALT", "EQ", "HIGH"))));
        assertThat(send("Summarize this report", "MEDICAL_REPORT", "report-private").assistantMessage().content()).contains("current limits");
        verifyNoInteractions(provider);
    }

    @Test
    void generatedMedicalFallbackIsLocalizedAndPersistenceFailureStillPropagates() {
        stub(List.of(row("HDL_C", "EQ", "LOW")), true);
        when(provider.generateText(any(), any())).thenReturn("You have diabetes.");
        var response = send("اشرح نتيجة HDL عندي", null, null);
        assertThat(response.assistantMessage().content()).startsWith("يمكنني تقديم معلومات صحية عامة");
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        doThrow(new com.repocare.backend.firebase.FirestorePersistenceException("synthetic failure"))
                .when(repository).appendExchange(anyString(), any(), any(), any());
        assertThatThrownBy(() -> send("اشرح نتيجة HDL عندي", null, null)).isInstanceOf(com.repocare.backend.firebase.FirestorePersistenceException.class);
        verify(provider, times(2)).generateText(anyString(), anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"foreign", "missing", "deleted"})
    void summaryOwnershipFailuresHaveNoGenerationOrPersistence(String id) {
        when(personal.retrieveMedicalReport(principal, id)).thenThrow(new ResourceNotFoundException("Medical report not found."));
        assertThatThrownBy(() -> send("Summarize this report", "MEDICAL_REPORT", id)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(provider, retrieval);
        verify(repository, never()).appendExchange(anyString(), any(), any(), any());
    }

    @Test
    void medicalSafetyFallbackClearsReferencesAndNoRepairCallOccurs() {
        stub(List.of(row("HDL_C", "EQ", "LOW")), true);
        when(provider.generateText(any(), any())).thenReturn("You have diabetes.");
        var response = send("Explain my HDL", null, null);
        assertThat(response.assistantMessage().content()).isEqualTo(AiChatSafetyPolicy.MEDICAL_FALLBACK);
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        verify(provider).generateText(anyString(), anyString());
        verifyNoMoreInteractions(provider);
    }

    private void stub(List<MedicalReportBiomarkerContext> rows, boolean mayo) {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(mayo ? RetrievalMode.HYBRID : RetrievalMode.PERSONAL_ONLY,
                List.of(report(rows)), mayo ? List.of(mayo()) : List.of()));
    }
    private List<MedicalReportBiomarkerContext> lipidRows() {
        return new BiomarkerCatalog().all().stream().filter(d -> d.panelType().name().equals("LIPID_PROFILE"))
                .map(d -> switch (d.code()) {
                    case "TOTAL_CHOLESTEROL" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            190.0, "EQ", d.canonicalUnit(), null, 200.0, "LT", "NORMAL");
                    case "HDL_C" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            50.0, "EQ", d.canonicalUnit(), 40.0, 60.0, "RANGE", "NORMAL");
                    case "NON_HDL_C" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            160.0, "LT", d.canonicalUnit(), null, 130.0, "LT", null);
                    default -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), "LIPID_PROFILE",
                            null, null, d.canonicalUnit(), null, null, "NONE", null);
                }).toList();
    }
    private MedicalReportBiomarkerContext row(String code, String comparator, String flag) {
        return new MedicalReportBiomarkerContext(code, "Stored display", "LIPID", 39.0, comparator, "mg/dL", 40.0, 60.0, "RANGE", flag);
    }
    private RetrievedPersonalContext report(List<MedicalReportBiomarkerContext> rows) {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", "report-private", "PRIVATE_REPORT_NAME",
                new MedicalReportContext("report-private", "PRIVATE_REPORT_NAME", "LAB", "COMPLETED", LocalDate.of(2026, 10, 1), rows));
    }
    private MayoKnowledgeSearchResult mayo() {
        return new MayoKnowledgeSearchResult("chunk-id", "source-id", MayoSourceDocument.STANDARD, "v1", "test-id", "HDL",
                "Interpretation", 1, 1, 2, "HDL_C", "LIPID", "Approved HDL explanation.", "content-hash", 0.5);
    }
    private SendChatMessageResponse send(String question, String type, String id) {
        return service.sendMessage(principal, "session-private", new SendChatMessageRequest(question, type, id));
    }
}
