package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.DataDeletionState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.PairedWearable;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Backend-only provider connections ({@code providerConnections}) and the one-account-per-user links
 * ({@code providerAccountLinks}). Partial updates never touch fields they do not own, so a concurrent
 * synchronization cannot restore a token removed by a disconnect.
 */
public interface ProviderConnectionRepository {

    Optional<ProviderConnectionDocument> find(String uid, String provider);

    /** Writes the connection fields after a successful authorization; keeps existing metric checkpoints. */
    void saveConnected(ProviderConnectionDocument connection);

    /**
     * Links the provider account to the user. Returns {@code false} if the provider account is already linked to a
     * different user.
     */
    boolean claimAccountLink(String provider, String providerUserId, String uid, Instant now);

    /** Removes the link only if it belongs to {@code uid}. */
    void releaseAccountLink(String provider, String providerUserId, String uid);

    /**
     * Stores a new refresh token, only while the connection is still {@code CONNECTED}; otherwise writes nothing, so a
     * disconnect that happened during a sync is never undone (GH-5).
     */
    void updateRefreshToken(String uid, String provider, EncryptedValue refreshToken, Instant now);

    /**
     * Compare-and-set for a sealed provider session (Medtronic). Writes {@code replacement} only if the connection is
     * still {@code CONNECTED} and still holds exactly {@code expected}; returns whether it wrote. A refresh that
     * finishes after a disconnect or a newer reconnect therefore can never restore or overwrite a session.
     */
    boolean replaceEncryptedSession(String uid, String provider, EncryptedValue expected, EncryptedValue replacement,
            Instant now);

    /**
     * Atomic conditional {@link #markNotConnected}: applies only if the connection is still {@code CONNECTED} and still
     * holds exactly {@code expected}; returns whether it wrote. A stale failure signal for an old session therefore
     * cannot override a newer reconnect, a disconnect, or a session rotation that happened meanwhile.
     */
    boolean markNotConnectedIfSessionMatches(String uid, String provider, EncryptedValue expected, String status,
            String reason, Instant now);

    /**
     * Atomic {@link #saveConnected} for an authorization issued at {@code authorizationIssuedAt}: writes only if no
     * connect or disconnect happened after that instant. A slow completion of an older attempt can therefore neither
     * undo a later disconnect nor replace a newer reconnect. Returns whether it wrote.
     */
    boolean saveConnectedIfNotSuperseded(ProviderConnectionDocument connection, Instant authorizationIssuedAt);

    /** Sets a non-connected status and deletes the stored refresh token and sealed session. */
    void markNotConnected(String uid, String provider, String status, String reason, Instant now);

    void updateMetricState(String uid, String provider, String metricKey, MetricSyncState state, Instant now);

    void clearMetricStates(String uid, String provider, Instant now);

    void updateSyncSummary(
            String uid,
            String provider,
            Instant lastSyncAt,
            String lastSyncResult,
            List<PairedWearable> pairedWearables,
            Instant now);

    void updateDataDeletion(String uid, String provider, DataDeletionState state, Instant now);

    // ---- fenced server-owned sync lease (Medtronic). Google Health uses acquireLease/releaseLease below. -------

    /**
     * Atomically, in one transaction: checks the connection is {@code CONNECTED} with a session, that no other owner
     * holds an unexpired lease, and that the previous attempt started at least {@code minAttemptGap} ago; then issues
     * a lease with a strictly increasing fencing token and records {@code now} as the attempt time.
     */
    ProviderSyncLease.Attempt acquireSyncLease(String uid, String provider, String owner, Instant now,
            Instant expiresAt, Duration minAttemptGap);

    /** Extends the lease only if {@code owner} still holds token {@code token} and it has not expired at {@code now}. */
    boolean renewSyncLease(String uid, String provider, String owner, long token, Instant now, Instant expiresAt);

    /**
     * Records a finished sync and releases the lease in one transaction, only if {@code owner}/{@code token} still
     * hold it. Returns {@code false} (writing nothing) for a stale worker whose lease expired and was re-issued, or
     * whose lease was removed by a disconnect or reauth.
     */
    boolean completeSync(String uid, String provider, String owner, long token, ProviderSyncLease.Completion completion);

    /** Releases the lease without recording an outcome, only if {@code owner}/{@code token} still hold it. */
    void releaseSyncLease(String uid, String provider, String owner, long token);

    /** Makes a (re)connected user due at {@code at} and resets backoff. */
    void scheduleSync(String uid, String provider, Instant at, Instant now);

    /**
     * Uids of {@code CONNECTED} connections of {@code provider} due at {@code now} ({@code nextSyncAt <= now}), oldest
     * due first, at most {@code limit}. Requires the composite index {@code provider, status, nextSyncAt}.
     */
    java.util.List<String> findDueSyncs(String provider, Instant now, int limit);

    /** Acquires the per-user sync lease unless another owner holds an unexpired lease. */
    boolean acquireLease(String uid, String provider, String owner, Instant now, Instant expiresAt);

    /**
     * Extends the lease to {@code expiresAt} only if {@code owner} still holds it. Returns {@code false} (writing
     * nothing) when another owner, such as a data deletion, took it over or it was released (GH-3).
     */
    boolean renewLease(String uid, String provider, String owner, Instant expiresAt);

    void releaseLease(String uid, String provider, String owner);
}
