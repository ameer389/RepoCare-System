package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthAlertDocument;
import java.time.Instant;
import java.util.Set;

public interface HealthAlertWriteRepository {

    boolean createIfAbsent(HealthAlertDocument document);

    void markRead(String firestoreDocumentId, Instant readAt, Instant updatedAt);

    void dismiss(String firestoreDocumentId, Instant dismissedAt, Instant updatedAt);

    void deleteByUidAndSourceExceptReasonCodes(
            String uid,
            String sourceType,
            String sourceId,
            Set<String> retainedReasonCodes
    );
}
