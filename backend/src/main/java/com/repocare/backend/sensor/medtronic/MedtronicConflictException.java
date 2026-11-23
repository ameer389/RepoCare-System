package com.repocare.backend.sensor.medtronic;

/**
 * The request conflicts with the current Medtronic connection state (not connected, needs reconnect).
 * {@code reason} is a short, stable code safe to return to the client.
 */
public class MedtronicConflictException extends RuntimeException {

    private final String reason;

    public MedtronicConflictException(String message, String reason) {
        super(message);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
