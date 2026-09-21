package com.repocare.backend.notification.dto;

public record RegisterNotificationRequest(String installationId, String fcmToken, String platform) {

    @Override
    public String toString() {
        return "RegisterNotificationRequest[installationId=" + installationId
                + ", fcmToken=<redacted>, platform=" + platform + "]";
    }
}
