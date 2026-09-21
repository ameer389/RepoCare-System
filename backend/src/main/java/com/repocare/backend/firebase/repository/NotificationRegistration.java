package com.repocare.backend.firebase.repository;

import java.time.Instant;

/** Internal delivery metadata; never serialize this record into a public response. */
public record NotificationRegistration(
        String installationId,
        String fcmToken,
        String platform,
        Instant createdAt,
        Instant updatedAt
) {

    @Override
    public String toString() {
        return "NotificationRegistration[installationId=" + installationId
                + ", fcmToken=<redacted>, platform=" + platform
                + ", createdAt=" + createdAt + ", updatedAt=" + updatedAt + "]";
    }
}
