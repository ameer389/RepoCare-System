package com.repocare.backend.sensor.medtronic;

import org.springframework.http.HttpStatus;

/**
 * A Medtronic request that is not bound to the authenticated account. Raised before any operation runs.
 */
public class MedtronicAccountBindingException extends RuntimeException {

    private final HttpStatus status;
    private final String reason;

    private MedtronicAccountBindingException(HttpStatus status, String reason, String message) {
        super(message);
        this.status = status;
        this.reason = reason;
    }

    static MedtronicAccountBindingException expectedUidRequired() {
        return new MedtronicAccountBindingException(HttpStatus.BAD_REQUEST, "EXPECTED_UID_REQUIRED",
                "The expected account header is missing or malformed.");
    }

    static MedtronicAccountBindingException accountMismatch() {
        return new MedtronicAccountBindingException(HttpStatus.CONFLICT, "ACCOUNT_MISMATCH",
                "The request was started for a different account.");
    }

    public HttpStatus status() {
        return status;
    }

    public String reason() {
        return reason;
    }
}
