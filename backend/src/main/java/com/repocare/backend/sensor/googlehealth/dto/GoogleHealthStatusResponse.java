package com.repocare.backend.sensor.googlehealth.dto;

import java.time.Instant;
import java.util.List;

/**
 * Google Health connection state for the Devices screen. Contains no tokens or provider account identifiers.
 *
 * @param status {@code NOT_CONNECTED}, {@code CONNECTED}, {@code NEEDS_REAUTH}, or {@code DISCONNECTED}
 */
public record GoogleHealthStatusResponse(
        String status,
        String statusReason,
        Instant connectedAt,
        Instant lastSyncAt,
        String lastSyncResult,
        List<String> grantedScopes,
        List<PairedWearableResponse> pairedWearables,
        List<MetricStatusResponse> metrics,
        DataDeletionResponse dataDeletion
) {

    public record PairedWearableResponse(
            String displayName,
            String deviceType,
            Integer batteryLevel,
            Instant lastSyncTime
    ) {
    }

    /**
     * @param availability {@code UNKNOWN}, {@code HAS_DATA}, {@code NO_DATA}, {@code NOT_GRANTED}, {@code UNSUPPORTED},
     *                     or {@code ERROR}
     */
    public record MetricStatusResponse(
            String metric,
            String availability,
            Instant syncedThrough,
            Instant lastSuccessAt
    ) {
    }

    /**
     * @param status {@code NONE}, {@code RUNNING}, {@code DONE}, or {@code FAILED}
     */
    public record DataDeletionResponse(
            String status,
            Instant requestedAt,
            Instant completedAt,
            Long deletedDocuments
    ) {
    }
}
