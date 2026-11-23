package com.repocare.backend.sensor.medtronic.bridge;

/**
 * A failed call to the CareLink Bridge. Carries only classified codes and flags — never response bodies, tokens,
 * authorization codes or usernames.
 *
 * <p>{@link #refreshedSession()} may be non-null even though the call failed: the bridge refreshed the tokens and the
 * data call then failed. CareLink may rotate refresh tokens, so the caller must persist it.
 */
public class CareLinkBridgeException extends RuntimeException {

    /** What went wrong, from the backend's point of view. */
    public enum Kind {
        /** Bridge unreachable or did not answer in time. Retryable. */
        UNAVAILABLE,
        /** Bridge rejected our shared secret (401): a deployment misconfiguration, not a user problem. */
        BRIDGE_AUTH_REJECTED,
        /** Bridge rejected the request shape (4xx): a backend bug or invalid stored data. */
        BAD_REQUEST,
        /** CareLink itself failed; see {@link #code()}, {@link #retryable()}, {@link #requiresReauth()}. */
        CARELINK,
        /** Bridge answered with something we could not parse. */
        MALFORMED_RESPONSE
    }

    public static final String CODE_REAUTH_REQUIRED = "CARELINK_REAUTH_REQUIRED";
    public static final String CODE_SESSION_MISSING = "CARELINK_SESSION_MISSING";
    public static final String CODE_AUTH_CODE_REJECTED = "CARELINK_AUTH_CODE_REJECTED";

    private final Kind kind;
    private final int httpStatus;
    private final String code;
    private final boolean retryable;
    private final boolean requiresReauth;
    private final transient CareLinkSession refreshedSession;

    public CareLinkBridgeException(Kind kind, int httpStatus, String code, boolean retryable, boolean requiresReauth,
            CareLinkSession refreshedSession) {
        super("CareLink bridge call failed (kind " + kind + ", HTTP " + httpStatus + ", code " + code + ").");
        this.kind = kind;
        this.httpStatus = httpStatus;
        this.code = code;
        this.retryable = retryable;
        this.requiresReauth = requiresReauth;
        this.refreshedSession = refreshedSession;
    }

    public static CareLinkBridgeException unavailable() {
        return new CareLinkBridgeException(Kind.UNAVAILABLE, 0, "BRIDGE_UNAVAILABLE", true, false, null);
    }

    public static CareLinkBridgeException malformed(int httpStatus) {
        return new CareLinkBridgeException(Kind.MALFORMED_RESPONSE, httpStatus, "BRIDGE_MALFORMED_RESPONSE", true,
                false, null);
    }

    public Kind kind() {
        return kind;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String code() {
        return code;
    }

    public boolean retryable() {
        return retryable;
    }

    /** Only CareLink's own {@code REAUTH_REQUIRED}/{@code SESSION_MISSING}; never a bridge or network fault. */
    public boolean requiresReauth() {
        return kind == Kind.CARELINK && requiresReauth;
    }

    public boolean isAuthCodeRejected() {
        return kind == Kind.CARELINK && CODE_AUTH_CODE_REJECTED.equals(code);
    }

    public CareLinkSession refreshedSession() {
        return refreshedSession;
    }
}
