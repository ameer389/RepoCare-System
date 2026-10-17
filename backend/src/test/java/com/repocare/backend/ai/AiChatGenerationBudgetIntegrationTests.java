package com.repocare.backend.ai;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.chat.*;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.retrieval.*;
import com.repocare.backend.aichat.AiChatMessageService;
import com.repocare.backend.aichat.ChatSessionCapacityPolicy;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AiChatGenerationBudgetIntegrationTests {

    @ParameterizedTest
    @ValueSource(strings = {"end_turn", "max_tokens"})
    void chatUsesScopedBudgetAndPreservesCompletionProtection(String stopReason) {
        RestClient.Builder builder = spy(RestClient.builder());
        var server = MockRestServiceServer.bindTo(builder).build();
        // Keep the mock HTTP transport when production configuration applies its timeout factory.
        doReturn(builder).when(builder).requestFactory(any(ClientHttpRequestFactory.class));
        var repository = mock(ChatSessionRepository.class);
        var history = mock(ConversationHistoryService.class);
        var retrieval = mock(RetrievalManager.class);
        var principal = new AuthenticatedFirebasePrincipal("uid", null, null, true);
        var owned = new ChatSessionDocument("doc", "uid", "session", "Title", Instant.EPOCH,
                Instant.EPOCH, List.of(), List.of());
        when(repository.findByUidAndSessionId("uid", "session")).thenReturn(Optional.of(owned));
        when(history.load(principal, "session")).thenReturn(List.of());
        when(retrieval.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.NONE, List.of(), List.of()));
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
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(AiProvider.class)).isSameAs(context.getBean("aiProvider"))
                            .isNotSameAs(context.getBean("aiChatProvider"));
                    server.expect(once(), requestTo("https://api.anthropic.com/v1/messages"))
                            .andExpect(jsonPath("$.max_tokens").value(1024))
                            .andExpect(jsonPath("$.system").value(new AiChatSafetyPolicy().systemPrompt()))
                            .andExpect(jsonPath("$.messages[0].content").value(
                                    org.hamcrest.Matchers.containsString("approximately 80–150 words")))
                            .andRespond(withSuccess("""
                                    {"content":[{"type":"text","text":"General educational answer."}],
                                     "stop_reason":"%s","usage":{"input_tokens":20,"output_tokens":1024}}
                                    """.formatted(stopReason), MediaType.APPLICATION_JSON));
                    server.expect(once(), requestTo("https://api.anthropic.com/v1/messages"))
                            .andExpect(jsonPath("$.max_tokens").value(512))
                            .andRespond(withSuccess("""
                                    {"content":[{"type":"text","text":"Shared response."}],"stop_reason":"end_turn"}
                                    """, MediaType.APPLICATION_JSON));
                    var service = context.getBean(AiChatMessageService.class);
                    var request = new SendChatMessageRequest("Explain hemoglobin", null, null);
                    if (stopReason.equals("max_tokens")) {
                        assertThatThrownBy(() -> service.sendMessage(principal, "session", request))
                                .isInstanceOf(AiProviderException.class)
                                .extracting(error -> ((AiProviderException) error).reason())
                                .isEqualTo(AiProviderException.Reason.INVALID_RESPONSE);
                        verify(repository, never()).appendExchange(any(), any(), any(), any());
                    } else {
                        assertThat(service.sendMessage(principal, "session", request).assistantMessage().content())
                                .isEqualTo("General educational answer.");
                    }
                    assertThat(context.getBean(AiProvider.class).generateText("Shared system", "Shared user"))
                            .isEqualTo("Shared response.");
                    server.verify();
                });
    }
}
