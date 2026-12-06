package com.repocare.backend.report;

/**
 * The medical-report executor rejected a processing job because its queue is full. Maps to 503 with a Retry-After
 * header. The caller (upload or retry) has already put the report back into a consistent state before throwing.
 * Carries no user data.
 */
public class ReportProcessingDispatchException extends RuntimeException {

    private final long retryAfterSeconds;

    public ReportProcessingDispatchException(long retryAfterSeconds, Throwable cause) {
        super("Medical report processing executor rejected the job.", cause);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
