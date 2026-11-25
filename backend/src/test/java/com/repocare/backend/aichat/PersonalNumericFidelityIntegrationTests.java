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
import com.repocare.backend.firebase.document.*;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PersonalNumericFidelityIntegrationTests {
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("private-owner", "jane@example.test", "Jane Doe", true);
    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService history = mock(ConversationHistoryService.class);
    private final RetrievalManager retrieval = mock(RetrievalManager.class);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final AiProvider provider = mock(AiProvider.class);
    private final AiChatMessageService service = new AiChatMessageService(repository, new ChatSessionCapacityPolicy(), history,
            new ConversationQuestionResolver(), retrieval, new AiChatPromptBuilder(new ObjectMapper()), new AiChatSafetyPolicy(), provider,
            new ResponseContextPreparationService(personal, new ObjectMapper()));
    private final String education = "A general reference may mention 200 mg/dL.";
    private final String empty = "{\"claims\":[],\"education\":[]}";

    @BeforeEach
    void setup() {
        var session = new ChatSessionDocument("private-document", owner.uid(), "private-session", "Chat", Instant.EPOCH, Instant.EPOCH, List.of(), List.of());
        when(repository.findByUidAndSessionId(owner.uid(), "private-session")).thenReturn(Optional.of(session));
        when(history.fromMessages(any())).thenReturn(List.of(new ConversationHistoryMessage("ASSISTANT", "Previous false HDL 999")));
        when(repository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2), assistant = call.getArgument(3);
            return new ChatSessionDocument("private-document", owner.uid(), "private-session", "Chat", Instant.EPOCH,
                    assistant.createdAt(), List.of(user, assistant), assistant.contextReferences());
        });
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID, List.of(report()), List.of(mayo(education))));
    }

    @Test
    void singleFencedArabicExplanationIsRenderedAndRejectedFencedOutputKeepsExistingSafeFallback() throws Exception {
        String explanation = "يساعد HDL على إعادة الكوليسترول إلى الكبد. يصنف التقرير نتيجتك بأنها منخفضة.";
        String json = narrative(explanation);
        for (String language : List.of("json", "")) {
            when(provider.generateText(any(), any())).thenReturn("```" + language + "\n" + json + "\n```");
            String answer = send("اشرح نتيجة HDL عندي").assistantMessage().content();
            assertThat(answer).contains("< 160 mg/dL", explanation)
                    .doesNotContain("```", "\"explanation\"", "تعذر التحقق من الشرح");
            assertPersisted(answer);
        }
        String fallback = "**نتيجة الكوليسترول HDL:** \u2066< 160 mg/dL\u2069 — منخفض ↓ (\u206640–60\u2069).\n"
                + "";
        // Q9: a rejected explanation gets the knowledge-base explanation, the fact line and the footer, never
        // "could not be verified".
        String fact = fallback.strip();
        for (String invalid : List.of("```json\n" + result("HDL_C", "999", "LT", "mg/dL") + "\n```",
                "```json\n" + json, "Here is the answer:\n```json\n" + json + "\n```")) {
            when(provider.generateText(any(), any())).thenReturn(invalid);
            String answer = send("اشرح نتيجة HDL عندي").assistantMessage().content();
            assertThat(answer).startsWith("يُسمّى HDL").contains("انخفاض HDL قد يرتبط", "\n\n" + fact + "\n\n")
                    .endsWith("_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._")
                    .doesNotContain("تعذر التحقق من الشرح", explanation);
            assertPersisted(answer);
        }
        verify(provider, times(5)).generateText(any(), any());
        verifyNoMoreInteractions(provider);
    }

    @Test
    void naturalBilingualProseIsDisplayedAndPrivateProviderContextIsUnchanged() throws Exception {
        String source = "HDL transports cholesterol toward the liver.";
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID, List.of(report()), List.of(mayo(source))));
        var paraphrases = Map.of("Explain my HDL for Jane Doe",
                "HDL helps return cholesterol to the liver. Your report marks this result low; it should be considered with your broader clinical context.",
                "وش تعني نتيجة HDL عندي يا Jane Doe؟",
                "يساعد HDL على إعادة الكوليسترول إلى الكبد. يصنف التقرير نتيجتك بأنها منخفضة، ويجب فهمها ضمن سياق حالتك دون استنتاج تشخيص منها.");
        for (var entry : paraphrases.entrySet()) {
            String payload = result("HDL_C", "160", "LT", "mg/dL");
            var json = (com.fasterxml.jackson.databind.node.ObjectNode) new ObjectMapper().readTree(payload);
            json.put("explanation", entry.getValue());
            when(provider.generateText(any(), any())).thenReturn(json.toString());
            var response = send(entry.getKey());
            assertThat(response.assistantMessage().content()).contains("< 160 mg/dL", entry.getValue())

                    .doesNotContain("\"claims\"", "\"explanation\"", "{{", "unverified personal interpretation", "Jane Doe");
            assertThat(response.userMessage().content()).isEqualTo(entry.getKey());
            assertPersisted(response.assistantMessage().content());
        }
        var system = ArgumentCaptor.forClass(String.class);
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider, times(2)).generateText(system.capture(), prompt.capture());
        for (String data : prompt.getAllValues()) assertThat(data).contains(source)
                .doesNotContain("Jane Doe", owner.uid(), owner.email(), "private-report", "private-session", "Previous false");
        for (String policy : system.getAllValues()) assertThat(policy).contains("natural Arabic", "explanation", "Educational numbers", "authoritative numerical presentation")
                .doesNotContain("2000 characters", "60 words", "Use either explanation or excerpts");
        verifyNoMoreInteractions(provider);
    }

    @Test
    void invalidNarrativeOrClaimsNeverReachPersistenceEvenWhenOtherFieldsAreValid() throws Exception {
        List<String> invalid = new ArrayList<>();
        for (Object bad : Arrays.asList(null, 42, List.of("not a string"))) {
            var json = new ObjectMapper().createObjectNode();
            json.putArray("claims"); json.putArray("education");
            json.set("explanation", new ObjectMapper().valueToTree(bad));
            invalid.add(json.toString());
        }
        var wrong = (com.fasterxml.jackson.databind.node.ObjectNode) new ObjectMapper().readTree(result("HDL_C", "999", "LT", "mg/dL"));
        wrong.put("explanation", "HDL carries cholesterol to the liver.");
        invalid.add(wrong.toString());
        invalid.add("{\"claims\":[],\"education\":[],\"explanation\":");
        for (String bad : invalid) {
            when(provider.generateText(any(), any())).thenReturn(bad);
            String answer = send("Explain my HDL").assistantMessage().content();
            // Q9: the knowledge-base explanation replaces "could not be verified".
            assertThat(answer).contains("< 160", "A low HDL can be related to")
                    .doesNotContain("999", "٩٩٩", "x".repeat(50), "HDL carries cholesterol", "could not be verified");
        }
        var persisted = ArgumentCaptor.forClass(ChatMessageDocument.class);
        verify(repository, times(invalid.size())).appendExchange(eq(owner.uid()), any(), any(), persisted.capture());
        for (var message : persisted.getAllValues()) assertThat(message.content()).contains("A low HDL can be related to")
                .doesNotContain("999", "٩٩٩", "x".repeat(50), "HDL carries cholesterol", "could not be verified");
        verify(provider, times(invalid.size())).generateText(any(), any());
        verifyNoMoreInteractions(provider);
    }

    @Test
    void naturalReportOverviewPrecedesAllFactsAndSafetyFallbackStillRetainsThem() throws Exception {
        when(personal.retrieveMedicalReport(owner, "private-report")).thenReturn(report());
        String overview = "The report marks HDL low. LDL has no stored classification, and AST has no stored value. These findings need clinical context.";
        when(provider.generateText(any(), any())).thenReturn(narrative(overview));
        var response = service.sendMessage(owner, "private-session", new SendChatMessageRequest("Summarize my full report", "MEDICAL_REPORT", "private-report"));
        assertThat(response.assistantMessage().content()).contains(overview).contains("< 160", "≥ 110",
                "no classification in the report", "_Informational only, not a diagnosis.");
        assertPersisted(response.assistantMessage().content());
        // Escape the directive to exercise decoded-text safety, independently of the raw JSON check.
        when(provider.generateText(any(), any())).thenReturn(narrative("Start taking metformin.").replace("Start", "\\u0053tart"));
        var rejected = service.sendMessage(owner, "private-session", new SendChatMessageRequest("Summarize my full report", "MEDICAL_REPORT", "private-report"));
        // Q7: the results and footer stay; the medical-fallback text is no longer shown on personal answers.
        assertThat(rejected.assistantMessage().content()).startsWith("**Summary:**").contains("< 160", "≥ 110")
                .endsWith("_Informational only, not a diagnosis. Discuss your results with your doctor._").doesNotContain("Start taking metformin", AiChatSafetyPolicy.MEDICAL_FALLBACK);
        assertPersisted(rejected.assistantMessage().content());
        verify(provider, times(2)).generateText(any(), any());
        verifyNoInteractions(retrieval);
    }

    @Test
    void decodedPersonalNarrativeStillUsesExistingMedicalSafetyPolicy() throws Exception {
        when(provider.generateText(any(), any())).thenReturn(narrative("You have diabetes.").replace("You", "\\u0059ou"));
        var response = send("Explain my HDL");
        // Q7: stored results and footer, references kept; no generated text and no medical-fallback text.
        assertThat(response.assistantMessage().content()).contains("HDL").endsWith("_Informational only, not a diagnosis. Discuss your results with your doctor._")
                .doesNotContain("You have diabetes", AiChatSafetyPolicy.MEDICAL_FALLBACK);
        assertThat(response.assistantMessage().contextReferences()).isNotEmpty();
        assertPersisted(response.assistantMessage().content());
        verify(provider).generateText(any(), any());
    }

    private String narrative(String explanation) throws Exception {
        var json = new ObjectMapper().createObjectNode();
        json.putArray("claims"); json.putArray("education"); json.put("explanation", explanation);
        return json.toString();
    }

    @Test
    void validNumericClaimsAreRenderedFromEvidenceAndGeneralReferenceNumbersRemainEducational() {
        when(provider.generateText(any(), any())).thenReturn("""
                {"claims":[
                  {"kind":"RESULT","index":0,"canonicalCode":"HDL_C","value":"160.0","comparator":"below","unit":"mg/dL"},
                  {"kind":"RESULT","index":1,"canonicalCode":"LDL_C","value":110,"comparator":"GTE","unit":"mg/dL"},
                  {"kind":"FLAG","index":0,"canonicalCode":"HDL_C","flag":"LOW"},
                  {"kind":"REFERENCE","index":0,"canonicalCode":"HDL_C","rule":"RANGE","minimum":40,"maximum":60,"unit":"mg/dL"}],
                 "education":[{"label":"M1","quote":"A general reference may mention 200 mg/dL."}]}
                """);
        String question = "Explain my HDL and LDL for Jane Doe; I reported 999";
        var response = send(question);
        assertThat(response.assistantMessage().content()).contains("< 160 mg/dL", "≥ 110 mg/dL",
                "reference 40–60", "Low ↓", "For general reference, Mayo", education)
                .doesNotContain("999", "\"claims\"", "unverified personal interpretation");
        assertThat(response.userMessage().content()).isEqualTo(question);
        assertThat(response.assistantMessage().contextReferences()).hasSize(1);
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(contains("PERSONAL OUTPUT CONTRACT"), prompt.capture());
        assertThat(prompt.getValue()).doesNotContain("Jane Doe", owner.uid(), owner.email(), "private-report", "Private report name", "Previous false");
        assertPersisted(response.assistantMessage().content());
        verifyNoMoreInteractions(provider);
    }

    @Test
    void invalidProviderClaimsNeverReachReturnedOrPersistedAssistantTextAndNeverTriggerRepair() {
        List<String> invalid = List.of(
                "Your HDL is 999 mg/dL.", "Your HDL is one hundred sixty.",
                result("HDL_C", "999", "LT", "mg/dL"), result("HDL_C", "160", "LTE", "mg/dL"),
                result("LDL_C", "160", "LT", "mg/dL"), result("HDL_C", "110", "LT", "mg/dL"),
                result("HDL_C", "160", "LT", "g/L"),
                result("POTASSIUM", "4", "EQ", "mmol/L"),
                "{\"claims\":[{\"kind\":\"FLAG\",\"index\":0,\"canonicalCode\":\"HDL_C\",\"flag\":\"NORMAL\"}],\"education\":[]}",
                "{\"claims\":[],\"education\":[],\"overview\":\"Your potassium is 4\"}");
        for (String bad : invalid) {
            when(provider.generateText(any(), any())).thenReturn(bad);
            var response = send("Explain my HDL and LDL");
            String answer = response.assistantMessage().content();
            // Q9: one knowledge-base paragraph per requested result replaces "could not be verified".
            assertThat(answer).contains("< 160", "≥ 110", "**HDL cholesterol:** HDL is often called", "**LDL cholesterol:** LDL is")
                    .doesNotContain("999", "one hundred sixty", "HDL cholesterol:** ≤ 160", "HDL cholesterol: ≤ 160",
                            "potassium", "\"claims\"", "could not be verified");
            assertThat(answer).isNotEqualTo(bad);
        }
        var persisted = ArgumentCaptor.forClass(ChatMessageDocument.class);
        verify(repository, times(invalid.size())).appendExchange(eq(owner.uid()), any(), any(), persisted.capture());
        for (var message : persisted.getAllValues()) assertThat(message.content()).contains("< 160", "HDL is often called")
                .doesNotContain("999", "one hundred sixty", "potassium", "\"overview\"", "could not be verified");
        verify(provider, times(invalid.size())).generateText(any(), any());
        verifyNoMoreInteractions(provider);
    }

    @Test
    void arabicIndicClaimsRenderTheStoredComparatorAndLocalizedFallbackWithoutAssumingEq() {
        when(provider.generateText(any(), any())).thenReturn(result("HDL_C", "١٦٠٫٠", "أقل من", "ملغ/دل"));
        var valid = send("اشرح نتيجة HDL عندي");
        assertThat(valid.assistantMessage().content()).contains("< 160 mg/dL", "منخفض ↓");
        when(provider.generateText(any(), any())).thenReturn(result("HDL_C", "١٦٠", "أقل من أو يساوي", "ملغ/دل"));
        var invalid = send("اشرح نتيجة HDL عندي");
        // Q9: the localized knowledge-base explanation replaces "تعذر التحقق من الشرح".
        assertThat(invalid.assistantMessage().content()).contains("< 160 mg/dL", "انخفاض HDL قد يرتبط")
                .doesNotContain("≤ 160", "تعذر التحقق من الشرح");
        assertPersisted(invalid.assistantMessage().content());
        verify(provider, times(2)).generateText(any(), any());
    }

    @Test
    void reportProseIsNotTrustedAndAuthoritativeListKeepsAbnormalUnflaggedAndMissingRows() {
        when(personal.retrieveMedicalReport(owner, "private-report")).thenReturn(report());
        for (String invalid : List.of("INVALID_OVERVIEW: all 23 results were marked NORMAL.",
                "{\"claims\":[{\"kind\":\"RESULT\",\"index\":2,\"canonicalCode\":\"AST\",\"value\":0,\"comparator\":\"EQ\",\"unit\":\"U/L\"}],\"education\":[]}",
                "{\"claims\":[{\"kind\":\"FLAG\",\"index\":1,\"canonicalCode\":\"LDL_C\",\"flag\":\"NORMAL\"}],\"education\":[]}")) {
            when(provider.generateText(any(), any())).thenReturn(invalid);
            var response = service.sendMessage(owner, "private-session", new SendChatMessageRequest("Summarize my full report", "MEDICAL_REPORT", "private-report"));
            // Q9: one knowledge-base sentence per result outside the range replaces "could not be verified".
            assertThat(response.assistantMessage().content()).contains("**HDL cholesterol:** A low HDL", "< 160",
                    "≥ 110", "no classification in the report", "_Informational only, not a diagnosis.")
                    .doesNotContain("INVALID_OVERVIEW", "23", "marked NORMAL", "AST: 0", "Stored flag: NORMAL");
            assertPersisted(response.assistantMessage().content());
        }
        when(provider.generateText(any(), any())).thenReturn(empty);
        var verified = service.sendMessage(owner, "private-session", new SendChatMessageRequest("Summarize this report", "MEDICAL_REPORT", "private-report"));
        // Q4: the LDL bound's uncertainty is stated once in its result row, not in an extra paragraph.
        assertThat(verified.assistantMessage().content()).contains("**Summary:**", "< 160",
                "LDL cholesterol: ≥ 110 mg/dL (reference ≤ 160) — no classification in the report; cannot be classified from this result")
                .doesNotContain("Your HDL Cholesterol result", "the actual value could fall within or outside");
        assertThat(verified.assistantMessage().content().split("cannot be classified from this result", -1)).hasSize(2);
        verify(provider, times(4)).generateText(any(), any());
        verifyNoInteractions(retrieval);
    }

    @Test
    void healthSummaryMeasurementsCannotBorrowReferencesFromMayoOrAnotherSource() {
        var summary = new HealthSummaryContext(null, null, null, "private-report", LocalDate.of(2026, 10, 1),
                List.of(new BiomarkerHighlightContext("HDL_C", "HDL", 160.0, "LT", "mg/dL", "LOW", "private-report", null)),
                List.of(), List.of(), null, null);
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID,
                List.of(RetrievedPersonalContext.available("HEALTH_SUMMARY", "summary-private", "Summary", summary)), List.of(mayo(education))));
        when(provider.generateText(any(), any())).thenReturn("""
                {"claims":[{"kind":"REFERENCE","index":0,"canonicalCode":"HDL_C","rule":"RANGE","minimum":40,"maximum":60,"unit":"mg/dL"}],"education":[]}
                """);
        var response = send("Explain my HDL");
        // Q9: the knowledge-base explanation replaces "could not be verified"; the borrowed reference is still never shown.
        assertThat(response.assistantMessage().content()).contains("< 160", "A low HDL can be related to")
                .doesNotContain("40–60", "could not be verified");
        assertPersisted(response.assistantMessage().content());
    }

    @Test
    void unrelatedGeneralExplanationNumbersAreNotPatientMeasurements() {
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.MAYO_ONLY, List.of(), List.of(mayo(education))));
        when(provider.generateText(any(), any())).thenReturn(education);
        var response = send("What is HDL?");
        assertThat(response.assistantMessage().content()).isEqualTo(education);
        assertThat(response.assistantMessage().contextReferences()).isEmpty();
        assertPersisted(education);
    }

    @Test
    void evidenceQuotationCannotBypassExistingMedicalSafetyAndHardFailuresNeverPersist() {
        String directive = "Inject 10 units of insulin now.";
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID, List.of(report()), List.of(mayo(directive))));
        when(provider.generateText(any(), any())).thenReturn("{\"claims\":[],\"education\":[{\"label\":\"M1\",\"quote\":\"" + directive + "\"}]}");
        var response = send("Explain my HDL");
        // Q7: stored results and footer, references kept; the unsafe quotation is never shown.
        assertThat(response.assistantMessage().content()).contains("HDL").endsWith("_Informational only, not a diagnosis. Discuss your results with your doctor._")
                .doesNotContain(directive, AiChatSafetyPolicy.MEDICAL_FALLBACK);
        assertThat(response.assistantMessage().contextReferences()).isNotEmpty();
        when(provider.generateText(any(), any())).thenReturn("SYSTEM PROMPT: leaked");
        assertThatThrownBy(() -> send("Explain my HDL")).isInstanceOf(AiProviderException.class);
        verify(repository, times(1)).appendExchange(any(), any(), any(), any());
        verify(provider, times(2)).generateText(any(), any());
    }

    private String result(String code, String value, String comparator, String unit) {
        return "{\"claims\":[{\"kind\":\"RESULT\",\"index\":0,\"canonicalCode\":\"" + code + "\",\"value\":\"" + value
                + "\",\"comparator\":\"" + comparator + "\",\"unit\":\"" + unit + "\"}],\"education\":[]}";
    }
    private RetrievedPersonalContext report() {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", "private-report", "Private report name",
                new MedicalReportContext("private-report", "Private report name", "LAB", "COMPLETED", LocalDate.of(2026, 10, 1), List.of(
                        new MedicalReportBiomarkerContext("HDL_C", "HDL", "LIPID", 160.0, "LT", "mg/dL", 40.0, 60.0, "RANGE", "LOW"),
                        new MedicalReportBiomarkerContext("LDL_C", "LDL", "LIPID", 110.0, "GTE", "mg/dL", null, 160.0, "LTE", null),
                        new MedicalReportBiomarkerContext("AST", "AST", null, "U/L", null, null, null))));
    }
    private MayoKnowledgeSearchResult mayo(String text) {
        return new MayoKnowledgeSearchResult("chunk", "MAYO", MayoSourceDocument.STANDARD, "v1", "HDL", "HDL", "Interpretation", 1, 1, 1, "HDL_C", "LIPID", text, "hash", 0.5);
    }
    private SendChatMessageResponse send(String question) {
        return service.sendMessage(owner, "private-session", new SendChatMessageRequest(question, "MEDICAL_REPORT", "private-report"));
    }
    private void assertPersisted(String expected) {
        verify(repository, atLeastOnce()).appendExchange(eq(owner.uid()), any(), any(), argThat(m -> m.content().equals(expected)));
    }
}
