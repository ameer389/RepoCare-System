package com.repocare.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.twice;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AnthropicAiProviderTests {

    private MockRestServiceServer server;
    private AiTokenUsageTracker usageTracker;
    private AiProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("https://api.anthropic.test")
                .defaultHeader("x-api-key", "test-key")
                .defaultHeader("anthropic-version", "2023-06-01")
                .messageConverters(converters -> converters.add(
                        new MappingJackson2HttpMessageConverter(new ObjectMapper())));
        server = MockRestServiceServer.bindTo(builder).build();
        usageTracker = new AiTokenUsageTracker();
        provider = new AnthropicAiProvider(builder.build(), usageTracker);
    }

    @Test
    void extractsTextAndCapturesTokenUsage() {
        server.expect(once(), requestTo("https://api.anthropic.test/v1/messages"))
                .andExpect(method(POST))
                .andExpect(header("x-api-key", "test-key"))
                .andExpect(jsonPath("$.model").value(AnthropicAiProvider.MODEL))
                .andExpect(jsonPath("$.max_tokens").value(512))
                .andExpect(jsonPath("$.thinking").doesNotExist())
                .andRespond(withSuccess("""
                        {"content":[{"type":"text","text":"Clear answer."}],
                         "usage":{"input_tokens":12,"output_tokens":4}}
                        """, MediaType.APPLICATION_JSON));

        assertThat(provider.generateText("Be concise.", "Explain this.")).isEqualTo("Clear answer.");
        assertThat(usageTracker.inputTokens()).isEqualTo(12);
        assertThat(usageTracker.outputTokens()).isEqualTo(4);
        server.verify();
    }

    @Test
    void rejectsMalformedOrEmptyResponse() {
        server.expect(once(), requestTo("https://api.anthropic.test/v1/messages"))
                .andRespond(withSuccess("{\"content\":[]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> provider.generateText("System", "User"))
                .isInstanceOf(AiProviderException.class)
                .extracting(exception -> ((AiProviderException) exception).reason())
                .isEqualTo(AiProviderException.Reason.INVALID_RESPONSE);
        server.verify();
    }

    @Test
    void rejectsOutputExplicitlyStoppedByTokenLimitAndStillRecordsUsage() {
        server.expect(once(), requestTo("https://api.anthropic.test/v1/messages"))
                .andRespond(withSuccess("""
                        {"content":[{"type":"text","text":"{\\\"intent\\\":"}],
                         "stop_reason":"max_tokens",
                         "usage":{"input_tokens":20,"output_tokens":512}}
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> provider.generateText("System", "User"))
                .isInstanceOf(AiProviderException.class)
                .extracting(exception -> ((AiProviderException) exception).reason())
                .isEqualTo(AiProviderException.Reason.INVALID_RESPONSE);
        assertThat(usageTracker.inputTokens()).isEqualTo(20);
        assertThat(usageTracker.outputTokens()).isEqualTo(512);
        server.verify();
    }

    @Test
    void rejectsMalformedJsonWithoutExposingProviderBody() {
        server.expect(once(), requestTo("https://api.anthropic.test/v1/messages"))
                .andRespond(withSuccess("not-json", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> provider.generateText("System", "User"))
                .isInstanceOf(AiProviderException.class)
                .hasNoCause()
                .extracting(exception -> ((AiProviderException) exception).reason())
                .isEqualTo(AiProviderException.Reason.INVALID_RESPONSE);
        server.verify();
    }

    @Test
    void doesNotRetryAuthenticationFailure() {
        server.expect(once(), requestTo("https://api.anthropic.test/v1/messages"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> provider.generateText("System", "User"))
                .isInstanceOf(AiProviderException.class)
                .hasNoCause()
                .extracting(exception -> ((AiProviderException) exception).reason())
                .isEqualTo(AiProviderException.Reason.AUTHENTICATION);
        server.verify();
    }

    @Test
    void retriesRateLimitOnceThenReturnsProviderNeutralFailure() {
        server.expect(twice(), requestTo("https://api.anthropic.test/v1/messages"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> provider.generateText("System", "User"))
                .isInstanceOf(AiProviderException.class)
                .extracting(exception -> ((AiProviderException) exception).reason())
                .isEqualTo(AiProviderException.Reason.RATE_LIMITED);
        server.verify();
    }

    @Test
    void retriesServerFailureOnceThenSucceeds() {
        server.expect(once(), requestTo("https://api.anthropic.test/v1/messages"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(once(), requestTo("https://api.anthropic.test/v1/messages"))
                .andRespond(withSuccess("""
                        {"content":[{"type":"text","text":"Recovered."}],
                         "usage":{"input_tokens":2,"output_tokens":1}}
                        """, MediaType.APPLICATION_JSON));

        assertThat(provider.generateText("System", "User")).isEqualTo("Recovered.");
        server.verify();
    }

    @Test
    void doesNotRetryTransportFailure() {
        server.expect(once(), requestTo("https://api.anthropic.test/v1/messages"))
                .andRespond(request -> {
                    throw new IOException("Simulated connection failure");
                });

        assertThatThrownBy(() -> provider.generateText("System", "User"))
                .isInstanceOf(AiProviderException.class)
                .extracting(exception -> ((AiProviderException) exception).reason())
                .isEqualTo(AiProviderException.Reason.TEMPORARY_FAILURE);
        server.verify();
    }

    @Test
    void rejectsMissingApiKeyConfiguration() {
        AnthropicAiConfiguration configuration = new AnthropicAiConfiguration();

        assertThatThrownBy(() -> configuration.validateApiKey("  "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
    }
}
