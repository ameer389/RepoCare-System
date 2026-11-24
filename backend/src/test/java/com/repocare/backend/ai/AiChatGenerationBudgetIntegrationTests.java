package com.repocare.backend.ai;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.retrieval.*;
import com.repocare.backend.aichat.AiChatMessageService;
import com.repocare.backend.aichat.ChatSessionCapacityPolicy;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AiChatGenerationBudgetIntegrationTests {

    @ParameterizedTest
    @CsvSource({"CHAT,end_turn,1024", "CHAT,max_tokens,1024", "HDL,end_turn,1024", "HDL,max_tokens,1024",
            "LIPID_PROFILE,end_turn,6000", "LIPID_PROFILE,max_tokens,6000", "CBC,end_turn,6000", "CBC,max_tokens,6000"})
    void chatUsesScopedBudgetAndPreservesCompletionProtection(String scenario, String stopReason, int budget) throws Exception {
        boolean fullReport = scenario.equals("LIPID_PROFILE") || scenario.equals("CBC");
        boolean personalAnswer = !scenario.equals("CHAT");
        var mapper = new ObjectMapper();
        String generated = personalAnswer
                ? mapper.writeValueAsString(Map.of("claims", List.of(), "explanation", "يساعد هذا التقرير في فهم التحاليل ضمن سياق حالتك. ناقش النتائج مع الطبيب."))
                : "General educational answer.";
        String responseBody = mapper.writeValueAsString(Map.of("content", List.of(Map.of("type", "text", "text", generated)),
                "stop_reason", stopReason, "usage", Map.of("input_tokens", 20,
                        "output_tokens", stopReason.equals("max_tokens") ? budget : fullReport ? 1536 : 200)));
        RestClient.Builder builder = spy(RestClient.builder());
        var server = MockRestServiceServer.bindTo(builder).build();
        // Keep the mock HTTP transport when production configuration applies its timeout factory.
        doReturn(builder).when(builder).requestFactory(any(ClientHttpRequestFactory.class));
        var repository = mock(ChatSessionRepository.class);
        var history = mock(ConversationHistoryService.class);
        var retrieval = mock(RetrievalManager.class);
        var personal = mock(PersonalContextRetrievalService.class);
        var principal = new AuthenticatedFirebasePrincipal("uid", null, null, true);
        var owned = new ChatSessionDocument("doc", "uid", "session", "Title", Instant.EPOCH,
                Instant.EPOCH, List.of(), List.of());
        when(repository.findByUidAndSessionId("uid", "session")).thenReturn(Optional.of(owned));
        when(history.load(principal, "session")).thenReturn(List.of());
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
        var rows = rows(scenario.equals("CBC") ? "CBC" : "LIPID_PROFILE");
        var report = RetrievedPersonalContext.available("MEDICAL_REPORT", "report-private", "PRIVATE_NAME",
                new MedicalReportContext("report-private", "PRIVATE_NAME", scenario, "COMPLETED", null, rows));
        when(personal.retrieveMedicalReport(principal, "report-private")).thenReturn(report);
        if (scenario.equals("HDL")) {
            var evidence = new MayoKnowledgeSearchResult("chunk", "source", MayoSourceDocument.STANDARD, "v1", "test", "HDL",
                    "Interpretation", 1, 1, 2, "HDL_C", "LIPID", "Approved HDL explanation.", "hash", 0.5);
            when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.HYBRID, List.of(report), List.of(evidence)));
        }
        when(repository.appendExchange(eq("uid"), eq(owned), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2);
            ChatMessageDocument assistant = call.getArgument(3);
            return new ChatSessionDocument("doc", "uid", "session", "Title", Instant.EPOCH,
                    Instant.EPOCH, List.of(user, assistant), List.of());
        });

        new ApplicationContextRunner()
                .withUserConfiguration(AnthropicAiConfiguration.class, AiChatMessageService.class,
                        AiChatPromptBuilder.class, AiChatSafetyPolicy.class, ConversationQuestionResolver.class,
                        ChatSessionCapacityPolicy.class)
                .withPropertyValues("ANTHROPIC_API_KEY=synthetic-test-key")
                .withBean(RestClient.Builder.class, () -> builder)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(ChatSessionRepository.class, () -> repository)
                .withBean(ConversationHistoryService.class, () -> history)
                .withBean(RetrievalManager.class, () -> retrieval)
                .withBean(ResponseContextPreparationService.class, () -> new ResponseContextPreparationService(
                        personal, mapper))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(AiProvider.class)).isSameAs(context.getBean("aiProvider"))
                            .isNotSameAs(context.getBean("aiChatProvider"))
                            .isNotSameAs(context.getBean("aiFullReportProvider"));
                    server.expect(once(), requestTo("https://api.anthropic.com/v1/messages"))
                            .andExpect(jsonPath("$.max_tokens").value(budget))
                            .andExpect(jsonPath("$.model").value("claude-haiku-4-5-20251001"))
                            .andExpect(jsonPath("$.system").value(org.hamcrest.Matchers.startsWith(new AiChatSafetyPolicy().systemPrompt())))
                            .andExpect(jsonPath("$.messages[0].content").value(
                                    org.hamcrest.Matchers.containsString("minimizedCurrentQuestion")))
                            .andExpect(httpRequest -> {
                                var body = mapper.readTree(((org.springframework.mock.http.client.MockClientHttpRequest) httpRequest).getBodyAsString());
                                var prepared = mapper.readTree(body.path("messages").get(0).path("content").asText());
                                assertThat(prepared.path("measurements").size()).isEqualTo(fullReport ? rows.size() : personalAnswer ? 1 : 0);
                                assertThat(prepared.path("purpose").asText()).isEqualTo(fullReport ? "FULL_REPORT_SUMMARY"
                                        : personalAnswer ? "PERSONAL_INTERPRETATION" : "GENERAL_EXPLANATION");
                            })
                            .andRespond(withSuccess(responseBody, MediaType.APPLICATION_JSON));
                    server.expect(once(), requestTo("https://api.anthropic.com/v1/messages"))
                            .andExpect(jsonPath("$.max_tokens").value(512))
                            .andRespond(withSuccess("""
                                    {"content":[{"type":"text","text":"Shared response."}],"stop_reason":"end_turn"}
                                    """, MediaType.APPLICATION_JSON));
                    var service = context.getBean(AiChatMessageService.class);
                    var request = new SendChatMessageRequest(fullReport ? "اشرح هذا التقرير كامل" : personalAnswer ? "اشرح نتيجة HDL عندي" : "Hello",
                            personalAnswer ? "MEDICAL_REPORT" : null, personalAnswer ? "report-private" : null);
                    if (stopReason.equals("max_tokens")) {
                        assertThatThrownBy(() -> service.sendMessage(principal, "session", request))
                                .isInstanceOf(AiProviderException.class)
                                .extracting(error -> ((AiProviderException) error).reason())
                                .isEqualTo(AiProviderException.Reason.INVALID_RESPONSE);
                        verify(repository, never()).appendExchange(any(), any(), any(), any());
                    } else {
                        String answer = service.sendMessage(principal, "session", request).assistantMessage().content();
                        if (!personalAnswer) assertThat(answer).isEqualTo("General educational answer.");
                        else {
                            assertThat(answer).contains("يساعد هذا التقرير في فهم التحاليل ضمن سياق حالتك.").hasSizeLessThanOrEqualTo(8000);
                            if (fullReport) {
                                assertThat(rows).hasSize(scenario.equals("CBC") ? 23 : 8);
                                com.repocare.backend.ai.chat.PersonalResultAssertions.assertAvailableRows(answer, rows, true);
                                if (scenario.equals("LIPID_PROFILE")) assertThat(answer)
                                        .contains("الكوليسترول الكلي: \u2066190 mg/dL\u2069", "الكوليسترول HDL: \u206650 mg/dL\u2069",
                                                "الكوليسترول غير HDL: \u2066< 160 mg/dL\u2069", "بدون تصنيف في التقرير", "**غير متوفرة في هذا التقرير:** الدهون الثلاثية");
                            } else assertThat(answer).contains("الكوليسترول HDL", "\u206650 mg/dL\u2069").doesNotContain("TOTAL_CHOLESTEROL", "NON_HDL_C");
                        }
                    }
                    assertThat(context.getBean(AiProvider.class).generateText("Shared system", "Shared user"))
                            .isEqualTo("Shared response.");
                    server.verify();
                });
    }

    private List<MedicalReportBiomarkerContext> rows(String panel) {
        return new BiomarkerCatalog().all().stream().filter(d -> d.panelType().name().equals(panel))
                .map(d -> switch (d.code()) {
                    case "TOTAL_CHOLESTEROL" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), panel,
                            190.0, "EQ", d.canonicalUnit(), null, 200.0, "LT", "NORMAL");
                    case "HDL_C" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), panel,
                            50.0, "EQ", d.canonicalUnit(), 40.0, 60.0, "RANGE", "NORMAL");
                    case "NON_HDL_C" -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), panel,
                            160.0, "LT", d.canonicalUnit(), null, 130.0, "LT", null);
                    default -> new MedicalReportBiomarkerContext(d.code(), d.displayName(), panel,
                            panel.equals("CBC") ? 1.0 : null, panel.equals("CBC") ? "EQ" : null,
                            d.canonicalUnit(), null, null, "NONE", null);
                }).toList();
    }
}
