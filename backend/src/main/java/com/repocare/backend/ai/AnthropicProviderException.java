package com.repocare.backend.ai;

/** Bounded Anthropic failure metadata. Never contains response bodies, headers, prompts, or credentials. */
public final class AnthropicProviderException extends AiProviderException {

    private final Integer httpStatus;
    private final String providerErrorType;
    private final String transportFailureType;
    private final int attemptCount;
    private final int retryCount;

    AnthropicProviderException(Reason reason, String message, Integer httpStatus, String providerErrorType,
            String transportFailureType, int attemptCount, Throwable cause) {
        super(reason, message, cause);
        this.httpStatus = httpStatus;
        this.providerErrorType = providerErrorType;
        this.transportFailureType = transportFailureType;
        this.attemptCount = attemptCount;
        this.retryCount = Math.max(0, attemptCount - 1);
    }

    public Integer httpStatus() { return httpStatus; }
    public String providerErrorType() { return providerErrorType; }
    public String transportFailureType() { return transportFailureType; }
    public int attemptCount() { return attemptCount; }
    public int retryCount() { return retryCount; }
}
