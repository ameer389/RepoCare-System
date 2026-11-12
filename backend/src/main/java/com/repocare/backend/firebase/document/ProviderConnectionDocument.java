package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Backend-only connection between a RepoCare user and an external health-data provider (for example Google Health).
 * Document ID: {@code {uid}_{provider}}.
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
        Instant updatedAt
) {

    public static final String STATUS_CONNECTED = "CONNECTED";
    public static final String STATUS_NEEDS_REAUTH = "NEEDS_REAUTH";
    public static final String STATUS_DISCONNECTED = "DISCONNECTED";

    public ProviderConnectionDocument {
        grantedScopes = grantedScopes == null ? List.of() : List.copyOf(grantedScopes);
        pairedWearables = pairedWearables == null ? List.of() : List.copyOf(pairedWearables);
        metrics = metrics == null ? Map.of() : Map.copyOf(metrics);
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
     */
    public record MetricSyncState(
            String availability,
            String sourceFamily,
            Instant syncedThrough,
            Instant lastAttemptAt,
            Instant lastSuccessAt,
            String lastError,
            Long lastPointCount
    ) {
    }

    public record DataDeletionState(
            String status,
            Instant requestedAt,
            Instant completedAt,
            Long deletedDocuments
    ) {
    }
}
