package com.repocare.backend.firebase.document;

/**
 * AES-256-GCM ciphertext stored in Firestore. Base64 fields; never returned by any API.
 */
public record EncryptedValue(
        String keyId,
        String iv,
        String ciphertext
) {
}
