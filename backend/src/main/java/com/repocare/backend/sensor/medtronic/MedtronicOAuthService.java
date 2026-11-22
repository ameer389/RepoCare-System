package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.OAuthStateDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.repository.OAuthStateRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.sensor.medtronic.MedtronicSessionCodec.OnboardingContext;
import com.repocare.backend.sensor.medtronic.MedtronicSessionCodec.SessionEnvelope;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;
import com.repocare.backend.sensor.medtronic.dto.ConnectMedtronicRequest;
import com.repocare.backend.sensor.medtronic.dto.ConnectMedtronicResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Medtronic CareLink OAuth, owned by the backend.
 *
 * <p>Spring — not the bridge — generates the OAuth {@code state} and the PKCE verifier, stores them single-use in
 * {@code oauthStates} (state hashed; verifier and onboarding context sealed and bound to the uid), and validates them on
 * completion. The bridge only builds the URL from the challenge and exchanges the code with the verifier it is given.
 *
 * <p>Reconnect is safe by construction: starting an authorization never touches the existing connection. Only a
 * successful exchange replaces the stored session. An abandoned, expired, rejected or failed attempt leaves the
 * previous session, status and history exactly as they were.
 */
public class MedtronicOAuthService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedtronicOAuthService.class);
    static final String PROVIDER = MedtronicSessionCodec.PROVIDER;

    private final MedtronicProperties properties;
    private final CareLinkBridgeClient bridge;
    private final MedtronicSessionCodec codec;
    private final OAuthStateRepository stateRepository;
    private final ProviderConnectionRepository connectionRepository;
    private final SecureRandom random;
    private final Clock clock;

    public MedtronicOAuthService(
            MedtronicProperties properties,
            CareLinkBridgeClient bridge,
            MedtronicSessionCodec codec,
            OAuthStateRepository stateRepository,
            ProviderConnectionRepository connectionRepository,
            SecureRandom random,
            Clock clock
    ) {
        this.properties = properties;
        this.bridge = bridge;
        this.codec = codec;
        this.stateRepository = stateRepository;
        this.connectionRepository = connectionRepository;
        this.random = random;
        this.clock = clock;
    }

    /**
     * Starts a first connection or a reconnect. Allowed in every connection state; the current connection is not
     * modified until {@link #completeAuthorization} succeeds.
     */
    public ConnectMedtronicResponse startAuthorization(String uid, ConnectMedtronicRequest request) {
        String region = request.region() == null ? properties.region() : request.region();
        String countryCode = request.countryCode() == null ? properties.countryCode() : request.countryCode();
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.stateTtl());

        String state = randomUrlSafe(32);      // 43 chars
        String verifier = randomUrlSafe(48);   // 64 chars, RFC 7636 unreserved
        String stateHash = sha256Hex(state);
        stateRepository.save(new OAuthStateDocument(
                stateHash,
                uid,
                PROVIDER,
                codec.sealVerifier(uid, verifier),
                now,
                expiresAt,
                codec.sealContext(uid, new OnboardingContext(request.careLinkUsername(), region, countryCode))));

        CareLinkBridgeClient.AuthorizeUrl authorize;
        try {
            authorize = bridge.authorizeUrl(s256(verifier), state, region);
        } catch (RuntimeException exception) {
            // Do not leave a usable state behind for an authorization the user never saw.
            discardState(stateHash, uid);
            throw exception;
        }
        LOGGER.info("Medtronic authorization started for uid={}", uid);
        return new ConnectMedtronicResponse(authorize.authorizeUrl(), authorize.redirectScheme(), expiresAt);
    }

    /**
     * Completes an authorization: the state must be unexpired, unused, issued for Medtronic, and started by
     * {@code uid}; the code is exchanged with the verifier stored for that state. Only then is the stored session
     * replaced. Every failure leaves the existing connection unchanged.
     *
     * <p>This is the single completion path. Milestone 6's emulator capture calls it server-side with the captured
     * {@code state}/{@code code}; the optional manual route calls it with the authenticated caller's uid.
     */
    public void completeAuthorization(String uid, String state, String code) {
        if (state == null || state.isBlank() || code == null || code.isBlank()) {
            throw invalidState();
        }
        // Owner-scoped and atomic: another user's state is never consumed (its owner can still finish), while an
        // owned state is single-use and expires.
        Optional<OAuthStateDocument> consumed =
                stateRepository.consumeOwned(sha256Hex(state), uid, PROVIDER, clock.instant());
        if (consumed.isEmpty()) {
            LOGGER.info("Medtronic authorization rejected for uid={}: {}", uid, MedtronicAuthorizationException.INVALID_STATE);
            throw invalidState();
        }
        OAuthStateDocument authorization = consumed.get();
        if (!uid.equals(authorization.uid()) || !PROVIDER.equals(authorization.provider())
                || authorization.createdAt() == null
                || authorization.encryptedCodeVerifier() == null || authorization.encryptedContext() == null) {
            throw invalidState();
        }
        String verifier;
        OnboardingContext context;
        try {
            verifier = codec.openVerifier(uid, authorization.encryptedCodeVerifier());
            context = codec.openContext(uid, authorization.encryptedContext());
        } catch (IllegalStateException exception) {
            // Tampered, foreign, or sealed with an unknown key. The state is already consumed, so the user must start
            // again — the same answer as any other unusable state, not a 500.
            LOGGER.warn("Medtronic authorization state for uid={} could not be opened", uid);
            throw invalidState();
        }

        CareLinkSession session;
        try {
            session = bridge.exchange(code, verifier, context.region());
        } catch (CareLinkBridgeException exception) {
            if (exception.isAuthCodeRejected()) {
                LOGGER.info("Medtronic authorization rejected for uid={}: {}", uid,
                        MedtronicAuthorizationException.CODE_REJECTED);
                throw new MedtronicAuthorizationException(
                        "Medtronic did not accept the sign-in. Please connect again.",
                        MedtronicAuthorizationException.CODE_REJECTED);
            }
            throw exception;
        }

        EncryptedValue sealed = codec.sealSession(uid, new SessionEnvelope(
                MedtronicSessionCodec.ENVELOPE_VERSION, context.username(), context.region(), context.countryCode(),
                session));
        Instant now = clock.instant();
        boolean saved = connectionRepository.saveConnectedIfNotSuperseded(new ProviderConnectionDocument(
                uid,
                PROVIDER,
                ProviderConnectionDocument.STATUS_CONNECTED,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                now,
                null,
                now,
                now,
                sealed), authorization.createdAt());
        if (!saved) {
            // A newer connect or a disconnect happened after this attempt started: the user's later decision wins.
            // The just-exchanged session is discarded, never stored.
            LOGGER.info("Medtronic authorization rejected for uid={}: {}", uid, MedtronicAuthorizationException.SUPERSEDED);
            throw new MedtronicAuthorizationException(
                    "This Medtronic sign-in was replaced by a newer connection change. Please connect again.",
                    MedtronicAuthorizationException.SUPERSEDED);
        }
        try {
            // Due immediately, backoff reset: Firestore range queries skip documents without nextSyncAt, so a new or
            // reconnected user would otherwise never be picked up by the background scheduler.
            connectionRepository.scheduleSync(uid, PROVIDER, now, now);
        } catch (RuntimeException exception) {
            // The connection itself is saved; a manual sync still works and sets the next due time.
            LOGGER.warn("Medtronic connected for uid={} but scheduling failed: {}", uid,
                    exception.getClass().getSimpleName());
        }
        LOGGER.info("Medtronic connected for uid={}", uid);
    }

    private void discardState(String stateHash, String uid) {
        try {
            stateRepository.consumeOwned(stateHash, uid, PROVIDER, clock.instant());
        } catch (RuntimeException exception) {
            LOGGER.warn("Medtronic state cleanup failed: {}", exception.getClass().getSimpleName());
        }
    }

    private static MedtronicAuthorizationException invalidState() {
        return new MedtronicAuthorizationException(
                "This Medtronic sign-in is invalid or has expired. Please connect again.",
                MedtronicAuthorizationException.INVALID_STATE);
    }

    private String randomUrlSafe(int bytes) {
        byte[] buffer = new byte[bytes];
        random.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    static String sha256Hex(String value) {
        return HexFormat.of().formatHex(sha256(value));
    }

    static String s256(String verifier) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(sha256(verifier));
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }
}
