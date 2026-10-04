package com.repocare.backend.ai.context;

import java.time.Instant;

public record DeviceSummaryContext(
        String deviceId,
        String deviceName,
        Instant lastSyncAt,
        String status
) {
}
