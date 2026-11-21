package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.DataDeletionState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.PairedWearable;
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

    /** Acquires the per-user sync lease unless another owner holds an unexpired lease. */
    boolean acquireLease(String uid, String provider, String owner, Instant now, Instant expiresAt);

    void releaseLease(String uid, String provider, String owner);
}
