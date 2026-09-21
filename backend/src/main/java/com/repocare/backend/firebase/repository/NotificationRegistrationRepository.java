package com.repocare.backend.firebase.repository;

import java.time.Instant;
import java.util.List;

public interface NotificationRegistrationRepository {

    void upsert(String uid, String installationId, String fcmToken, String platform, Instant now);

    void delete(String uid, String installationId);

    List<NotificationRegistration> findByUid(String uid);

    void deleteIfTokenMatches(String uid, String installationId, String failedToken);
}
