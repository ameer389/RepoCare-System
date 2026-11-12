package com.repocare.backend.sensor.googlehealth;

/**
 * The request conflicts with the current connection state (already connected, not connected, sync running).
 */
public class GoogleHealthConflictException extends RuntimeException {

    private final String reason;

    public GoogleHealthConflictException(String message) {
        this(message, null);
    }

    public GoogleHealthConflictException(String message, String reason) {
        super(message);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
