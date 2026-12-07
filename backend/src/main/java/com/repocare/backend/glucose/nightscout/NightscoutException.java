package com.repocare.backend.glucose.nightscout;

import java.time.Duration;
import org.springframework.http.HttpStatus;

/**
 * A Nightscout failure with a stable code (sent to Flutter in {@code errors[0].message}). Messages never contain the
 * access key, a JWT, an upstream URL or health data.
 */
public class NightscoutException extends RuntimeException {

    public enum Kind {
        INVALID_SITE_URL(HttpStatus.UNPROCESSABLE_ENTITY, "Enter your Nightscout site address (HTTPS, no path)."),
        SITE_NOT_ALLOWED(HttpStatus.UNPROCESSABLE_ENTITY, "This Nightscout host is not supported yet."),
        INVALID_ACCESS_KEY(HttpStatus.UNPROCESSABLE_ENTITY, "Enter the Nightscout access key by itself."),
        ACCESS_KEY_REJECTED(HttpStatus.UNPROCESSABLE_ENTITY, "Nightscout did not accept this access key."),
        ACCESS_KEY_NOT_READ_ONLY(HttpStatus.UNPROCESSABLE_ENTITY,
                "This access key can change data. Create a key with only the readable role."),
        PERMISSION_MISSING(HttpStatus.UNPROCESSABLE_ENTITY, "This access key cannot read glucose entries and treatments."),
        UNSUPPORTED_SERVER(HttpStatus.UNPROCESSABLE_ENTITY, "This site does not offer the Nightscout API v3."),
        RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Nightscout asked to slow down. Please try again later."),
        UPSTREAM_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "Nightscout is temporarily unavailable. Please try again later."),
        TEMPORARILY_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE,
                "Nightscout is temporarily unavailable. Please try again later."),
        NOT_CONNECTED(HttpStatus.CONFLICT, "Nightscout is not connected."),
        AUTH_FAILED(HttpStatus.CONFLICT, "Nightscout no longer accepts the access key. Please reconnect."),
        SYNC_IN_PROGRESS(HttpStatus.CONFLICT, "A Nightscout synchronization is already running."),
        SYNC_INTERRUPTED(HttpStatus.CONFLICT,
                "The synchronization was interrupted before it finished. It continues on the next run."),
        THROTTLED(HttpStatus.TOO_MANY_REQUESTS, "Please wait before synchronizing again."),
        INVALID_RANGE(HttpStatus.BAD_REQUEST, "The requested time range is not valid.");

        private final HttpStatus status;
        private final String message;

        Kind(HttpStatus status, String message) {
            this.status = status;
            this.message = message;
        }

        public HttpStatus status() {
            return status;
        }

        public String message() {
            return message;
        }
    }

    private final Kind kind;
    private final Duration retryAfter;

    public NightscoutException(Kind kind) {
        this(kind, null);
    }

    public NightscoutException(Kind kind, Duration retryAfter) {
        super(kind.message());
        this.kind = kind;
        this.retryAfter = retryAfter;
    }

    public Kind kind() {
        return kind;
    }

    /** For {@link Kind#THROTTLED} and {@link Kind#RATE_LIMITED}, or {@code null}. */
    public Duration retryAfter() {
        return retryAfter;
    }
}
