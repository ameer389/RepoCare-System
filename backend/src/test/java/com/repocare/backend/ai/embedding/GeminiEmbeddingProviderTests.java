package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GeminiEmbeddingProviderTests {

    private MockRestServiceServer server;
    private EmbeddingProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("https://generativelanguage.googleapis.test")
                .defaultHeader("x-goog-api-key", "configured-test-key")
                .messageConverters(converters -> converters.add(
                        new MappingJackson2HttpMessageConverter(new ObjectMapper())));
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new GeminiEmbeddingProvider(builder.build());
    }

    @Test
    void validGeminiResponseReturnsEmbeddingResultAndUsesLockedRequestShape() {
        String preparedText = "title: Creatinine - CLINICAL_INFORMATION | text: prepared  Mayo text";
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andExpect(method(POST))
                .andExpect(this::expectApiKeyHeaderWithoutQueryKey)
                .andExpect(jsonPath("$.model").value("models/gemini-embedding-2"))
                .andExpect(jsonPath("$.content.parts[0].text").value(preparedText))
                .andExpect(jsonPath("$.output_dimensionality").value(1536))
                .andRespond(withSuccess(responseWithVector(1536), MediaType.APPLICATION_JSON));

        EmbeddingResult result = provider.embed(preparedText);

        assertThat(result.model()).isEqualTo("gemini-embedding-2");
        assertThat(result.dimensions()).isEqualTo(1536);
        assertThat(result.values()).hasSize(1536);
        assertThat(result.values()[0]).isEqualTo(0.001);
        assertThat(result.values()[1535]).isEqualTo(1.536);
        server.verify();
    }

    @Test
    void rejectsWrongReturnedDimensionCount() {
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andRespond(withSuccess(responseWithVector(2), MediaType.APPLICATION_JSON));

        assertReason(() -> provider.embed("prepared text"), EmbeddingProviderException.Reason.INVALID_RESPONSE);
        server.verify();
    }

    @Test
    void rejectsMissingOrEmptyEmbedding() {
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andRespond(withSuccess("{\"embedding\":{\"values\":[]}}", MediaType.APPLICATION_JSON));

        assertReason(() -> provider.embed("prepared text"), EmbeddingProviderException.Reason.INVALID_RESPONSE);
        server.verify();

        setUp();
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertReason(() -> provider.embed("prepared text"), EmbeddingProviderException.Reason.INVALID_RESPONSE);
        server.verify();
    }

    @Test
    void rejectsMalformedResponse() {
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andRespond(withSuccess("not-json", MediaType.APPLICATION_JSON));

        assertReason(() -> provider.embed("prepared text"), EmbeddingProviderException.Reason.INVALID_RESPONSE);
        server.verify();
    }

    @Test
    void mapsRateLimitFailure() {
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertReason(() -> provider.embed("prepared text"), EmbeddingProviderException.Reason.RATE_LIMIT);
        server.verify();
    }

    @Test
    void mapsAuthenticationFailures() {
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertReason(() -> provider.embed("prepared text"), EmbeddingProviderException.Reason.AUTHENTICATION);
        server.verify();

        setUp();
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertReason(() -> provider.embed("prepared text"), EmbeddingProviderException.Reason.AUTHENTICATION);
        server.verify();
    }

    @Test
    void mapsInvalidRequestFailure() {
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertReason(() -> provider.embed("prepared text"), EmbeddingProviderException.Reason.INVALID_REQUEST);
        server.verify();
    }

    @Test
    void mapsProviderFailure() {
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertReason(() -> provider.embed("prepared text"), EmbeddingProviderException.Reason.PROVIDER_ERROR);
        server.verify();
    }

    @Test
    void mapsTransportFailure() {
        server.expect(once(), requestTo(
                        "https://generativelanguage.googleapis.test/v1beta/models/gemini-embedding-2:embedContent"))
                .andRespond(request -> {
                    throw new IOException("Simulated connection failure");
                });

        assertReason(() -> provider.embed("prepared text"), EmbeddingProviderException.Reason.NETWORK_ERROR);
        server.verify();
    }

    @Test
    void rejectsMissingApiKeyConfiguration() {
        GeminiEmbeddingConfiguration configuration = new GeminiEmbeddingConfiguration();

        assertReason(() -> configuration.validateApiKey("  "), EmbeddingProviderException.Reason.CONFIGURATION);
    }

    @Test
    void rejectsBlankPreparedInputBeforeProviderCall() {
        assertThatThrownBy(() -> provider.embed(" \n\t "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Prepared embedding input");
    }

    private void expectApiKeyHeaderWithoutQueryKey(org.springframework.http.client.ClientHttpRequest request) {
        HttpHeaders headers = request.getHeaders();
        assertThat(headers.containsKey("x-goog-api-key")).isTrue();
        URI uri = request.getURI();
        assertThat(uri.getQuery()).isNull();
    }

    private String responseWithVector(int dimensions) {
        String values = IntStream.rangeClosed(1, dimensions)
                .mapToObj(index -> String.format("%.3f", index / 1000.0))
                .collect(Collectors.joining(","));
        return "{\"embedding\":{\"values\":[" + values + "]}}";
    }

    private void assertReason(ThrowingRunnable runnable, EmbeddingProviderException.Reason reason) {
        assertThatThrownBy(runnable::run)
                .isInstanceOf(EmbeddingProviderException.class)
                .extracting(exception -> ((EmbeddingProviderException) exception).reason())
                .isEqualTo(reason);
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run();
    }
}
