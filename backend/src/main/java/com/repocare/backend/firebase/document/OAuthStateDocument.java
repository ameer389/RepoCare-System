package com.repocare.backend.firebase.document;

import java.time.Instant;

/**
 * Short-lived, single-use OAuth authorization state. The document ID is the SHA-256 hash of the state value;
 * the raw state is never stored.
 */
public record OAuthStateDocument(
        String stateHash,
        String uid,
        String provider,
        EncryptedValue encryptedCodeVerifier,
        Instant createdAt,
        Instant expiresAt
) {
}
