package com.repocare.backend.sensor.medtronic;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.OAuthStateDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.DataDeletionState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.PairedWearable;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.repository.HealthSampleMerge;
import com.repocare.backend.firebase.repository.HealthSampleMerger;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.OAuthStateRepository;
import com.repocare.backend.firebase.repository.ProviderSyncLease;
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

    /**
     * In-memory {@code healthSamples}. {@code mergeSamples} runs the production {@link HealthSampleMerger} under a
     * lock (standing in for the Firestore transaction); queries are scoped exactly like the Firestore repository.
     */
    static class InMemorySamples implements HealthSampleRepository {

        final Map<String, HealthSampleBucketDocument> buckets = new java.util.TreeMap<>();
        int documentWrites;
        /** The connections whose lease a guarded merge checks (the Firestore transaction reads that document). */
        private final InMemoryConnections connections;

        InMemorySamples() {
            this(null);
        }

        InMemorySamples(InMemoryConnections connections) {
            this.connections = connections;
        }

        /**
         * Lease check and merge under BOTH locks (connections, then samples — no other path takes them in reverse),
         * standing in for the single Firestore transaction that reads the lease and writes the bucket.
         */
        @Override
        public HealthSampleMerge.Result mergeSamplesUnderLease(HealthSampleMerge merge, ProviderSyncLease.Guard guard) {
            if (connections == null) {
                throw new IllegalStateException("InMemorySamples needs its InMemoryConnections for guarded merges");
            }
            synchronized (connections) {
                if (!connections.leaseValid(merge.uid(), guard)) {
                    throw new ProviderSyncLease.LeaseNotHeldException();
                }
                return mergeSamples(merge);
            }
        }

        @Override
        public synchronized HealthSampleMerge.Result mergeSamples(HealthSampleMerge merge) {
            HealthSampleMerger.validate(merge);
            List<HealthSampleBucketDocument> stored = new java.util.ArrayList<>();
            for (int part = 1; buckets.containsKey(HealthSampleMerger.partId(merge.documentId(), part)); part++) {
                stored.add(buckets.get(HealthSampleMerger.partId(merge.documentId(), part)));
            }
            HealthSampleMerger.Plan plan = HealthSampleMerger.plan(merge, stored);
            plan.writes().forEach(bucket -> buckets.put(bucket.documentId(), bucket));
            plan.deletes().forEach(buckets::remove);
            documentWrites += plan.writes().size() + plan.deletes().size();
            return plan.result();
        }

        @Override
        public synchronized void replaceBuckets(String uid, String source, String dataType, Instant windowStart,
                Instant windowEnd, List<HealthSampleBucketDocument> replacement) {
            buckets.values().removeIf(b -> b.uid().equals(uid) && b.source().equals(source)
                    && b.dataType().equals(dataType) && !b.bucketStart().isBefore(windowStart)
                    && b.bucketStart().isBefore(windowEnd));
            replacement.forEach(b -> buckets.put(b.documentId(), b));
        }

        @Override
        public synchronized List<HealthSampleBucketDocument> findBuckets(String uid, String source, String dataType,
                Instant from, Instant to, boolean summariesOnly) {
            return buckets.values().stream()
                    .filter(b -> b.uid().equals(uid) && b.source().equals(source) && b.dataType().equals(dataType))
                    .filter(b -> !b.bucketStart().isBefore(from.minus(Duration.ofDays(1)))
                            && b.bucketStart().isBefore(to))
                    .filter(b -> b.bucketEnd() == null || b.bucketEnd().isAfter(from))
                    .sorted(java.util.Comparator.comparing(HealthSampleBucketDocument::bucketStart)
                            .thenComparingInt(HealthSampleBucketDocument::part))
                    .toList();
        }

        @Override
        public synchronized int deleteBySource(String uid, String source, int limit) {
            throw new UnsupportedOperationException("Medtronic never deletes stored readings");
        }
    }

    /** A Google Health glucose bucket for the same user and day: must never be touched by Medtronic. */
    static HealthSampleBucketDocument googleHealthGlucose(String uid, Instant bucketStart, double value) {
        return new HealthSampleBucketDocument(uid + "_GOOGLE_HEALTH_blood-glucose_"
                + java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHH").withZone(ZoneOffset.UTC).format(bucketStart),
                uid, "GOOGLE_HEALTH", "blood-glucose", "mg/dL", "MANUAL", bucketStart, bucketStart.plus(Duration.ofDays(1)),
                "P1D", null, 1, List.of(3600L), List.of(value), null, null, 1, value, value, value, null, List.of(),
                bucketStart, 1);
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
    static class InMemoryConnections implements ProviderConnectionRepository {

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
            return Optional.ofNullable(connections.get(key(uid, provider))).filter(c -> uid.equals(c.uid()))
                    .map(c -> withSchedule(c, schedules.get(key(uid, provider))));
        }

        // ---- fenced sync lease + schedule, stored like the Firestore top-level fields ------------------------

        /** Mutable per-connection scheduling state (Firestore: nextSyncAt, syncLease, syncLeaseSequence, ...). */
        static final class Schedule {
            Instant nextSyncAt;
            long failureCount;
            Instant lastAttemptAt;
            String leaseOwner;
            Instant leaseExpiresAt;
            Long leaseToken;
            long sequence;
        }

        final Map<String, Schedule> schedules = new HashMap<>();

        synchronized Schedule schedule(String uid) {
            return schedules.computeIfAbsent(key(uid, MedtronicSessionCodec.PROVIDER), ignored -> new Schedule());
        }

        private static ProviderConnectionDocument withSchedule(ProviderConnectionDocument c, Schedule s) {
            if (s == null) {
                return c;
            }
            return new ProviderConnectionDocument(c.uid(), c.provider(), c.status(), c.providerUserId(),
                    c.legacyUserId(), c.grantedScopes(), c.encryptedRefreshToken(), c.pairedWearables(), c.metrics(),
                    c.lastSyncAt(), c.lastSyncResult(), c.statusReason(), c.dataDeletion(), c.connectedAt(),
                    c.disconnectedAt(), c.createdAt(), c.updatedAt(), c.encryptedSession(),
                    new ProviderConnectionDocument.SyncSchedule(s.nextSyncAt, s.failureCount, s.lastAttemptAt,
                            s.leaseOwner, s.leaseExpiresAt, s.leaseToken));
        }

        @Override
        public synchronized ProviderSyncLease.Attempt acquireSyncLease(String uid, String provider, String owner,
                Instant now, Instant expiresAt, Duration minAttemptGap) {
            ProviderConnectionDocument c = connections.get(key(uid, provider));
            if (c == null || !uid.equals(c.uid()) || !ProviderConnectionDocument.STATUS_CONNECTED.equals(c.status())
                    || c.encryptedSession() == null) {
                return ProviderSyncLease.Attempt.of(ProviderSyncLease.Status.NOT_ELIGIBLE);
            }
            Schedule s = schedules.computeIfAbsent(key(uid, provider), ignored -> new Schedule());
            if (s.leaseExpiresAt != null && s.leaseExpiresAt.isAfter(now)) {
                return ProviderSyncLease.Attempt.of(ProviderSyncLease.Status.HELD);
            }
            if (s.lastAttemptAt != null && minAttemptGap != null) {
                Duration since = Duration.between(s.lastAttemptAt, now);
                if (!since.isNegative() && since.compareTo(minAttemptGap) < 0) {
                    return ProviderSyncLease.Attempt.throttled(minAttemptGap.minus(since));
                }
            }
            s.sequence++;
            s.leaseOwner = owner;
            s.leaseExpiresAt = expiresAt;
            s.leaseToken = s.sequence;
            s.lastAttemptAt = now;
            return ProviderSyncLease.Attempt.acquired(s.sequence);
        }

        /** Same rule as FirestoreProviderConnectionRepository.leaseValid. */
        synchronized boolean leaseValid(String uid, ProviderSyncLease.Guard guard) {
            ProviderConnectionDocument c = connections.get(key(uid, guard.provider()));
            Schedule s = schedules.get(key(uid, guard.provider()));
            return c != null && ProviderConnectionDocument.STATUS_CONNECTED.equals(c.status())
                    && c.encryptedSession() != null && holds(uid, guard.provider(), guard.owner(), guard.token())
                    && s.leaseExpiresAt != null && s.leaseExpiresAt.isAfter(guard.now());
        }

        private boolean holds(String uid, String provider, String owner, long token) {
            Schedule s = schedules.get(key(uid, provider));
            return s != null && owner.equals(s.leaseOwner) && s.leaseToken != null && s.leaseToken == token;
        }

        @Override
        public synchronized boolean renewSyncLease(String uid, String provider, String owner, long token, Instant now,
                Instant expiresAt) {
            Schedule s = schedules.get(key(uid, provider));
            if (!holds(uid, provider, owner, token) || s.leaseExpiresAt == null || !s.leaseExpiresAt.isAfter(now)) {
                return false;
            }
            s.leaseExpiresAt = expiresAt;
            return true;
        }

        @Override
        public synchronized boolean completeSync(String uid, String provider, String owner, long token,
                ProviderSyncLease.Completion completion) {
            if (!holds(uid, provider, owner, token)) {
                return false;
            }
            if (completion.metric() != null) {
                updateMetricState(uid, provider, completion.metricKey(), completion.metric(), completion.now());
            }
            updateSyncSummary(uid, provider, completion.lastSyncAt(), completion.lastSyncResult(), null,
                    completion.now());
            Schedule s = schedules.get(key(uid, provider));
            s.nextSyncAt = completion.nextSyncAt();
            s.failureCount = completion.failureCount();
            s.leaseOwner = null;
            s.leaseExpiresAt = null;
            s.leaseToken = null;
            return true;
        }

        @Override
        public synchronized void releaseSyncLease(String uid, String provider, String owner, long token) {
            if (holds(uid, provider, owner, token)) {
                Schedule s = schedules.get(key(uid, provider));
                s.leaseOwner = null;
                s.leaseExpiresAt = null;
                s.leaseToken = null;
            }
        }

        @Override
        public synchronized void scheduleSync(String uid, String provider, Instant at, Instant now) {
            Schedule s = schedules.computeIfAbsent(key(uid, provider), ignored -> new Schedule());
            s.nextSyncAt = at;
            s.failureCount = 0;
        }

        /** Same filter and order as the Firestore query (provider, status == CONNECTED, nextSyncAt <= now). */
        @Override
        public synchronized List<String> findDueSyncs(String provider, Instant now, int limit) {
            return connections.values().stream()
                    .filter(c -> provider.equals(c.provider())
                            && ProviderConnectionDocument.STATUS_CONNECTED.equals(c.status()))
                    .filter(c -> {
                        Schedule s = schedules.get(key(c.uid(), c.provider()));
                        return s != null && s.nextSyncAt != null && !s.nextSyncAt.isAfter(now);
                    })
                    .sorted(java.util.Comparator.comparing(c -> schedules.get(key(c.uid(), c.provider())).nextSyncAt))
                    .limit(limit)
                    .map(ProviderConnectionDocument::uid)
                    .toList();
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
            // Like Firestore: syncLease is deleted; nextSyncAt, failure count and the token sequence remain.
            Schedule s = schedules.get(key(uid, provider));
            if (s != null) {
                s.leaseOwner = null;
                s.leaseExpiresAt = null;
                s.leaseToken = null;
            }
        }

        /** Merge semantics like Firestore: only this metric key changes; the session and status are untouched. */
        @Override
        public synchronized void updateMetricState(String uid, String provider, String metricKey,
                MetricSyncState state, Instant now) {
            ProviderConnectionDocument c = connections.get(key(uid, provider));
            if (c == null) {
                c = new ProviderConnectionDocument(uid, provider, null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null, null);
            }
            Map<String, MetricSyncState> metrics = new java.util.LinkedHashMap<>(c.metrics());
            metrics.put(metricKey, state);
            put(new ProviderConnectionDocument(c.uid(), c.provider(), c.status(), c.providerUserId(),
                    c.legacyUserId(), c.grantedScopes(), null, c.pairedWearables(), metrics, c.lastSyncAt(),
                    c.lastSyncResult(), c.statusReason(), c.dataDeletion(), c.connectedAt(), c.disconnectedAt(),
                    c.createdAt(), c.updatedAt(), c.encryptedSession()));
        }

        @Override
        public void clearMetricStates(String uid, String provider, Instant now) {
            throw new UnsupportedOperationException();
        }

        /** Merge semantics like Firestore: a null {@code lastSyncAt} keeps the previous one. */
        @Override
        public synchronized void updateSyncSummary(String uid, String provider, Instant lastSyncAt,
                String lastSyncResult, List<PairedWearable> pairedWearables, Instant now) {
            ProviderConnectionDocument c = connections.get(key(uid, provider));
            if (c == null) {
                return;
            }
            put(new ProviderConnectionDocument(c.uid(), c.provider(), c.status(), c.providerUserId(),
                    c.legacyUserId(), c.grantedScopes(), null,
                    pairedWearables != null ? pairedWearables : c.pairedWearables(), c.metrics(),
                    lastSyncAt != null ? lastSyncAt : c.lastSyncAt(), lastSyncResult, c.statusReason(),
                    c.dataDeletion(), c.connectedAt(), c.disconnectedAt(), c.createdAt(), c.updatedAt(),
                    c.encryptedSession()));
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
        public boolean renewLease(String uid, String provider, String owner, Instant expiresAt) {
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
