package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.ConnectException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@ExtendWith(OutputCaptureExtension.class)
class GeminiEmbeddingProviderLoggingTests {

    private static final String URL =
            "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent";
    private static final String INPUT_SENTINEL = "INPUT-SENTINEL my creatinine 2.4";

    private MockRestServiceServer server;
    private EmbeddingProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("https://generativelanguage.googleapis.test")
                .defaultHeader("x-goog-api-key", "gemini-key-LOGCHECK")
                .messageConverters(converters -> converters.add(
                        new MappingJackson2HttpMessageConverter(new ObjectMapper())));
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new GeminiEmbeddingProvider(builder.build());
    }

    @Test
    void httpFailureLogsStatusAndReasonWithoutBody(CapturedOutput output) {
        server.expect(once(), requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"message\":\"BODY-SENTINEL quota detail\"}}"));

        assertThatThrownBy(() -> provider.embed(INPUT_SENTINEL)).isInstanceOf(EmbeddingProviderException.class);

        assertThat(output.getOut()).containsPattern(
                "WARN .*Gemini embedding request failed: status=429 reason=RATE_LIMIT");
        assertThat(output.getAll()).doesNotContain("BODY-SENTINEL", INPUT_SENTINEL, "gemini-key-LOGCHECK");
    }

    @Test
    void transportFailureLogsCauseTypeWithoutMessageOrStackTrace(CapturedOutput output) {
        server.expect(once(), requestTo(URL)).andRespond(request -> {
            throw new ConnectException("TRANSPORT-SENTINEL refused");
        });

        assertThatThrownBy(() -> provider.embed(INPUT_SENTINEL)).isInstanceOf(EmbeddingProviderException.class);

        assertThat(output.getOut()).containsPattern(
                "WARN .*Gemini embedding transport failure: reason=NETWORK_ERROR causeType=java.net.ConnectException");
        assertThat(output.getAll()).doesNotContain("TRANSPORT-SENTINEL", INPUT_SENTINEL, "gemini-key-LOGCHECK", "\tat ");
    }
}
