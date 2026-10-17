package com.repocare.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.twice;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@ExtendWith(OutputCaptureExtension.class)
class AnthropicAiProviderLoggingTests {

    private static final String URL = "https://api.anthropic.test/v1/messages";
    private static final String PROMPT_SENTINEL = "PROMPT-SENTINEL-hemoglobin-13.2";
    private static final String SYSTEM_SENTINEL = "SYSTEM-PROMPT-SENTINEL";

    private MockRestServiceServer server;
    private AiProvider provider;
    private RestClient restClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("https://api.anthropic.test")
                .defaultHeader("x-api-key", "test-key-LOGCHECK")
                .messageConverters(converters -> converters.add(
                        new MappingJackson2HttpMessageConverter(new ObjectMapper())));
        server = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
        provider = new AnthropicAiProvider(restClient, new AiTokenUsageTracker());
    }

    @ParameterizedTest
    @ValueSource(ints = {512, 1024})
    void maxTokensRejectionLogsNumbersWithoutResponseText(int maxTokens, CapturedOutput output) {
        var usage = new AiTokenUsageTracker();
        provider = new AnthropicAiProvider(restClient, usage, maxTokens);
        server.expect(once(), requestTo(URL)).andRespond(withSuccess("""
                {"content":[{"type":"text","text":"RESPONSE-SENTINEL partial answer about ferritin"}],
                 "stop_reason":"max_tokens",
                 "usage":{"input_tokens":20,"output_tokens":%d}}
                """.formatted(maxTokens), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> provider.generateText(SYSTEM_SENTINEL, PROMPT_SENTINEL))
                .isInstanceOf(AiProviderException.class);

        assertThat(output.getOut()).containsPattern(
                "WARN .*Anthropic response rejected: stopReason=max_tokens outputTokens=" + maxTokens + " maxTokens=" + maxTokens);
        assertThat(usage.inputTokens()).isEqualTo(20);
        assertThat(usage.outputTokens()).isEqualTo(maxTokens);
        assertNoSensitiveContent(output);
        assertThat(output.getAll()).doesNotContain("RESPONSE-SENTINEL", "ferritin");
    }

    @Test
    void httpFailureLogsStatusErrorTypeAndEachAttemptWithoutBody(CapturedOutput output) {
        server.expect(twice(), requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\","
                        + "\"message\":\"BODY-SENTINEL upstream detail\"}}"));

        assertThatThrownBy(() -> provider.generateText(SYSTEM_SENTINEL, PROMPT_SENTINEL))
                .isInstanceOf(AiProviderException.class);

        String out = output.getOut();
        assertThat(out).containsPattern("WARN .*Anthropic request failed: status=503 providerErrorType=overloaded_error "
                + "reason=TEMPORARY_FAILURE attempt=1/2 willRetry=true");
        assertThat(out).containsPattern("WARN .*Anthropic request failed: status=503 providerErrorType=overloaded_error "
                + "reason=TEMPORARY_FAILURE attempt=2/2 willRetry=false");
        assertThat(output.getAll()).doesNotContain("BODY-SENTINEL");
        assertNoSensitiveContent(output);
    }

    @Test
    void transportFailureLogsTypeAndAttemptWithoutStackTrace(CapturedOutput output) {
        server.expect(once(), requestTo(URL)).andRespond(request -> {
            throw new HttpTimeoutException("TRANSPORT-SENTINEL timed out");
        });

        assertThatThrownBy(() -> provider.generateText(SYSTEM_SENTINEL, PROMPT_SENTINEL))
                .isInstanceOf(AiProviderException.class);

        assertThat(output.getOut()).containsPattern(
                "WARN .*Anthropic transport failure: transportFailure=READ_TIMEOUT attempt=1/2");
        assertThat(output.getAll()).doesNotContain("TRANSPORT-SENTINEL", "\tat ");
        assertNoSensitiveContent(output);
    }

    @Test
    void emptyAndUnreadableResponsesLogReasonCategory(CapturedOutput output) {
        server.expect(once(), requestTo(URL)).andRespond(withSuccess("{\"content\":[]}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> provider.generateText(SYSTEM_SENTINEL, PROMPT_SENTINEL))
                .isInstanceOf(AiProviderException.class);
        server.verify();
        server.reset();
        server.expect(once(), requestTo(URL)).andRespond(withSuccess("BODY-SENTINEL-not-json",
                MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> provider.generateText(SYSTEM_SENTINEL, PROMPT_SENTINEL))
                .isInstanceOf(AiProviderException.class);

        assertThat(output.getOut()).contains("Anthropic response rejected: reason=EMPTY_TEXT");
        assertThat(output.getOut()).contains("Anthropic response rejected: reason=UNREADABLE_RESPONSE");
        assertThat(output.getAll()).doesNotContain("BODY-SENTINEL");
        assertNoSensitiveContent(output);
    }

    private static void assertNoSensitiveContent(CapturedOutput output) {
        assertThat(output.getAll()).doesNotContain(PROMPT_SENTINEL, SYSTEM_SENTINEL, "test-key-LOGCHECK");
    }
}
