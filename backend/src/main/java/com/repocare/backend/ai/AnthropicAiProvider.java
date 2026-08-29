package com.repocare.backend.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

final class AnthropicAiProvider implements AiProvider {

    static final String MODEL = "claude-haiku-4-5-20251001";
    static final int DEFAULT_MAX_TOKENS = 512;
    private static final int MAX_ATTEMPTS = 2;

    private final RestClient restClient;
    private final AiTokenUsageTracker tokenUsageTracker;

    AnthropicAiProvider(RestClient restClient, AiTokenUsageTracker tokenUsageTracker) {
        this.restClient = restClient;
        this.tokenUsageTracker = tokenUsageTracker;
    }

    @Override
    public String generateText(String systemPrompt, String userPrompt) {
        MessageRequest request = new MessageRequest(
                MODEL,
                DEFAULT_MAX_TOKENS,
                systemPrompt,
                List.of(new Message("user", userPrompt)));

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return extractText(send(request));
            } catch (RestClientResponseException exception) {
                AiProviderException mappedException = mapHttpFailure(exception);
                if (attempt == MAX_ATTEMPTS || !isTransient(exception.getStatusCode())) {
                    throw mappedException;
                }
            } catch (ResourceAccessException exception) {
                throw new AiProviderException(
                        AiProviderException.Reason.TEMPORARY_FAILURE,
                        "The AI provider is temporarily unavailable.",
                        exception);
            } catch (RestClientException exception) {
                throw invalidResponse();
            }
        }

        throw new AiProviderException(
                AiProviderException.Reason.TEMPORARY_FAILURE,
                "The AI provider is temporarily unavailable.");
    }

    private MessageResponse send(MessageRequest request) {
        return restClient.post()
                .uri("/v1/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(MessageResponse.class);
    }

    private String extractText(MessageResponse response) {
        if (response == null || response.content() == null) {
            throw invalidResponse();
        }

        String text = response.content().stream()
                .filter(block -> "text".equals(block.type()))
                .map(ContentBlock::text)
                .filter(value -> value != null && !value.isBlank())
                .reduce("", String::concat);

        if (text.isBlank()) {
            throw invalidResponse();
        }

        if (response.usage() != null) {
            tokenUsageTracker.record(response.usage().inputTokens(), response.usage().outputTokens());
        }
        return text;
    }

    private AiProviderException mapHttpFailure(RestClientResponseException exception) {
        int status = exception.getStatusCode().value();
        if (status == 401 || status == 403) {
            return new AiProviderException(
                    AiProviderException.Reason.AUTHENTICATION,
                    "The AI provider rejected its credentials.");
        }
        if (status == 429) {
            return new AiProviderException(
                    AiProviderException.Reason.RATE_LIMITED,
                    "The AI provider rate limit was reached.");
        }
        if (exception.getStatusCode().is5xxServerError()) {
            return new AiProviderException(
                    AiProviderException.Reason.TEMPORARY_FAILURE,
                    "The AI provider is temporarily unavailable.");
        }
        return new AiProviderException(
                AiProviderException.Reason.INVALID_REQUEST,
                "The AI provider rejected the request.");
    }

    private boolean isTransient(HttpStatusCode status) {
        return status.value() == 429 || status.is5xxServerError();
    }

    private AiProviderException invalidResponse() {
        return new AiProviderException(
                AiProviderException.Reason.INVALID_RESPONSE,
                "The AI provider returned an invalid response.");
    }

    private record MessageRequest(
            String model,
            @JsonProperty("max_tokens") int maxTokens,
            String system,
            List<Message> messages) {
    }

    private record Message(String role, String content) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record MessageResponse(List<ContentBlock> content, Usage usage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ContentBlock(String type, String text) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Usage(
            @JsonProperty("input_tokens") int inputTokens,
            @JsonProperty("output_tokens") int outputTokens) {
    }
}
