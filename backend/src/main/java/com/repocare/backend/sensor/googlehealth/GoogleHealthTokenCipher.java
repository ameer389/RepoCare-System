package com.repocare.backend.sensor.googlehealth;

import com.repocare.backend.firebase.document.EncryptedValue;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM encryption for provider secrets (refresh tokens, PKCE verifiers).
 *
 * <p>Keys come from {@code REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS} as comma-separated {@code keyId:base64Key} entries
 * (32-byte keys). New values use the active key; older keys stay readable for rotation. The associated data binds a
 * ciphertext to its owner so it cannot be copied to another user's record.
 */
public class GoogleHealthTokenCipher {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final int KEY_LENGTH_BYTES = 32;

    private final Map<String, SecretKeySpec> keys;
    private final String activeKeyId;
    private final SecureRandom random;

    public GoogleHealthTokenCipher(String keySpecification, String activeKeyId, SecureRandom random) {
        this.keys = parseKeys(keySpecification);
        if (activeKeyId == null || !keys.containsKey(activeKeyId)) {
            throw new IllegalStateException("REPOCARE_GOOGLE_HEALTH_TOKEN_ACTIVE_KEY_ID does not match a configured key.");
        }
        this.activeKeyId = activeKeyId;
        this.random = random;
    }

    public EncryptedValue encrypt(String plaintext, String associatedData) {
        byte[] iv = new byte[IV_LENGTH_BYTES];
        random.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, keys.get(activeKeyId), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            Base64.Encoder encoder = Base64.getEncoder();
            return new EncryptedValue(activeKeyId, encoder.encodeToString(iv), encoder.encodeToString(ciphertext));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to encrypt provider secret.", exception);
        }
    }

    public String decrypt(EncryptedValue value, String associatedData) {
        SecretKeySpec key = keys.get(value.keyId());
        if (key == null) {
            throw new IllegalStateException("Provider secret was encrypted with an unknown key.");
        }
        try {
            Base64.Decoder decoder = Base64.getDecoder();
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, decoder.decode(value.iv())));
            cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(decoder.decode(value.ciphertext())), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to decrypt provider secret.", exception);
        }
    }

    /** True if the value should be re-encrypted with the active key. */
    public boolean needsRotation(EncryptedValue value) {
        return !activeKeyId.equals(value.keyId());
    }

    private static Map<String, SecretKeySpec> parseKeys(String specification) {
        if (specification == null || specification.isBlank()) {
            throw new IllegalStateException("REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS is not configured.");
        }
        Map<String, SecretKeySpec> parsed = new LinkedHashMap<>();
        for (String entry : specification.split(",")) {
            String trimmed = entry.trim();
            int separator = trimmed.indexOf(':');
            if (separator <= 0 || separator == trimmed.length() - 1) {
                throw new IllegalStateException("Each token key must be formatted as keyId:base64Key.");
            }
            String keyId = trimmed.substring(0, separator);
            byte[] keyBytes;
            try {
                keyBytes = Base64.getDecoder().decode(trimmed.substring(separator + 1));
            } catch (IllegalArgumentException exception) {
                throw new IllegalStateException("Token key " + keyId + " is not valid base64.");
            }
            if (keyBytes.length != KEY_LENGTH_BYTES) {
                throw new IllegalStateException("Token key " + keyId + " must be 32 bytes (AES-256).");
            }
            parsed.put(keyId, new SecretKeySpec(keyBytes, "AES"));
        }
        return Map.copyOf(parsed);
    }
}
