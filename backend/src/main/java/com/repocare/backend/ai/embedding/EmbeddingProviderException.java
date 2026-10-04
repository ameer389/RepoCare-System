package com.repocare.backend.ai.embedding;

public class EmbeddingProviderException extends RuntimeException {

    private final Reason reason;

    public EmbeddingProviderException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public EmbeddingProviderException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        CONFIGURATION,
        AUTHENTICATION,
        RATE_LIMIT,
        PROVIDER_ERROR,
        INVALID_REQUEST,
        INVALID_RESPONSE,
        NETWORK_ERROR
    }
}
