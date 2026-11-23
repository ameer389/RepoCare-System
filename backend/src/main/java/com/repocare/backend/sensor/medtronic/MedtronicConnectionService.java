package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.sensor.medtronic.MedtronicSessionCodec.SessionEnvelope;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkReading;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSyncResult;
import com.repocare.backend.sensor.medtronic.dto.MedtronicStatusResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Medtronic connection status, disconnect, and every call that uses the stored CareLink session.
 *
 * <p>Session handling rules (the part that must never go wrong):
 * <ul>
 *   <li>The sealed session is decrypted only in memory, only for one bridge call.</li>
 *   <li>A session the bridge refreshed is sealed and persisted immediately — also when the call itself failed, since
 *       CareLink may rotate refresh tokens. Persisting is compare-and-set against the session that was used, so a
 *       refresh finishing after a disconnect or a newer reconnect is discarded rather than restoring old access.</li>
 *   <li>Only CareLink's explicit reauth signal moves the connection to {@code NEEDS_REAUTH}; bridge outages,
 *       timeouts and bad requests never do.</li>
 *   <li>Disconnect deletes the session but never touches stored health history.</li>
 * </ul>
 * Glucose storage (M3) and scheduling (M4) build on {@link #fetchLatestReadings}; nothing here writes health data.
 */
public class MedtronicConnectionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedtronicConnectionService.class);
    static final String PROVIDER = MedtronicSessionCodec.PROVIDER;
    public static final String STATUS_NOT_CONNECTED = "NOT_CONNECTED";
    static final String REASON_USER_DISCONNECTED = "USER_DISCONNECTED";
    static final String REASON_REAUTH_REQUIRED = "CARELINK_REAUTH_REQUIRED";

    private final ProviderConnectionRepository connectionRepository;
    private final CareLinkBridgeClient bridge;
    private final MedtronicSessionCodec codec;
    private final Clock clock;
    // Whether the background scheduler runs in this backend; reported in every status.
    private final boolean automaticSync;

    public MedtronicConnectionService(
            ProviderConnectionRepository connectionRepository,
            CareLinkBridgeClient bridge,
            MedtronicSessionCodec codec,
            Clock clock
    ) {
        this(connectionRepository, bridge, codec, clock, false);
    }

    public MedtronicConnectionService(
            ProviderConnectionRepository connectionRepository,
            CareLinkBridgeClient bridge,
            MedtronicSessionCodec codec,
            Clock clock,
            boolean automaticSync
    ) {
        this.connectionRepository = connectionRepository;
        this.bridge = bridge;
        this.codec = codec;
        this.clock = clock;
        this.automaticSync = automaticSync;
    }

    boolean automaticSync() {
        return automaticSync;
    }

    public MedtronicStatusResponse status(String uid) {
        return connectionRepository.find(uid, PROVIDER)
                .map(this::toStatus)
                .orElseGet(this::notConnected);
    }

    /** Stops access: deletes the stored session. Stored glucose history is kept. Idempotent. */
    public MedtronicStatusResponse disconnect(String uid) {
        if (connectionRepository.find(uid, PROVIDER).isEmpty()) {
            return notConnected();
        }
        connectionRepository.markNotConnected(uid, PROVIDER, ProviderConnectionDocument.STATUS_DISCONNECTED,
                REASON_USER_DISCONNECTED, clock.instant());
        LOGGER.info("Medtronic disconnected for uid={}", uid);
        return status(uid);
    }

    /**
     * Fetches recent readings through the bridge with the user's stored session, persisting any refreshed session.
     * Returns readings only — never the session. Does not store readings (Milestone 3).
     */
    public FetchResult fetchLatestReadings(String uid, Integer sgvLimit) {
        return withSession(uid, envelope -> {
            CareLinkSyncResult result = bridge.sync(envelope.username(), envelope.session(), envelope.region(),
                    envelope.countryCode(), sgvLimit);
            return new Outcome<>(
                    new FetchResult(result.readings(), result.deviceFamily(), result.lastDeviceUpdateAt(),
                            result.upstreamStale(), result.fetchedAt()),
                    result.sessionRefreshed() ? result.session() : null);
        });
    }

    /** Refreshes the stored session unconditionally (for example a proactive refresh before it expires). */
    public void refreshSession(String uid) {
        withSession(uid, envelope -> new Outcome<>(null, bridge.refresh(envelope.session())));
    }

    private <R> R withSession(String uid, SessionCall<R> call) {
        ProviderConnectionDocument connection = connectionRepository.find(uid, PROVIDER)
                .orElseThrow(MedtronicConnectionService::notConnectedConflict);
        if (!ProviderConnectionDocument.STATUS_CONNECTED.equals(connection.status())
                || connection.encryptedSession() == null) {
            throw ProviderConnectionDocument.STATUS_NEEDS_REAUTH.equals(connection.status())
                    ? needsReauthConflict()
                    : notConnectedConflict();
        }
        EncryptedValue current = connection.encryptedSession();
        SessionEnvelope envelope;
        try {
            envelope = codec.openSession(uid, current);
        } catch (IllegalStateException exception) {
            // Unknown key, tampered or foreign ciphertext. Do NOT delete it: a key misconfiguration must not wipe
            // every user's session. Reconnecting replaces it.
            LOGGER.warn("Medtronic session for uid={} could not be opened", uid);
            throw new MedtronicConflictException("Medtronic needs to be reconnected.", "SESSION_UNREADABLE");
        }

        Outcome<R> outcome;
        try {
            outcome = call.apply(envelope);
        } catch (CareLinkBridgeException exception) {
            if (exception.refreshedSession() != null) {
                current = persist(uid, current, envelope.withSession(exception.refreshedSession()));
            }
            if (exception.requiresReauth()) {
                markNeedsReauthIfUnchanged(uid, current);
            }
            throw exception;
        }

        if (outcome.refreshedSession() != null) {
            persist(uid, current, envelope.withSession(outcome.refreshedSession()));
        } else if (codec.needsRotation(current)) {
            persist(uid, current, envelope);
        }
        return outcome.result();
    }

    /** Seals and stores {@code replacement} only if {@code expected} is still the stored session. */
    private EncryptedValue persist(String uid, EncryptedValue expected, SessionEnvelope replacement) {
        EncryptedValue sealed = codec.sealSession(uid, replacement);
        if (connectionRepository.replaceEncryptedSession(uid, PROVIDER, expected, sealed, clock.instant())) {
            return sealed;
        }
        LOGGER.info("Medtronic refreshed session discarded for uid={}: connection changed meanwhile", uid);
        return expected;
    }

    /**
     * Atomic: only the session CareLink actually rejected can be marked. If a reconnect, disconnect or rotation
     * replaced it meanwhile, the stale signal is dropped inside the same transaction that would have written it.
     */
    private void markNeedsReauthIfUnchanged(String uid, EncryptedValue used) {
        if (connectionRepository.markNotConnectedIfSessionMatches(uid, PROVIDER, used,
                ProviderConnectionDocument.STATUS_NEEDS_REAUTH, REASON_REAUTH_REQUIRED, clock.instant())) {
            LOGGER.info("Medtronic needs reauthorization for uid={}", uid);
        } else {
            LOGGER.info("Medtronic reauth signal ignored for uid={}: session changed meanwhile", uid);
        }
    }

    private MedtronicStatusResponse toStatus(ProviderConnectionDocument connection) {
        String status = connection.status() == null ? STATUS_NOT_CONNECTED : connection.status();
        if (ProviderConnectionDocument.STATUS_CONNECTED.equals(status) && connection.encryptedSession() == null) {
            status = ProviderConnectionDocument.STATUS_NEEDS_REAUTH;
        }
        return new MedtronicStatusResponse(status, connection.statusReason(), connection.connectedAt(),
                connection.disconnectedAt(), connection.lastSyncAt(), connection.lastSyncResult(), automaticSync);
    }

    private MedtronicStatusResponse notConnected() {
        return new MedtronicStatusResponse(STATUS_NOT_CONNECTED, null, null, null, null, null, automaticSync);
    }

    private static MedtronicConflictException notConnectedConflict() {
        return new MedtronicConflictException("Medtronic is not connected.", "NOT_CONNECTED");
    }

    private static MedtronicConflictException needsReauthConflict() {
        return new MedtronicConflictException("Medtronic needs to be reconnected.", "NEEDS_REAUTH");
    }

    @FunctionalInterface
    private interface SessionCall<R> {
        Outcome<R> apply(SessionEnvelope envelope);
    }

    private record Outcome<R>(R result, CareLinkSession refreshedSession) {
    }

    /** Readings fetched from CareLink, without any session material. */
    public record FetchResult(
            List<CareLinkReading> readings,
            String deviceFamily,
            Instant lastDeviceUpdateAt,
            boolean upstreamStale,
            Instant fetchedAt
    ) {
    }
}
