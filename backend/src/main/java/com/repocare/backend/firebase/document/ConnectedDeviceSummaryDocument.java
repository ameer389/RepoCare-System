package com.repocare.backend.firebase.document;

import java.time.Instant;

public record ConnectedDeviceSummaryDocument(
        String deviceId,
        String deviceName,
        Instant lastSyncAt,
        String status
) {
}
