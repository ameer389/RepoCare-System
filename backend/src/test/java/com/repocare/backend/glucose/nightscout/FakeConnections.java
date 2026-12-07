package com.repocare.backend.glucose.nightscout;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.DataDeletionState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.PairedWearable;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.SyncSchedule;
import com.repocare.backend.firebase.repository.GlucoseWriteFence;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.firebase.repository.ProviderSyncLease;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;

/**
 * In-memory {@link ProviderConnectionRepository} with the same lease semantics as the Firestore implementation for
 * the methods the Nightscout integration uses (fencing tokens, attempt gap, superseded-connect guard, session-matched
 * disconnect, due-sync query). Not Firestore: transactions are modelled by {@code synchronized}.
 */
final class FakeConnections implements ProviderConnectionRepository {

    private static final class Row {
        ProviderConnectionDocument document;
        String leaseOwner;
        Long leaseToken;
        Instant leaseExpiresAt;
        long sequence;
        Instant nextSyncAt;
        Instant lastAttemptAt;
        long failures;
        Map<String, MetricSyncState> metrics = new HashMap<>();
    }

    private final Map<String, Row> rows = new HashMap<>();
    /** When set, acquireSyncLease blocks until counted down (to test bounded Firestore waits). */
    volatile CountDownLatch hangAcquire;
    int completions;
    int renewals;
    /** Longest time between a lease grant or renewal and the next one (or the completion). */
    private Duration longestGap = Duration.ZERO;
    private Instant lastLeaseEvent;

    synchronized Duration longestLeaseGap() {
        return longestGap;
    }

    private void leaseEvent(Instant at) {
        if (lastLeaseEvent != null && Duration.between(lastLeaseEvent, at).compareTo(longestGap) > 0) {
            longestGap = Duration.between(lastLeaseEvent, at);
        }
        lastLeaseEvent = at;
    }

    @Override
    public synchronized Optional<ProviderConnectionDocument> find(String uid, String provider) {
        Row row = rows.get(uid);
        if (row == null) {
            return Optional.empty();
        }
        ProviderConnectionDocument d = row.document;
        return Optional.of(new ProviderConnectionDocument(d.uid(), d.provider(), d.status(), d.providerUserId(),
                d.legacyUserId(), d.grantedScopes(), d.encryptedRefreshToken(), d.pairedWearables(),
                Map.copyOf(row.metrics), d.lastSyncAt(), d.lastSyncResult(), d.statusReason(), d.dataDeletion(),
                d.connectedAt(), d.disconnectedAt(), d.createdAt(), d.updatedAt(), d.encryptedSession(),
                new SyncSchedule(row.nextSyncAt, row.failures, row.lastAttemptAt, row.leaseOwner, row.leaseExpiresAt,
                        row.leaseToken)));
    }

    @Override
    public synchronized boolean saveConnectedIfNotSuperseded(ProviderConnectionDocument connection, Instant issuedAt) {
        Row row = rows.get(connection.uid());
        if (row != null && (after(row.document.connectedAt(), issuedAt)
                || after(row.document.disconnectedAt(), issuedAt))) {
            return false;
        }
        if (row == null) {
            row = new Row();
            rows.put(connection.uid(), row);
        }
        ProviderConnectionDocument previous = row.document;
        row.document = with(connection, ProviderConnectionDocument.STATUS_CONNECTED, null,
                connection.encryptedSession(), previous == null ? null : previous.lastSyncAt(),
                previous == null ? null : previous.lastSyncResult(), connection.connectedAt(), null);
        return true;
    }

    @Override
    public synchronized void markNotConnected(String uid, String provider, String status, String reason, Instant now) {
        Row row = rows.get(uid);
        if (row == null) {
            return;
        }
        row.document = with(row.document, status, reason, null, row.document.lastSyncAt(),
                row.document.lastSyncResult(), row.document.connectedAt(), now);
        row.leaseOwner = null;
        row.leaseToken = null;
        row.leaseExpiresAt = null;
    }

    @Override
    public synchronized boolean markNotConnectedIfSessionMatches(String uid, String provider, EncryptedValue expected,
            String status, String reason, Instant now) {
        Row row = rows.get(uid);
        if (row == null || !ProviderConnectionDocument.STATUS_CONNECTED.equals(row.document.status())
                || !Objects.equals(expected, row.document.encryptedSession())) {
            return false;
        }
        markNotConnected(uid, provider, status, reason, now);
        return true;
    }

    @Override
    public ProviderSyncLease.Attempt acquireSyncLease(String uid, String provider, String owner, Instant now,
            Instant expiresAt, Duration minAttemptGap) {
        CountDownLatch hang = hangAcquire;
        if (hang != null) {
            try {
                hang.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        synchronized (this) {
            Row row = rows.get(uid);
            if (row == null || !ProviderConnectionDocument.STATUS_CONNECTED.equals(row.document.status())
                    || row.document.encryptedSession() == null) {
                return ProviderSyncLease.Attempt.of(ProviderSyncLease.Status.NOT_ELIGIBLE);
            }
            if (row.leaseOwner != null && row.leaseExpiresAt != null && row.leaseExpiresAt.isAfter(now)) {
                return ProviderSyncLease.Attempt.of(ProviderSyncLease.Status.HELD);
            }
            if (row.lastAttemptAt != null && row.lastAttemptAt.plus(minAttemptGap).isAfter(now)) {
                return ProviderSyncLease.Attempt.throttled(Duration.between(now, row.lastAttemptAt.plus(minAttemptGap)));
            }
            row.sequence++;
            row.leaseOwner = owner;
            row.leaseToken = row.sequence;
            row.leaseExpiresAt = expiresAt;
            row.lastAttemptAt = now;
            lastLeaseEvent = now;
            return ProviderSyncLease.Attempt.acquired(row.sequence);
        }
    }

    @Override
    public synchronized boolean renewSyncLease(String uid, String provider, String owner, long token, Instant now,
            Instant expiresAt) {
        Row row = rows.get(uid);
        if (!holds(row, owner, token) || !row.leaseExpiresAt.isAfter(now)) {
            return false;
        }
        row.leaseExpiresAt = expiresAt;
        renewals++;
        leaseEvent(now);
        return true;
    }

    @Override
    public synchronized boolean completeSync(String uid, String provider, String owner, long token,
            ProviderSyncLease.Completion completion) {
        Row row = rows.get(uid);
        if (!holds(row, owner, token)) {
            return false;
        }
        completions++;
        leaseEvent(completion.now());
        row.metrics.put(completion.metricKey(), completion.metric());
        row.document = with(row.document, row.document.status(), row.document.statusReason(),
                row.document.encryptedSession(),
                completion.lastSyncAt() != null ? completion.lastSyncAt() : row.document.lastSyncAt(),
                completion.lastSyncResult(), row.document.connectedAt(), row.document.disconnectedAt());
        row.nextSyncAt = completion.nextSyncAt();
        row.failures = completion.failureCount();
        row.leaseOwner = null;
        row.leaseToken = null;
        row.leaseExpiresAt = null;
        return true;
    }

    @Override
    public synchronized void releaseSyncLease(String uid, String provider, String owner, long token) {
        Row row = rows.get(uid);
        if (holds(row, owner, token)) {
            row.leaseOwner = null;
            row.leaseToken = null;
            row.leaseExpiresAt = null;
        }
    }

    @Override
    public synchronized void scheduleSync(String uid, String provider, Instant at, Instant now) {
        Row row = rows.get(uid);
        if (row != null) {
            row.nextSyncAt = at;
            row.failures = 0;
        }
    }

    @Override
    public synchronized List<String> findDueSyncs(String provider, Instant now, int limit) {
        return rows.entrySet().stream()
                .filter(e -> ProviderConnectionDocument.STATUS_CONNECTED.equals(e.getValue().document.status()))
                .filter(e -> e.getValue().nextSyncAt != null && !e.getValue().nextSyncAt.isAfter(now))
                .sorted(Comparator.comparing(e -> e.getValue().nextSyncAt))
                .limit(limit).map(Map.Entry::getKey).toList();
    }

    /** The same rule as the Firestore fence: lease held, unexpired, connected, and the same sealed session. */
    synchronized boolean fenceHolds(GlucoseWriteFence fence) {
        return rows.values().stream().anyMatch(row -> holds(row, fence.lease().owner(), fence.lease().token())
                && row.leaseExpiresAt.isAfter(fence.lease().now())
                && ProviderConnectionDocument.STATUS_CONNECTED.equals(row.document.status())
                && fence.session().equals(row.document.encryptedSession()));
    }

    synchronized Instant nextSyncAt(String uid) {
        return rows.get(uid).nextSyncAt;
    }

    synchronized void expireLease(String uid) {
        rows.get(uid).leaseExpiresAt = Instant.EPOCH;
    }

    private static boolean holds(Row row, String owner, long token) {
        return row != null && owner.equals(row.leaseOwner) && row.leaseToken != null && row.leaseToken == token;
    }

    private static boolean after(Instant event, Instant issuedAt) {
        return event != null && issuedAt != null && event.isAfter(issuedAt);
    }

    private static ProviderConnectionDocument with(ProviderConnectionDocument d, String status, String reason,
            EncryptedValue session, Instant lastSyncAt, String lastSyncResult, Instant connectedAt,
            Instant disconnectedAt) {
        return new ProviderConnectionDocument(d.uid(), d.provider(), status, d.providerUserId(), d.legacyUserId(),
                d.grantedScopes(), null, d.pairedWearables(), Map.of(), lastSyncAt, lastSyncResult, reason,
                d.dataDeletion(), connectedAt, disconnectedAt, d.createdAt(), d.updatedAt(), session, null);
    }

    // ---- not used by the Nightscout integration ---------------------------------------------------------------

    @Override
    public void saveConnected(ProviderConnectionDocument connection) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean claimAccountLink(String provider, String providerUserId, String uid, Instant now) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void releaseAccountLink(String provider, String providerUserId, String uid) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void updateRefreshToken(String uid, String provider, EncryptedValue refreshToken, Instant now) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean replaceEncryptedSession(String uid, String provider, EncryptedValue expected,
            EncryptedValue replacement, Instant now) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void updateMetricState(String uid, String provider, String metricKey, MetricSyncState state, Instant now) {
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
    public boolean renewLease(String uid, String provider, String owner, Instant expiresAt) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void releaseLease(String uid, String provider, String owner) {
        throw new UnsupportedOperationException();
    }
}
