package com.repocare.backend.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.regex.Pattern;
import javax.net.ssl.SSLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

final class AnthropicAiProvider implements AiProvider {

    // Logs metadata only. Never pass exceptions to the logger: RestClient exception messages carry response bodies.
    private static final Logger LOGGER = LoggerFactory.getLogger(AnthropicAiProvider.class);

    static final String MODEL = "claude-haiku-4-5-20251001";
    static final int DEFAULT_MAX_TOKENS = 512;
    private static final int MAX_ATTEMPTS = 2;
    private static final ObjectMapper ERROR_JSON = new ObjectMapper();
    private static final Pattern SAFE_ERROR_TYPE = Pattern.compile("[a-z][a-z0-9_]{0,63}");

    private final RestClient restClient;
    private final AiTokenUsageTracker tokenUsageTracker;
    private final int maxTokens;

    AnthropicAiProvider(RestClient restClient, AiTokenUsageTracker tokenUsageTracker) {
        this(restClient, tokenUsageTracker, DEFAULT_MAX_TOKENS);
    }

    AnthropicAiProvider(RestClient restClient, AiTokenUsageTracker tokenUsageTracker, int maxTokens) {
        this.restClient = restClient;
        this.tokenUsageTracker = tokenUsageTracker;
        this.maxTokens = maxTokens;
    }

    @Override
    public String generateText(String systemPrompt, String userPrompt) {
        MessageRequest request = new MessageRequest(
                MODEL,
                maxTokens,
                systemPrompt,
                List.of(new Message("user", userPrompt)));

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return extractText(send(request));
            } catch (RestClientResponseException exception) {
                AiProviderException mappedException = mapHttpFailure(exception, attempt);
                boolean willRetry = attempt < MAX_ATTEMPTS && isTransient(exception.getStatusCode());
                LOGGER.warn("Anthropic request failed: status={} providerErrorType={} reason={} attempt={}/{} "
                                + "willRetry={}", exception.getStatusCode().value(),
                        ((AnthropicProviderException) mappedException).providerErrorType(),
                        mappedException.reason(), attempt, MAX_ATTEMPTS, willRetry);
                if (attempt == MAX_ATTEMPTS || !isTransient(exception.getStatusCode())) {
                    throw mappedException;
                }
            } catch (ResourceAccessException exception) {
                String transportFailure = transportFailureType(exception);
                LOGGER.warn("Anthropic transport failure: transportFailure={} attempt={}/{}",
                        transportFailure, attempt, MAX_ATTEMPTS);
                throw new AnthropicProviderException(
                        AiProviderException.Reason.TEMPORARY_FAILURE,
                        "The AI provider is temporarily unavailable.",
                        null, null, transportFailure, attempt, exception);
            } catch (RestClientException exception) {
                LOGGER.warn("Anthropic response rejected: reason=UNREADABLE_RESPONSE exceptionType={} attempt={}/{}",
                        exception.getClass().getName(), attempt, MAX_ATTEMPTS);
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
            LOGGER.warn("Anthropic response rejected: reason=MISSING_CONTENT");
            throw invalidResponse();
        }

        if (response.usage() != null) {
            tokenUsageTracker.record(response.usage().inputTokens(), response.usage().outputTokens());
        }
        if ("max_tokens".equals(response.stopReason())) {
            LOGGER.warn("Anthropic response rejected: stopReason={} outputTokens={} maxTokens={}",
                    response.stopReason(), response.usage() == null ? null : response.usage().outputTokens(),
                    maxTokens);
            throw invalidResponse();
        }

        String text = response.content().stream()
                .filter(block -> "text".equals(block.type()))
                .map(ContentBlock::text)
                .filter(value -> value != null && !value.isBlank())
                .reduce("", String::concat);

        if (text.isBlank()) {
            LOGGER.warn("Anthropic response rejected: reason=EMPTY_TEXT stopReason={}",
                    safeToken(response.stopReason()));
            throw invalidResponse();
        }

        return text;
    }

    private AiProviderException mapHttpFailure(RestClientResponseException exception, int attempt) {
        int status = exception.getStatusCode().value();
        String errorType = providerErrorType(exception);
        if (status == 401 || status == 403) {
            return new AnthropicProviderException(
                    AiProviderException.Reason.AUTHENTICATION,
                    "The AI provider rejected its credentials.", status, errorType, null, attempt, null);
        }
        if (status == 429) {
            return new AnthropicProviderException(
                    AiProviderException.Reason.RATE_LIMITED,
                    "The AI provider rate limit was reached.", status, errorType, null, attempt, null);
        }
        if (exception.getStatusCode().is5xxServerError()) {
            return new AnthropicProviderException(
                    AiProviderException.Reason.TEMPORARY_FAILURE,
                    "The AI provider is temporarily unavailable.", status, errorType, null, attempt, null);
        }
        return new AnthropicProviderException(
                AiProviderException.Reason.INVALID_REQUEST,
                "The AI provider rejected the request.", status, errorType, null, attempt, null);
    }

    private String providerErrorType(RestClientResponseException exception) {
        try {
            JsonNode error = ERROR_JSON.readTree(exception.getResponseBodyAsByteArray()).path("error").path("type");
            String value = error.isTextual() ? error.textValue() : null;
            return value != null && SAFE_ERROR_TYPE.matcher(value).matches() ? value : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private String transportFailureType(ResourceAccessException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpConnectTimeoutException) return "CONNECT_TIMEOUT";
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) return "READ_TIMEOUT";
            if (cause instanceof ConnectException) return "CONNECTION_FAILURE";
            if (cause instanceof SSLException) return "TLS_FAILURE";
        }
        return "RESOURCE_ACCESS_FAILURE";
    }

    private static String safeToken(String value) {
        return value != null && SAFE_ERROR_TYPE.matcher(value).matches() ? value : null;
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
    private record MessageResponse(List<ContentBlock> content, Usage usage,
            @JsonProperty("stop_reason") String stopReason) {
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
