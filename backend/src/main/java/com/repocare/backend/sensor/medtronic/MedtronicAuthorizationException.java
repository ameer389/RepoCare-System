package com.repocare.backend.sensor.medtronic;

/**
 * Completing a Medtronic authorization failed in a way the user can fix by starting again. The existing connection
 * (if any) is always left unchanged. Never carries the state, code or verifier.
 */
public class MedtronicAuthorizationException extends RuntimeException {

    /** Unknown, expired, already used, or started by a different user. */
    public static final String INVALID_STATE = "INVALID_STATE";
    /** CareLink refused the code (expired after ~60 s, reused, or PKCE mismatch). */
    public static final String CODE_REJECTED = "CODE_REJECTED";
    /** A newer connect or a disconnect happened after this attempt started; the later decision wins. */
    public static final String SUPERSEDED = "SUPERSEDED";

    private final String reason;

    public MedtronicAuthorizationException(String message, String reason) {
        super(message);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
