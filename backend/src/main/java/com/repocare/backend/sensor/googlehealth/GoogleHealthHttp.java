package com.repocare.backend.sensor.googlehealth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
    private final Clock clock;

    GoogleHealthHttp(ObjectMapper objectMapper, Sleeper sleeper) {
        this(objectMapper, sleeper, Clock.systemUTC());
    }

    GoogleHealthHttp(ObjectMapper objectMapper, Sleeper sleeper, Clock clock) {
        this.objectMapper = objectMapper;
        this.sleeper = sleeper;
        this.clock = clock;
    }

    <T> T execute(String operation, Supplier<T> call) {
        return execute(operation, call, null);
    }

    /**
     * Like {@link #execute(String, Supplier)}, but no retry is started, and no retry wait taken, that would end at
     * or after {@code deadline} (GH-3): a slow Google can no longer keep one sync chunk busy for minutes. A call
     * already in flight is bounded by the client's connect and read timeouts. {@code null} means no deadline.
     */
    <T> T execute(String operation, Supplier<T> call, Instant deadline) {
        GoogleHealthApiException lastFailure = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            if (attempt > 1 && deadline != null && !clock.instant().isBefore(deadline)) {
                break;
            }
            try {
                return call.get();
            } catch (RestClientResponseException exception) {
                lastFailure = new GoogleHealthApiException(exception.getStatusCode().value(), reason(exception));
                if (!lastFailure.isRetryable() || attempt == MAX_ATTEMPTS) {
                    break;
                }
                Duration delay = retryDelay(exception, attempt);
                if (crossesDeadline(delay, deadline)) {
                    break;
                }
                sleep(delay);
            } catch (ResourceAccessException exception) {
                lastFailure = new GoogleHealthApiException(0, GoogleHealthApiException.REASON_NETWORK);
                if (attempt == MAX_ATTEMPTS) {
                    break;
                }
                Duration delay = backoff(attempt);
                if (crossesDeadline(delay, deadline)) {
                    break;
                }
                sleep(delay);
            }
        }
        LOGGER.warn("Google Health {} failed: status={} reason={}", operation, lastFailure.httpStatus(),
                lastFailure.reason());
        throw lastFailure;
    }

    private boolean crossesDeadline(Duration delay, Instant deadline) {
        return deadline != null && !clock.instant().plus(delay).isBefore(deadline);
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
