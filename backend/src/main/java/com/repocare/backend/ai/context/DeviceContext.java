package com.repocare.backend.ai.context;

import java.time.Instant;

public record DeviceContext(
        String deviceId,
        String deviceName,
        String deviceType,
        String connectionSource,
        String status,
        Integer batteryLevel,
        Instant lastSyncAt
) {
}
