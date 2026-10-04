package com.repocare.backend.ai.context;

import java.time.Instant;

public record SensorReadingContext(
        String readingType,
        Double value,
        String unit,
        String quality,
        String deviceName,
        Instant recordedAt
) {
}
