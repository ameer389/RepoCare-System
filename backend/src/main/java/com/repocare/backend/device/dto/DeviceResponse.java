package com.repocare.backend.device.dto;

import java.time.Instant;

public record DeviceResponse(
        String deviceId,
        String deviceName,
        String deviceType,
        String connectionSource,
        String gatewayId,
        String status,
        Integer batteryLevel,
        Instant lastSyncAt,
        Instant createdAt,
        Instant updatedAt
) {
}
