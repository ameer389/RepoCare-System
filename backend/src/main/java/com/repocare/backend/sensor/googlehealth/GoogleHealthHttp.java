package com.repocare.backend.sensor.googlehealth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Executes Google calls with bounded retries (429, 5xx, network) and maps failures to
 * {@link GoogleHealthApiException}. Response bodies are parsed only for an error reason and are never logged.
 */
class GoogleHealthHttp {

    private static final Logger LOGGER = LoggerFactory.getLogger(GoogleHealthHttp.class);
    static final int MAX_ATTEMPTS = 3;
    private static final Duration MAX_RETRY_AFTER = Duration.ofSeconds(10);

    private final ObjectMapper objectMapper;
    private final Sleeper sleeper;

    GoogleHealthHttp(ObjectMapper objectMapper, Sleeper sleeper) {
        this.objectMapper = objectMapper;
        this.sleeper = sleeper;
    }

    <T> T execute(String operation, Supplier<T> call) {
        GoogleHealthApiException lastFailure = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return call.get();
            } catch (RestClientResponseException exception) {
                lastFailure = new GoogleHealthApiException(exception.getStatusCode().value(), reason(exception));
                if (!lastFailure.isRetryable() || attempt == MAX_ATTEMPTS) {
                    break;
                }
                sleep(retryDelay(exception, attempt));
            } catch (ResourceAccessException exception) {
                lastFailure = new GoogleHealthApiException(0, GoogleHealthApiException.REASON_NETWORK);
                if (attempt == MAX_ATTEMPTS) {
                    break;
                }
                sleep(backoff(attempt));
            }
        }
        LOGGER.warn("Google Health {} failed: status={} reason={}", operation, lastFailure.httpStatus(),
                lastFailure.reason());
        throw lastFailure;
    }

    JsonNode readTree(String body) {
        if (body == null || body.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception exception) {
            throw new GoogleHealthApiException(502, "MALFORMED_RESPONSE");
        }
    }

    private String reason(RestClientResponseException exception) {
        JsonNode body;
        try {
            body = objectMapper.readTree(exception.getResponseBodyAsString());
        } catch (Exception ignored) {
            return "HTTP_" + exception.getStatusCode().value();
        }
        if (body == null) {
            return "HTTP_" + exception.getStatusCode().value();
        }
        // OAuth endpoints: {"error": "invalid_grant", ...}
        JsonNode error = body.path("error");
        if (error.isTextual()) {
            return error.asText();
        }
        // Google APIs: {"error": {"status": "...", "details": [{"reason": "..."}]}}
        for (JsonNode detail : error.path("details")) {
            String reason = detail.path("reason").asText("");
            if (!reason.isBlank()) {
                return reason;
            }
        }
        String status = error.path("status").asText("");
        return status.isBlank() ? "HTTP_" + exception.getStatusCode().value() : status;
    }

    private Duration retryDelay(RestClientResponseException exception, int attempt) {
        String retryAfter = exception.getResponseHeaders() == null
                ? null
                : exception.getResponseHeaders().getFirst("Retry-After");
        if (retryAfter != null) {
            try {
                Duration requested = Duration.ofSeconds(Long.parseLong(retryAfter.trim()));
                return requested.compareTo(MAX_RETRY_AFTER) > 0 ? MAX_RETRY_AFTER : requested;
            } catch (NumberFormatException ignored) {
                // HTTP-date form: fall back to exponential backoff.
            }
        }
        return backoff(attempt);
    }

    private Duration backoff(int attempt) {
        long baseMillis = 1000L << (attempt - 1);
        long jitter = (long) (Math.random() * 250);
        return Duration.ofMillis(baseMillis + jitter);
    }

    private void sleep(Duration duration) {
        try {
            sleeper.sleep(duration);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new GoogleHealthApiException(0, GoogleHealthApiException.REASON_NETWORK);
        }
    }

    @FunctionalInterface
    interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }
}
