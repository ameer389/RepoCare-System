package com.repocare.backend.firebase.document;

import java.time.Instant;

public record SensorReadingDocument(
        String firestoreDocumentId,
        String uid,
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
