package com.repocare.backend.sensor.medtronic;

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
 * AES-256-GCM encryption for Medtronic secrets (the sealed CareLink session, PKCE verifiers, onboarding context).
 *
 * <p>Same scheme as Google Health's token cipher, but with <b>independent</b> keys from
 * {@code REPOCARE_MEDTRONIC_TOKEN_KEYS} ({@code keyId:base64Key}, comma-separated, 32-byte keys) so each provider's
 * keys can be rotated or revoked on their own. New values use the active key; older keys stay readable. The associated
 * data binds every ciphertext to its owner and purpose, so it cannot be moved to another user or field.
 */
public class MedtronicSessionCipher {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final int KEY_LENGTH_BYTES = 32;

    private final Map<String, SecretKeySpec> keys;
    private final String activeKeyId;
    private final SecureRandom random;

    public MedtronicSessionCipher(String keySpecification, String activeKeyId, SecureRandom random) {
        this.keys = parseKeys(keySpecification);
        if (activeKeyId == null || !keys.containsKey(activeKeyId)) {
            throw new IllegalStateException("REPOCARE_MEDTRONIC_TOKEN_ACTIVE_KEY_ID does not match a configured key.");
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
            throw new IllegalStateException("Unable to encrypt Medtronic secret.", exception);
        }
    }

    public String decrypt(EncryptedValue value, String associatedData) {
        SecretKeySpec key = value == null ? null : keys.get(value.keyId());
        if (key == null) {
            throw new IllegalStateException("Medtronic secret is missing or was encrypted with an unknown key.");
        }
        try {
            Base64.Decoder decoder = Base64.getDecoder();
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, decoder.decode(value.iv())));
            cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(decoder.decode(value.ciphertext())), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to decrypt Medtronic secret.", exception);
        }
    }

    /** True if the value should be re-encrypted with the active key. */
    public boolean needsRotation(EncryptedValue value) {
        return !activeKeyId.equals(value.keyId());
    }

    private static Map<String, SecretKeySpec> parseKeys(String specification) {
        if (specification == null || specification.isBlank()) {
            throw new IllegalStateException("REPOCARE_MEDTRONIC_TOKEN_KEYS is not configured.");
        }
        Map<String, SecretKeySpec> parsed = new LinkedHashMap<>();
        for (String entry : specification.split(",")) {
            String trimmed = entry.trim();
            int separator = trimmed.indexOf(':');
            if (separator <= 0 || separator == trimmed.length() - 1) {
                throw new IllegalStateException("Each Medtronic token key must be formatted as keyId:base64Key.");
            }
            String keyId = trimmed.substring(0, separator);
            byte[] keyBytes;
            try {
                keyBytes = Base64.getDecoder().decode(trimmed.substring(separator + 1));
            } catch (IllegalArgumentException exception) {
                throw new IllegalStateException("Medtronic token key " + keyId + " is not valid base64.");
            }
            if (keyBytes.length != KEY_LENGTH_BYTES) {
                throw new IllegalStateException("Medtronic token key " + keyId + " must be 32 bytes (AES-256).");
            }
            parsed.put(keyId, new SecretKeySpec(keyBytes, "AES"));
        }
        return Map.copyOf(parsed);
    }
}
