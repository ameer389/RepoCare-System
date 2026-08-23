package com.repocare.backend.firebase.document;

import java.time.Instant;

public record DeviceDocument(
        String firestoreDocumentId,
        String uid,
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
