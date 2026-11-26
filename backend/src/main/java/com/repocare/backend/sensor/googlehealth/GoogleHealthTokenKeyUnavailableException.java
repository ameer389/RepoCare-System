package com.repocare.backend.sensor.googlehealth;

/**
 * A stored provider secret could not be decrypted: its key id is missing from
 * {@code REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS}, the record has no key id, or the key under that id is not the one that
 * encrypted it. This is a server configuration problem, never the user's grant: the token is kept and the connection
 * is never moved to {@code NEEDS_REAUTH}, so restoring the key recovers every user (review finding GH-4).
 *
 * <p>Carries only the opaque key id (or {@code null}), never key material or ciphertext.
 */
public class GoogleHealthTokenKeyUnavailableException extends IllegalStateException {

    public static final String CATEGORY = "TOKEN_KEY_UNAVAILABLE";

    private final String keyId;

    public GoogleHealthTokenKeyUnavailableException(String keyId, String message) {
        super(message);
        this.keyId = keyId;
    }

    public GoogleHealthTokenKeyUnavailableException(String keyId, String message, Throwable cause) {
        super(message, cause);
        this.keyId = keyId;
    }

    /** The key id stored with the ciphertext, or {@code null} when the record has none. */
    public String keyId() {
        return keyId;
    }
}
