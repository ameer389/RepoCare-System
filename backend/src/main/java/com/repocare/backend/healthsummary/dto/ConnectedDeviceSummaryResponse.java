package com.repocare.backend.healthsummary.dto;

import java.time.Instant;

public record ConnectedDeviceSummaryResponse(
        String deviceId,
        String deviceName,
        Instant lastSyncAt,
        String status
) {
}
