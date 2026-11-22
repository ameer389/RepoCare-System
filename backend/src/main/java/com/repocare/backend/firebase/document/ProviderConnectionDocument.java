package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Backend-only connection between a RepoCare user and an external health-data provider (for example Google Health).
 * Document ID: {@code {uid}_{provider}}.
 *
 * <p>{@code encryptedRefreshToken} holds a single OAuth refresh token (Google Health). {@code encryptedSession} holds
 * a provider's complete sealed session when one token is not enough to keep access (Medtronic CareLink: access and
 * refresh tokens, client id, token URL, plus the account username). A provider uses one or the other, never both.
 */
public record ProviderConnectionDocument(
        String uid,
        String provider,
        String status,
        String providerUserId,
        String legacyUserId,
        List<String> grantedScopes,
        EncryptedValue encryptedRefreshToken,
        List<PairedWearable> pairedWearables,
        Map<String, MetricSyncState> metrics,
        Instant lastSyncAt,
        String lastSyncResult,
        String statusReason,
        DataDeletionState dataDeletion,
        Instant connectedAt,
        Instant disconnectedAt,
        Instant createdAt,
        Instant updatedAt,
        EncryptedValue encryptedSession,
        SyncSchedule syncSchedule
) {

    public static final String STATUS_CONNECTED = "CONNECTED";
    public static final String STATUS_NEEDS_REAUTH = "NEEDS_REAUTH";
    public static final String STATUS_DISCONNECTED = "DISCONNECTED";

    public ProviderConnectionDocument {
        grantedScopes = grantedScopes == null ? List.of() : List.copyOf(grantedScopes);
        pairedWearables = pairedWearables == null ? List.of() : List.copyOf(pairedWearables);
        metrics = metrics == null ? Map.of() : Map.copyOf(metrics);
    }

    /** Session-based providers without server-side scheduling state (Medtronic before M4, and tests). */
    public ProviderConnectionDocument(
            String uid,
            String provider,
            String status,
            String providerUserId,
            String legacyUserId,
            List<String> grantedScopes,
            EncryptedValue encryptedRefreshToken,
            List<PairedWearable> pairedWearables,
            Map<String, MetricSyncState> metrics,
            Instant lastSyncAt,
            String lastSyncResult,
            String statusReason,
            DataDeletionState dataDeletion,
            Instant connectedAt,
            Instant disconnectedAt,
            Instant createdAt,
            Instant updatedAt,
            EncryptedValue encryptedSession
    ) {
        this(uid, provider, status, providerUserId, legacyUserId, grantedScopes, encryptedRefreshToken, pairedWearables,
                metrics, lastSyncAt, lastSyncResult, statusReason, dataDeletion, connectedAt, disconnectedAt, createdAt,
                updatedAt, encryptedSession, null);
    }

    /** Refresh-token providers (Google Health): no sealed session. */
    public ProviderConnectionDocument(
            String uid,
            String provider,
            String status,
            String providerUserId,
            String legacyUserId,
            List<String> grantedScopes,
            EncryptedValue encryptedRefreshToken,
            List<PairedWearable> pairedWearables,
            Map<String, MetricSyncState> metrics,
            Instant lastSyncAt,
            String lastSyncResult,
            String statusReason,
            DataDeletionState dataDeletion,
            Instant connectedAt,
            Instant disconnectedAt,
            Instant createdAt,
            Instant updatedAt
    ) {
        this(uid, provider, status, providerUserId, legacyUserId, grantedScopes, encryptedRefreshToken, pairedWearables,
                metrics, lastSyncAt, lastSyncResult, statusReason, dataDeletion, connectedAt, disconnectedAt, createdAt,
                updatedAt, null, null);
    }

    /**
     * Server-owned background sync state (Medtronic). Absent for providers without a scheduler (Google Health).
     *
     * @param nextSyncAt      when the scheduler should next sync this user; top-level {@code nextSyncAt} in Firestore
     * @param failureCount    consecutive failed attempts, driving exponential backoff; reset by success or reconnect
     * @param lastAttemptAt   when the last sync attempt (manual or scheduled) acquired the lease; drives the throttle
     * @param leaseOwner      current sync lease holder, or {@code null}
     * @param leaseExpiresAt  current lease expiry, or {@code null}
     * @param leaseToken      fencing token of the current lease; strictly increasing per connection
     */
    public record SyncSchedule(
            Instant nextSyncAt,
            long failureCount,
            Instant lastAttemptAt,
            String leaseOwner,
            Instant leaseExpiresAt,
            Long leaseToken
    ) {
    }

    public boolean isConnected() {
        return STATUS_CONNECTED.equals(status) && encryptedRefreshToken != null;
    }

    public record PairedWearable(
            String displayName,
            String deviceType,
            Integer batteryLevel,
            Instant lastSyncTime
    ) {
    }

    /**
     * Per-metric synchronization checkpoint and availability.
     *
     * @param syncedThrough     forward checkpoint: data before it has been fetched at least once
     * @param lastAttemptAt     last time the metric was worked on; least-recent first is the fair scheduling order
     * @param reconciledThrough data before it was fetched after it had settled (late uploads/corrections included);
     *                          always {@code <= syncedThrough}; {@code null} for states written before it existed
     */
    public record MetricSyncState(
            String availability,
            String sourceFamily,
            Instant syncedThrough,
            Instant lastAttemptAt,
            Instant lastSuccessAt,
            String lastError,
            Long lastPointCount,
            Instant reconciledThrough
    ) {

        public MetricSyncState(String availability, String sourceFamily, Instant syncedThrough, Instant lastAttemptAt,
                Instant lastSuccessAt, String lastError, Long lastPointCount) {
            this(availability, sourceFamily, syncedThrough, lastAttemptAt, lastSuccessAt, lastError, lastPointCount,
                    null);
        }
    }

    public record DataDeletionState(
            String status,
            Instant requestedAt,
            Instant completedAt,
            Long deletedDocuments
    ) {
    }
}
