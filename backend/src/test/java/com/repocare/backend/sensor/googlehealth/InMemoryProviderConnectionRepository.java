package com.repocare.backend.sensor.googlehealth;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.DataDeletionState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.PairedWearable;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Test double mirroring the partial-update semantics of the Firestore repository. */
class InMemoryProviderConnectionRepository implements ProviderConnectionRepository {

    final Map<String, ProviderConnectionDocument> connections = new HashMap<>();
    final Map<String, String> links = new HashMap<>();
    final Map<String, String> leaseOwners = new HashMap<>();
    final Map<String, Instant> leaseExpiries = new HashMap<>();

    private static String key(String uid, String provider) {
        return uid + "_" + provider;
    }

    void put(ProviderConnectionDocument connection) {
        connections.put(key(connection.uid(), connection.provider()), connection);
    }

    @Override
    public Optional<ProviderConnectionDocument> find(String uid, String provider) {
        return Optional.ofNullable(connections.get(key(uid, provider)));
    }

    @Override
    public void saveConnected(ProviderConnectionDocument connection) {
        ProviderConnectionDocument existing = connections.get(key(connection.uid(), connection.provider()));
        put(new ProviderConnectionDocument(
                connection.uid(), connection.provider(), connection.status(), connection.providerUserId(),
                connection.legacyUserId(), connection.grantedScopes(), connection.encryptedRefreshToken(),
                existing == null ? List.of() : existing.pairedWearables(),
                existing == null ? Map.of() : existing.metrics(),
                existing == null ? null : existing.lastSyncAt(),
                existing == null ? null : existing.lastSyncResult(),
                null,
                existing == null ? null : existing.dataDeletion(),
                connection.connectedAt(), null,
                existing == null ? connection.createdAt() : existing.createdAt(),
                connection.updatedAt()));
    }

    @Override
    public boolean claimAccountLink(String provider, String providerUserId, String uid, Instant now) {
        String linked = links.putIfAbsent(provider + "_" + providerUserId, uid);
        return linked == null || linked.equals(uid);
    }

    @Override
    public void releaseAccountLink(String provider, String providerUserId, String uid) {
        links.remove(provider + "_" + providerUserId, uid);
    }

    @Override
    public void updateRefreshToken(String uid, String provider, EncryptedValue refreshToken, Instant now) {
        ProviderConnectionDocument current = connections.get(key(uid, provider));
        if (current == null || !ProviderConnectionDocument.STATUS_CONNECTED.equals(current.status())) {
            return; // GH-5: never written back onto a disconnected record.
        }
        update(uid, provider, c -> copy(c, c.status(), c.statusReason(), refreshToken, c.metrics(), c.lastSyncAt(),
                c.lastSyncResult(), c.pairedWearables(), c.dataDeletion(), c.disconnectedAt()));
    }

    @Override
    public boolean replaceEncryptedSession(String uid, String provider, EncryptedValue expected,
            EncryptedValue replacement, Instant now) {
        // Google Health never stores a sealed session, so there is never a matching value to replace.
        return false;
    }

    @Override
    public boolean markNotConnectedIfSessionMatches(String uid, String provider, EncryptedValue expected,
            String status, String reason, Instant now) {
        // Same reasoning: no sealed session ever matches for Google Health.
        return false;
    }

    @Override
    public boolean saveConnectedIfNotSuperseded(ProviderConnectionDocument connection, Instant authorizationIssuedAt) {
        ProviderConnectionDocument existing = connections.get(key(connection.uid(), connection.provider()));
        if (existing != null && (isAfter(existing.connectedAt(), authorizationIssuedAt)
                || isAfter(existing.disconnectedAt(), authorizationIssuedAt))) {
            return false;
        }
        saveConnected(connection);
        return true;
    }

    // Google Health never uses the fenced Medtronic sync lease or scheduler; a call here would be a wiring mistake.

    @Override
    public com.repocare.backend.firebase.repository.ProviderSyncLease.Attempt acquireSyncLease(String uid,
            String provider, String owner, Instant now, Instant expiresAt, java.time.Duration minAttemptGap) {
        throw new UnsupportedOperationException("Google Health does not use the fenced sync lease");
    }

    @Override
    public boolean renewSyncLease(String uid, String provider, String owner, long token, Instant now,
            Instant expiresAt) {
        throw new UnsupportedOperationException("Google Health does not use the fenced sync lease");
    }

    @Override
    public boolean completeSync(String uid, String provider, String owner, long token,
            com.repocare.backend.firebase.repository.ProviderSyncLease.Completion completion) {
        throw new UnsupportedOperationException("Google Health does not use the fenced sync lease");
    }

    @Override
    public void releaseSyncLease(String uid, String provider, String owner, long token) {
        throw new UnsupportedOperationException("Google Health does not use the fenced sync lease");
    }

    @Override
    public void scheduleSync(String uid, String provider, Instant at, Instant now) {
        throw new UnsupportedOperationException("Google Health has no server-owned scheduler");
    }

    @Override
    public List<String> findDueSyncs(String provider, Instant now, int limit) {
        throw new UnsupportedOperationException("Google Health has no server-owned scheduler");
    }

    private static boolean isAfter(Instant event, Instant issuedAt) {
        return event != null && issuedAt != null && event.isAfter(issuedAt);
    }

    @Override
    public void markNotConnected(String uid, String provider, String status, String reason, Instant now) {
        ProviderConnectionDocument current = connections.get(key(uid, provider));
        if (current == null) {
            current = empty(uid, provider);
        }
        put(copy(current, status, reason, null, current.metrics(), current.lastSyncAt(), current.lastSyncResult(),
                current.pairedWearables(), current.dataDeletion(),
                ProviderConnectionDocument.STATUS_DISCONNECTED.equals(status) ? now : current.disconnectedAt()));
        leaseOwners.remove(key(uid, provider));
    }

    @Override
    public void updateMetricState(String uid, String provider, String metricKey, MetricSyncState state, Instant now) {
        update(uid, provider, c -> {
            Map<String, MetricSyncState> metrics = new LinkedHashMap<>(c.metrics());
            metrics.put(metricKey, state);
            return copy(c, c.status(), c.statusReason(), c.encryptedRefreshToken(), metrics, c.lastSyncAt(),
                    c.lastSyncResult(), c.pairedWearables(), c.dataDeletion(), c.disconnectedAt());
        });
    }

    @Override
    public void clearMetricStates(String uid, String provider, Instant now) {
        update(uid, provider, c -> copy(c, c.status(), c.statusReason(), c.encryptedRefreshToken(), Map.of(),
                c.lastSyncAt(), c.lastSyncResult(), c.pairedWearables(), c.dataDeletion(), c.disconnectedAt()));
    }

    @Override
    public void updateSyncSummary(String uid, String provider, Instant lastSyncAt, String lastSyncResult,
            List<PairedWearable> pairedWearables, Instant now) {
        update(uid, provider, c -> copy(c, c.status(), c.statusReason(), c.encryptedRefreshToken(), c.metrics(),
                lastSyncAt != null ? lastSyncAt : c.lastSyncAt(), lastSyncResult,
                pairedWearables != null ? pairedWearables : c.pairedWearables(), c.dataDeletion(), c.disconnectedAt()));
    }

    @Override
    public void updateDataDeletion(String uid, String provider, DataDeletionState state, Instant now) {
        ProviderConnectionDocument current = connections.getOrDefault(key(uid, provider), empty(uid, provider));
        put(copy(current, current.status(), current.statusReason(), current.encryptedRefreshToken(),
                current.metrics(), current.lastSyncAt(), current.lastSyncResult(), current.pairedWearables(), state,
                current.disconnectedAt()));
    }

    @Override
    public boolean acquireLease(String uid, String provider, String owner, Instant now, Instant expiresAt) {
        String key = key(uid, provider);
        String currentOwner = leaseOwners.get(key);
        Instant currentExpiry = leaseExpiries.get(key);
        if (currentOwner != null && !currentOwner.equals(owner) && currentExpiry != null && currentExpiry.isAfter(now)) {
            return false;
        }
        leaseOwners.put(key, owner);
        leaseExpiries.put(key, expiresAt);
        return true;
    }

    /** Hook to simulate another operation taking the lease at the moment {@code renewLease} is called. */
    Runnable beforeRenew = () -> { };
    int renewals;

    @Override
    public boolean renewLease(String uid, String provider, String owner, Instant expiresAt) {
        beforeRenew.run();
        String key = key(uid, provider);
        if (!owner.equals(leaseOwners.get(key))) {
            return false;
        }
        renewals++;
        leaseExpiries.put(key, expiresAt);
        return true;
    }

    @Override
    public void releaseLease(String uid, String provider, String owner) {
        leaseOwners.remove(key(uid, provider), owner);
    }

    private void update(String uid, String provider,
            java.util.function.UnaryOperator<ProviderConnectionDocument> change) {
        ProviderConnectionDocument current = connections.get(key(uid, provider));
        put(change.apply(current == null ? empty(uid, provider) : current));
    }

    private static ProviderConnectionDocument empty(String uid, String provider) {
        return new ProviderConnectionDocument(uid, provider, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null);
    }

    private static ProviderConnectionDocument copy(ProviderConnectionDocument c, String status, String reason,
            EncryptedValue token, Map<String, MetricSyncState> metrics, Instant lastSyncAt, String lastSyncResult,
            List<PairedWearable> wearables, DataDeletionState deletion, Instant disconnectedAt) {
        return new ProviderConnectionDocument(c.uid(), c.provider(), status, c.providerUserId(), c.legacyUserId(),
                c.grantedScopes(), token, wearables, metrics, lastSyncAt, lastSyncResult, reason, deletion,
                c.connectedAt(), disconnectedAt, c.createdAt(), c.updatedAt());
    }
}
