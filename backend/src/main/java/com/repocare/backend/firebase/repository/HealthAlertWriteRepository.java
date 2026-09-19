package com.repocare.backend.firebase.repository;

import java.time.Instant;

public interface HealthAlertWriteRepository {

    void markRead(String firestoreDocumentId, Instant readAt, Instant updatedAt);

    void dismiss(String firestoreDocumentId, Instant dismissedAt, Instant updatedAt);
}
