package com.repocare.backend.sensor.dto;

import java.time.Instant;

public record SensorReadingResponse(
        String readingId,
        String deviceId,
        String deviceName,
        String readingType,
        Double value,
        String unit,
        String quality,
        String source,
        Instant recordedAt,
        Instant receivedAt,
        String syncBatchId
) {
}
