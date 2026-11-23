package com.repocare.backend.firebase.document;

import java.time.Instant;

/**
 * Short-lived, single-use OAuth authorization state. The document ID is the SHA-256 hash of the state value;
 * the raw state is never stored.
 *
 * <p>{@code encryptedContext} optionally carries provider-specific details the completion step needs and that must
 * not be stored in plaintext (Medtronic: the CareLink username and region). Google Health does not use it.
 */
public record OAuthStateDocument(
        String stateHash,
        String uid,
        String provider,
        EncryptedValue encryptedCodeVerifier,
        Instant createdAt,
        Instant expiresAt,
        EncryptedValue encryptedContext
) {

    public OAuthStateDocument(
            String stateHash,
            String uid,
            String provider,
            EncryptedValue encryptedCodeVerifier,
            Instant createdAt,
            Instant expiresAt
    ) {
        this(stateHash, uid, provider, encryptedCodeVerifier, createdAt, expiresAt, null);
    }
}
