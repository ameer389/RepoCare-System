package com.repocare.backend.ai;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

final class AnthropicVisionProvider implements VisionProvider {

    private static final int MAX_TOKENS = 2048;

    // Initial module limit, not the provider's maximum.
    private static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;

    private static final Set<String> SUPPORTED_TYPES =
            Set.of("image/jpeg", "image/png", "image/webp");

    private final String model;
    private final RestClient restClient;
    private final AiTokenUsageTracker tokenUsageTracker;

    AnthropicVisionProvider(
            RestClient restClient,
            AiTokenUsageTracker tokenUsageTracker, String model) {
        this.model = java.util.Objects.requireNonNull(model);
        this.restClient = restClient;
        this.tokenUsageTracker = tokenUsageTracker;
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

        try {
            JsonNode response = restClient.post()
                    .uri("/v1/messages")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);

            return extractText(response);

        } catch (RestClientResponseException exception) {
            // Do not retain provider response bodies in exceptions.
            throw mapHttpFailure(exception.getStatusCode().value());

        } catch (ResourceAccessException exception) {
            throw failure(
                    AiProviderException.Reason.TEMPORARY_FAILURE,
                    "The vision provider is temporarily unavailable.");

        } catch (RestClientException exception) {
            throw invalidResponse();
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