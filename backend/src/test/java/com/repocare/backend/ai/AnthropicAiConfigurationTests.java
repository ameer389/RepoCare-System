package com.repocare.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AnthropicAiConfigurationTests {

    @ParameterizedTest
    @CsvSource({"SHARED,30,512", "CHAT,30,1024", "FULL_REPORT,90,6000"})
    void configuresProviderReadTimeoutAndMaxTokens(String scope, int timeoutSeconds, int maxTokens) {
        RestClient.Builder builder = spy(RestClient.builder());
        var server = MockRestServiceServer.bindTo(builder).build();
        // Capture the production transport settings while keeping requests on the mock server.
        doReturn(builder).when(builder).requestFactory(any(ClientHttpRequestFactory.class));
        var configuration = new AnthropicAiConfiguration();
        AiProvider provider = switch (scope) {
            case "SHARED" -> configuration.aiProvider(builder, "synthetic-test-key");
            case "CHAT" -> configuration.aiChatProvider(builder, "synthetic-test-key");
            case "FULL_REPORT" -> configuration.aiFullReportProvider(builder, "synthetic-test-key");
            default -> throw new IllegalArgumentException("Unknown provider scope");
        };

        var factory = ArgumentCaptor.forClass(JdkClientHttpRequestFactory.class);
        verify(builder).requestFactory(factory.capture());
        assertThat(ReflectionTestUtils.getField(factory.getValue(), "readTimeout"))
                .isEqualTo(Duration.ofSeconds(timeoutSeconds));
        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andExpect(jsonPath("$.max_tokens").value(maxTokens))
                .andRespond(withSuccess("""
                        {"content":[{"type":"text","text":"Educational explanation."}],"stop_reason":"end_turn"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(provider.generateText("System", "User")).isEqualTo("Educational explanation.");
        server.verify();
    }
}
