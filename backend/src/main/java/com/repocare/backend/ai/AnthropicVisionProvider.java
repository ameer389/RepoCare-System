package com.repocare.backend.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.meal.ImageRejectedByProviderException;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

final class AnthropicVisionProvider implements VisionProvider {

    private static final Logger LOGGER = LoggerFactory.getLogger(AnthropicVisionProvider.class);
    private static final ObjectMapper ERROR_READER = new ObjectMapper();

    private static final int MAX_TOKENS = 2048;

    // MA-4: retries for 429, 529 and other 5xx only. Read timeouts and connection failures are not retried (a timed-out
    // request may still be billed). A Retry-After above the cap, or a delay past the total budget, ends the retries.
    static final int MAX_RETRIES = 2;
    static final Duration BASE_BACKOFF = Duration.ofSeconds(1);
    static final Duration MAX_RETRY_AFTER = Duration.ofSeconds(10);
    static final Duration RETRY_BUDGET = Duration.ofSeconds(45);

    // Initial module limit, not the provider's maximum.
    private static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;

    private static final Set<String> SUPPORTED_TYPES =
            Set.of("image/jpeg", "image/png", "image/webp");

    private final String model;
    private final RestClient restClient;
    private final AiTokenUsageTracker tokenUsageTracker;
    private final Sleeper sleeper;
    private final LongSupplier nanoTime;
    private final LongSupplier jitterMillis;

    /** Waits between attempts; replaced in tests. */
    interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    AnthropicVisionProvider(
            RestClient restClient,
            AiTokenUsageTracker tokenUsageTracker, String model) {
        this(restClient, tokenUsageTracker, model, duration -> Thread.sleep(duration.toMillis()), System::nanoTime,
                () -> ThreadLocalRandom.current().nextLong(0, 251));
    }

    AnthropicVisionProvider(
            RestClient restClient,
            AiTokenUsageTracker tokenUsageTracker,
            String model,
            Sleeper sleeper,
            LongSupplier nanoTime,
            LongSupplier jitterMillis) {
        this.model = java.util.Objects.requireNonNull(model);
        this.restClient = restClient;
        this.tokenUsageTracker = tokenUsageTracker;
        this.sleeper = sleeper;
        this.nanoTime = nanoTime;
        this.jitterMillis = jitterMillis;
    }

    @Override
    public String generateFromImage(
            String systemPrompt,
            String userPrompt,
            byte[] imageBytes,
            String mediaType) {

        validate(systemPrompt, userPrompt, imageBytes, mediaType);

        Map<String, Object> imageBlock = Map.of(
                "type", "image",
                "source", Map.of(
                        "type", "base64",
                        "media_type", mediaType,
                        "data", Base64.getEncoder().encodeToString(imageBytes)));

        Map<String, Object> textBlock = Map.of(
                "type", "text",
                "text", userPrompt);

        Map<String, Object> request = Map.of(
                "model", model,
                "max_tokens", MAX_TOKENS,
                "system", systemPrompt,
                "messages", List.of(Map.of(
                        "role", "user",
                        "content", List.of(imageBlock, textBlock))));

        long started = nanoTime.getAsLong();
        for (int attempt = 1; ; attempt++) {
            try {
                JsonNode response = restClient.post()
                        .uri("/v1/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(request)
                        .retrieve()
                        .body(JsonNode.class);

                return extractText(response);

            } catch (RestClientResponseException exception) {
                int status = exception.getStatusCode().value();
                Duration delay = retryDelay(status, attempt, exception.getResponseHeaders(), started);
                if (delay != null) {
                    LOGGER.warn("Vision provider returned {}; retry {} of {} in {} ms",
                            status, attempt, MAX_RETRIES, delay.toMillis());
                    pause(delay);
                    continue;
                }
                // Do not retain provider response bodies in exceptions.
                throw mapHttpFailure(status, exception);

            } catch (ResourceAccessException exception) {
                throw failure(
                        AiProviderException.Reason.TEMPORARY_FAILURE,
                        "The vision provider is temporarily unavailable.");

            } catch (RestClientException exception) {
                throw invalidResponse();
            }
        }
    }

    /** Null when the attempt must not be retried. */
    private Duration retryDelay(int status, int attempt, HttpHeaders headers, long started) {
        if (attempt > MAX_RETRIES || !(status == 429 || status >= 500)) {
            return null;
        }
        Duration delay;
        Long retryAfter = retryAfterSeconds(headers);
        if (retryAfter != null) {
            delay = Duration.ofSeconds(retryAfter);
            if (delay.compareTo(MAX_RETRY_AFTER) > 0) {
                return null;
            }
        } else {
            delay = BASE_BACKOFF.multipliedBy(1L << (attempt - 1)).plusMillis(jitterMillis.getAsLong());
        }
        Duration elapsed = Duration.ofNanos(nanoTime.getAsLong() - started);
        return elapsed.plus(delay).compareTo(RETRY_BUDGET) > 0 ? null : delay;
    }

    /** Seconds form only (what the provider sends); a date or an invalid value falls back to the backoff. */
    private static Long retryAfterSeconds(HttpHeaders headers) {
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null) {
            return null;
        }
        try {
            long seconds = Long.parseLong(value.strip());
            return seconds < 0 ? null : seconds;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private void pause(Duration delay) {
        try {
            sleeper.sleep(delay);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw failure(
                    AiProviderException.Reason.TEMPORARY_FAILURE,
                    "The vision provider is temporarily unavailable.");
        }
    }

    private void validate(
            String systemPrompt,
            String userPrompt,
            byte[] imageBytes,
            String mediaType) {

        if (systemPrompt == null || systemPrompt.isBlank()
                || userPrompt == null || userPrompt.isBlank()) {
            throw failure(
                    AiProviderException.Reason.INVALID_REQUEST,
                    "System and user prompts are required.");
        }

        if (imageBytes == null || imageBytes.length == 0
                || imageBytes.length > MAX_IMAGE_BYTES) {
            throw failure(
                    AiProviderException.Reason.INVALID_REQUEST,
                    "An image of at most 5 MiB is required.");
        }

        if (mediaType == null || !SUPPORTED_TYPES.contains(mediaType)) {
            throw failure(
                    AiProviderException.Reason.INVALID_REQUEST,
                    "Supported image types are JPEG, PNG and WebP.");
        }
    }

    private String extractText(JsonNode response) {
        if (response == null || !response.isObject()) {
            throw invalidResponse();
        }

        JsonNode usage = response.path("usage");
        if (usage.path("input_tokens").canConvertToInt()
                && usage.path("output_tokens").canConvertToInt()) {
            tokenUsageTracker.record(
                    usage.path("input_tokens").intValue(),
                    usage.path("output_tokens").intValue());
        }

        if (!"end_turn".equals(response.path("stop_reason").asText())
                || !response.path("content").isArray()) {
            throw invalidResponse();
        }

        StringBuilder result = new StringBuilder();

        for (JsonNode block : response.path("content")) {
            if ("text".equals(block.path("type").asText())
                    && block.path("text").isTextual()) {
                result.append(block.path("text").textValue());
            }
        }

        if (result.toString().isBlank()) {
            throw invalidResponse();
        }

        return result.toString();
    }

    private AiProviderException mapHttpFailure(int status, RestClientResponseException exception) {
        if ((status == 400 || status == 413) && errorMentionsImage(exception)) {
            return new ImageRejectedByProviderException();
        }
        return mapHttpFailure(status);
    }

    /** Reads only whether the provider's error message names the image; the text itself is never kept or logged. */
    private static boolean errorMentionsImage(RestClientResponseException exception) {
        try {
            String message = ERROR_READER.readTree(exception.getResponseBodyAsByteArray())
                    .path("error").path("message").asText("");
            return message.toLowerCase(Locale.ROOT).contains("image");
        } catch (java.io.IOException | RuntimeException parseFailure) {
            return false;
        }
    }

    private AiProviderException mapHttpFailure(int status) {
        if (status == 401 || status == 403) {
            return failure(
                    AiProviderException.Reason.AUTHENTICATION,
                    "The vision provider rejected its credentials.");
        }

        if (status == 429) {
            return failure(
                    AiProviderException.Reason.RATE_LIMITED,
                    "The vision provider rate limit was reached.");
        }

        if (status >= 500) {
            return failure(
                    AiProviderException.Reason.TEMPORARY_FAILURE,
                    "The vision provider is temporarily unavailable.");
        }

        return failure(
                AiProviderException.Reason.INVALID_REQUEST,
                "The vision provider rejected the request.");
    }

    private AiProviderException invalidResponse() {
        return failure(
                AiProviderException.Reason.INVALID_RESPONSE,
                "The vision provider returned an invalid response.");
    }

    private AiProviderException failure(
            AiProviderException.Reason reason,
            String message) {
        return new AiProviderException(reason, message);
    }
}