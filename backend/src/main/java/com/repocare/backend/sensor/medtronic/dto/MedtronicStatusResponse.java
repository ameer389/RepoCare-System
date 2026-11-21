package com.repocare.backend.sensor.medtronic.dto;

import java.time.Instant;

/**
 * Medtronic connection state for the Devices screen. Contains no tokens, no CareLink username and no account
 * identifiers.
 *
 * @param status {@code NOT_CONNECTED}, {@code CONNECTED}, {@code NEEDS_REAUTH}, or {@code DISCONNECTED}
 */
public record MedtronicStatusResponse(
        String status,
        String statusReason,
        Instant connectedAt,
        Instant disconnectedAt,
        Instant lastSyncAt,
        String lastSyncResult
) {
}
