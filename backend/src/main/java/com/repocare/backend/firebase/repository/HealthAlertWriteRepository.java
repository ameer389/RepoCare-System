package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthAlertDocument;
import java.util.Set;
import java.util.function.Function;

public interface HealthAlertWriteRepository {

    boolean createIfAbsent(HealthAlertDocument document);

    /**
     * Reads the alert inside a Firestore transaction, applies {@code transition} to it and, when the result is
     * {@code UPDATED}, writes only {@code status}, {@code readAt}, {@code dismissedAt} and {@code updatedAt} in the same
     * transaction. A missing alert, another user's alert or a legacy alert without {@code reasonCode} is
     * {@code NOT_FOUND}. {@code transition} must be side-effect free: Firestore may run it more than once.
     */
    AlertStatusUpdate updateStatus(
            String firestoreDocumentId,
            String uid,
            Function<HealthAlertDocument, AlertStatusUpdate> transition
    );

    void deleteByUidAndSourceExceptReasonCodes(
            String uid,
            String sourceType,
            String sourceId,
            Set<String> retainedReasonCodes
    );
}
