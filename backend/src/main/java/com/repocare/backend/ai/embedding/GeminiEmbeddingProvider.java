package com.repocare.backend.ai.embedding;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

final class GeminiEmbeddingProvider implements EmbeddingProvider {

    static final String MODEL = "gemini-embedding-2";
    static final int DIMENSIONS = 1536;

    private final RestClient restClient;

    GeminiEmbeddingProvider(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public EmbeddingResult embed(String preparedText) {
        if (preparedText == null || preparedText.isBlank()) {
            throw new IllegalArgumentException("Prepared embedding input is required.");
        }
        try {
            return toResult(send(new EmbedContentRequest(
                    "models/" + MODEL,
                    new Content(List.of(new Part(preparedText))),
                    DIMENSIONS)));
        } catch (RestClientResponseException exception) {
            throw mapHttpFailure(exception);
        } catch (ResourceAccessException exception) {
            throw new EmbeddingProviderException(
                    EmbeddingProviderException.Reason.NETWORK_ERROR,
                    "The embedding provider could not be reached.",
                    exception);
        } catch (RestClientException exception) {
            throw invalidResponse();
        }
    }

    private EmbedContentResponse send(EmbedContentRequest request) {
        return restClient.post()
                .uri("/v1beta/models/{model}:embedContent", MODEL)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(EmbedContentResponse.class);
    }

    private EmbeddingResult toResult(EmbedContentResponse response) {
        if (response == null || response.embedding() == null || response.embedding().values() == null) {
            throw invalidResponse();
        }
        List<Double> values = response.embedding().values();
        if (values.isEmpty() || values.size() != DIMENSIONS) {
            throw invalidResponse();
        }

        double[] vector = new double[values.size()];
        for (int i = 0; i < values.size(); i++) {
            Double value = values.get(i);
            if (value == null || !Double.isFinite(value)) {
                throw invalidResponse();
            }
            vector[i] = value;
        }
        return new EmbeddingResult(MODEL, DIMENSIONS, vector);
    }

    private EmbeddingProviderException mapHttpFailure(RestClientResponseException exception) {
        int status = exception.getStatusCode().value();
        if (status == 401 || status == 403) {
            return new EmbeddingProviderException(
                    EmbeddingProviderException.Reason.AUTHENTICATION,
                    "The embedding provider rejected its credentials.");
        }
        if (status == 429) {
            return new EmbeddingProviderException(
                    EmbeddingProviderException.Reason.RATE_LIMIT,
                    "The embedding provider rate limit was reached.");
        }
        if (exception.getStatusCode().is5xxServerError()) {
            return new EmbeddingProviderException(
                    EmbeddingProviderException.Reason.PROVIDER_ERROR,
                    "The embedding provider is temporarily unavailable.");
        }
        return new EmbeddingProviderException(
                EmbeddingProviderException.Reason.INVALID_REQUEST,
                "The embedding provider rejected the request.");
    }

    private EmbeddingProviderException invalidResponse() {
        return new EmbeddingProviderException(
                EmbeddingProviderException.Reason.INVALID_RESPONSE,
                "The embedding provider returned an invalid response.");
    }

    private record EmbedContentRequest(
            String model,
            Content content,
            @JsonProperty("output_dimensionality") int outputDimensionality) {
    }

    private record Content(List<Part> parts) {
    }

    private record Part(String text) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EmbedContentResponse(Embedding embedding) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Embedding(List<Double> values) {
    }
}
