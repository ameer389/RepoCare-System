package com.repocare.backend.sensor.medtronic;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;

/**
 * Seals and opens Medtronic secrets with {@link MedtronicSessionCipher}.
 *
 * <p>The stored session is ONE ciphertext holding everything needed to sync: the complete CareLink session, the
 * CareLink username (an account identifier, required in every CareLink data request) and the account region and
 * country. Keeping the username inside the same blob means it is never in plaintext in Firestore. Each purpose has its
 * own associated data bound to the uid, so a ciphertext cannot be copied to another user or another field.
 */
public class MedtronicSessionCodec {

    static final String PROVIDER = "MEDTRONIC";
    static final int ENVELOPE_VERSION = 1;

    private final MedtronicSessionCipher cipher;
    private final ObjectMapper objectMapper;

    public MedtronicSessionCodec(MedtronicSessionCipher cipher, ObjectMapper objectMapper) {
        this.cipher = cipher;
        this.objectMapper = objectMapper;
    }

    public EncryptedValue sealSession(String uid, SessionEnvelope envelope) {
        if (envelope.session() == null || !envelope.session().isComplete()) {
            throw new IllegalArgumentException("Refusing to store an incomplete CareLink session.");
        }
        return cipher.encrypt(write(envelope), sessionAssociatedData(uid));
    }

    public SessionEnvelope openSession(String uid, EncryptedValue sealed) {
        SessionEnvelope envelope = read(cipher.decrypt(sealed, sessionAssociatedData(uid)), SessionEnvelope.class);
        if (envelope.version() != ENVELOPE_VERSION || envelope.session() == null || !envelope.session().isComplete()
                || envelope.username() == null || envelope.username().isBlank()) {
            throw new IllegalStateException("Stored Medtronic session is not usable.");
        }
        return envelope;
    }

    public boolean needsRotation(EncryptedValue sealed) {
        return cipher.needsRotation(sealed);
    }

    public EncryptedValue sealVerifier(String uid, String verifier) {
        return cipher.encrypt(verifier, verifierAssociatedData(uid));
    }

    public String openVerifier(String uid, EncryptedValue sealed) {
        return cipher.decrypt(sealed, verifierAssociatedData(uid));
    }

    public EncryptedValue sealContext(String uid, OnboardingContext context) {
        return cipher.encrypt(write(context), contextAssociatedData(uid));
    }

    public OnboardingContext openContext(String uid, EncryptedValue sealed) {
        return read(cipher.decrypt(sealed, contextAssociatedData(uid)), OnboardingContext.class);
    }

    static String sessionAssociatedData(String uid) {
        return uid + ":" + PROVIDER + ":session";
    }

    static String verifierAssociatedData(String uid) {
        return uid + ":" + PROVIDER + ":pkce";
    }

    static String contextAssociatedData(String uid) {
        return uid + ":" + PROVIDER + ":onboarding";
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize Medtronic secret.");
        }
    }

    private <T> T read(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored Medtronic secret is not readable.");
        }
    }

    /** Plaintext of the sealed session. Never logged. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SessionEnvelope(
            int version,
            String username,
            String region,
            String countryCode,
            CareLinkSession session
    ) {

        public SessionEnvelope withSession(CareLinkSession replacement) {
            return new SessionEnvelope(version, username, region, countryCode, replacement);
        }

        @Override
        public String toString() {
            return "SessionEnvelope[redacted]";
        }
    }

    /** What the completion step needs from the connect step, sealed inside the OAuth state. Never logged. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OnboardingContext(String username, String region, String countryCode) {

        @Override
        public String toString() {
            return "OnboardingContext[redacted]";
        }
    }
}
