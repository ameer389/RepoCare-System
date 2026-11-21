package com.repocare.backend.sensor.medtronic;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.OAuthStateDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.DataDeletionState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.PairedWearable;
import com.repocare.backend.firebase.repository.OAuthStateRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Test-only keys, fixtures and in-memory repositories. Every value here is synthetic. */
final class MedtronicTestSupport {

    /** 32 bytes 0x40..0x5f — test-only, deliberately different from the Google Health test keys. */
    static final String KEY_ONE = "m1:QEFCQ0RFRkdISUpLTE1OT1BRUlNUVVZXWFlaW1xdXl8=";
    /** 32 bytes 0x60..0x7f — test-only. */
    static final String KEY_TWO = "m2:YGFiY2RlZmdoaWprbG1ub3BxcnN0dXZ3eHl6e3x9fn8=";
    static final String BRIDGE_TOKEN = "test-bridge-token-0123456789-abcdefghij";
    static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");

    private MedtronicTestSupport() {
    }

    static MedtronicProperties properties() {
        return properties("http://127.0.0.1:4100", false);
    }

    static MedtronicProperties properties(String bridgeUrl, boolean manualCompletion) {
        return new MedtronicProperties(true, bridgeUrl, BRIDGE_TOKEN, KEY_ONE, "m1", "EU", "sa",
                Duration.ofMinutes(10), Duration.ofSeconds(5), Duration.ofSeconds(100), manualCompletion);
    }

    static ObjectMapper objectMapper() {
        return new ObjectMapper().registerModule(new JavaTimeModule());
    }

    static MedtronicSessionCodec codec() {
        return codec(KEY_ONE, "m1");
    }

    static MedtronicSessionCodec codec(String keys, String activeKeyId) {
        return new MedtronicSessionCodec(new MedtronicSessionCipher(keys, activeKeyId, new SecureRandom()),
                objectMapper());
    }

    static CareLinkSession session(String marker) {
        return new CareLinkSession("access-" + marker, "refresh-" + marker, "synthetic-client",
                "https://carelink-login.minimed.eu/oauth/token", "openid offline_access", "synthetic-audience");
    }

    static MedtronicSessionCodec.SessionEnvelope envelope(String username, CareLinkSession session) {
        return new MedtronicSessionCodec.SessionEnvelope(MedtronicSessionCodec.ENVELOPE_VERSION, username, "EU", "sa",
                session);
    }

    /** A CONNECTED Medtronic connection holding {@code sealed}. */
    static ProviderConnectionDocument connected(String uid, EncryptedValue sealed) {
        return new ProviderConnectionDocument(uid, MedtronicSessionCodec.PROVIDER,
                ProviderConnectionDocument.STATUS_CONNECTED, null, null, null, null, null, null, null, null, null,
                null, NOW.minusSeconds(3600), null, NOW.minusSeconds(3600), NOW.minusSeconds(3600), sealed);
    }

    /** A clock the test can move. */
    static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }

    /**
     * Mirrors FirestoreOAuthStateRepository. Every method is synchronized, standing in for a Firestore transaction:
     * consume is single-use and deletes even expired states; consumeOwned never touches a state it does not own.
     */
    static final class InMemoryStates implements OAuthStateRepository {

        final Map<String, OAuthStateDocument> states = new HashMap<>();

        @Override
        public synchronized void save(OAuthStateDocument state) {
            states.put(state.stateHash(), state);
        }

        @Override
        public synchronized Optional<OAuthStateDocument> consume(String stateHash, Instant now) {
            OAuthStateDocument state = states.remove(stateHash);
            if (state == null || state.expiresAt() == null || !state.expiresAt().isAfter(now)) {
                return Optional.empty();
            }
            return Optional.of(state);
        }

        @Override
        public synchronized Optional<OAuthStateDocument> consumeOwned(String stateHash, String uid, String provider,
                Instant now) {
            OAuthStateDocument state = states.get(stateHash);
            if (state == null || !uid.equals(state.uid()) || !provider.equals(state.provider())) {
                return Optional.empty();
            }
            return consume(stateHash, now);
        }
    }

    /**
     * Mirrors the Firestore repository's semantics for the fields Medtronic uses, including encryptedSession,
     * the compare-and-set update, and markNotConnected deleting the session while keeping everything else.
     */
    static final class InMemoryConnections implements ProviderConnectionRepository {

        final Map<String, ProviderConnectionDocument> connections = new HashMap<>();

        private static String key(String uid, String provider) {
            return uid + "_" + provider;
        }

        synchronized void put(ProviderConnectionDocument connection) {
            connections.put(key(connection.uid(), connection.provider()), connection);
        }

        synchronized ProviderConnectionDocument get(String uid) {
            return connections.get(key(uid, MedtronicSessionCodec.PROVIDER));
        }

        @Override
        public synchronized Optional<ProviderConnectionDocument> find(String uid, String provider) {
            return Optional.ofNullable(connections.get(key(uid, provider))).filter(c -> uid.equals(c.uid()));
        }

        @Override
        public synchronized boolean saveConnectedIfNotSuperseded(ProviderConnectionDocument c, Instant issuedAt) {
            ProviderConnectionDocument existing = connections.get(key(c.uid(), c.provider()));
            if (existing != null && (isAfter(existing.connectedAt(), issuedAt)
                    || isAfter(existing.disconnectedAt(), issuedAt))) {
                return false;
            }
            saveConnected(c);
            return true;
        }

        private static boolean isAfter(Instant event, Instant issuedAt) {
            return event != null && issuedAt != null && event.isAfter(issuedAt);
        }

        @Override
        public synchronized boolean markNotConnectedIfSessionMatches(String uid, String provider,
                EncryptedValue expected, String status, String reason, Instant now) {
            ProviderConnectionDocument c = connections.get(key(uid, provider));
            if (c == null || !ProviderConnectionDocument.STATUS_CONNECTED.equals(c.status())
                    || !Objects.equals(expected, c.encryptedSession())) {
                return false;
            }
            markNotConnected(uid, provider, status, reason, now);
            return true;
        }

        @Override
        public synchronized void saveConnected(ProviderConnectionDocument c) {
            ProviderConnectionDocument existing = connections.get(key(c.uid(), c.provider()));
            put(new ProviderConnectionDocument(c.uid(), c.provider(), c.status(), c.providerUserId(),
                    c.legacyUserId(), c.grantedScopes(), c.encryptedRefreshToken(),
                    existing == null ? List.of() : existing.pairedWearables(),
                    existing == null ? Map.of() : existing.metrics(),
                    existing == null ? null : existing.lastSyncAt(),
                    existing == null ? null : existing.lastSyncResult(),
                    null,
                    existing == null ? null : existing.dataDeletion(),
                    c.connectedAt(), null,
                    existing == null ? c.createdAt() : existing.createdAt(),
                    c.updatedAt(),
                    c.encryptedSession() != null ? c.encryptedSession()
                            : existing == null ? null : existing.encryptedSession()));
        }

        @Override
        public boolean claimAccountLink(String provider, String providerUserId, String uid, Instant now) {
            throw new UnsupportedOperationException("Medtronic does not use account links");
        }

        @Override
        public void releaseAccountLink(String provider, String providerUserId, String uid) {
            throw new UnsupportedOperationException("Medtronic does not use account links");
        }

        @Override
        public void updateRefreshToken(String uid, String provider, EncryptedValue refreshToken, Instant now) {
            throw new UnsupportedOperationException("Medtronic stores a sealed session, not a refresh token");
        }

        @Override
        public synchronized boolean replaceEncryptedSession(String uid, String provider, EncryptedValue expected,
                EncryptedValue replacement, Instant now) {
            ProviderConnectionDocument c = connections.get(key(uid, provider));
            if (c == null || !ProviderConnectionDocument.STATUS_CONNECTED.equals(c.status())
                    || !Objects.equals(expected, c.encryptedSession())) {
                return false;
            }
            put(copy(c, c.status(), c.statusReason(), c.disconnectedAt(), replacement));
            return true;
        }

        @Override
        public synchronized void markNotConnected(String uid, String provider, String status, String reason,
                Instant now) {
            ProviderConnectionDocument c = connections.get(key(uid, provider));
            if (c == null) {
                c = new ProviderConnectionDocument(uid, provider, null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null, null);
            }
            put(copy(c, status, reason,
                    ProviderConnectionDocument.STATUS_DISCONNECTED.equals(status) ? now : c.disconnectedAt(), null));
        }

        @Override
        public void updateMetricState(String uid, String provider, String metricKey, MetricSyncState state,
                Instant now) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void clearMetricStates(String uid, String provider, Instant now) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void updateSyncSummary(String uid, String provider, Instant lastSyncAt, String lastSyncResult,
                List<PairedWearable> pairedWearables, Instant now) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void updateDataDeletion(String uid, String provider, DataDeletionState state, Instant now) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean acquireLease(String uid, String provider, String owner, Instant now, Instant expiresAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void releaseLease(String uid, String provider, String owner) {
            throw new UnsupportedOperationException();
        }

        private static ProviderConnectionDocument copy(ProviderConnectionDocument c, String status, String reason,
                Instant disconnectedAt, EncryptedValue session) {
            return new ProviderConnectionDocument(c.uid(), c.provider(), status, c.providerUserId(),
                    c.legacyUserId(), c.grantedScopes(), null, c.pairedWearables(), c.metrics(), c.lastSyncAt(),
                    c.lastSyncResult(), reason, c.dataDeletion(), c.connectedAt(), disconnectedAt, c.createdAt(),
                    c.updatedAt(), session);
        }
    }
}
