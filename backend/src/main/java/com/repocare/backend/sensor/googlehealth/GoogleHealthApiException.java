package com.repocare.backend.sensor.googlehealth;

/**
 * Failure calling Google OAuth or the Google Health API. Carries only the HTTP status and a short reason code —
 * never response bodies, tokens, or health values.
 */
public class GoogleHealthApiException extends RuntimeException {

    public static final String REASON_INVALID_GRANT = "invalid_grant";
    public static final String REASON_ACCOUNT_NOT_LINKED = "ACCOUNT_NOT_LINKED";
    public static final String REASON_NETWORK = "NETWORK_ERROR";
    /** Google rejected our {@code filter} expression: a request bug on our side, not a missing capability. */
    public static final String REASON_INVALID_FILTER = "INVALID_DATA_POINT_FILTER";

    private final int httpStatus;
    private final String reason;

    public GoogleHealthApiException(int httpStatus, String reason) {
        super("Google Health request failed (HTTP " + httpStatus + ", reason " + reason + ").");
        this.httpStatus = httpStatus;
        this.reason = reason;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String reason() {
        return reason;
    }

    public boolean isInvalidGrant() {
        return REASON_INVALID_GRANT.equals(reason);
    }

    public boolean isAccountNotLinked() {
        return REASON_ACCOUNT_NOT_LINKED.equals(reason);
    }

    public boolean isUnauthorized() {
        return httpStatus == 401;
    }

    public boolean isPermissionDenied() {
        return httpStatus == 403;
    }

    public boolean isInvalidArgument() {
        return httpStatus == 400 && !isAccountNotLinked() && !isInvalidGrant();
    }

    public boolean isInvalidFilter() {
        return REASON_INVALID_FILTER.equals(reason);
    }

    public boolean isRetryable() {
        return httpStatus == 429 || httpStatus >= 500 || REASON_NETWORK.equals(reason);
    }
}
