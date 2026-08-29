package com.repocare.backend.ai;

public class AiProviderException extends RuntimeException {

    private final Reason reason;

    public AiProviderException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public AiProviderException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        AUTHENTICATION,
        INVALID_REQUEST,
        RATE_LIMITED,
        TEMPORARY_FAILURE,
        INVALID_RESPONSE
    }
}
