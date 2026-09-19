package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreHealthAlertWriteRepository implements HealthAlertWriteRepository {

    private static final String COLLECTION_NAME = "healthAlerts";

    private final Firestore firestore;

    public FirestoreHealthAlertWriteRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void markRead(String firestoreDocumentId, Instant readAt, Instant updatedAt) {
        updateLifecycle(
                firestoreDocumentId,
                Map.of(
                        "status", "READ",
                        "readAt", toTimestamp(readAt),
                        "updatedAt", toTimestamp(updatedAt)));
    }

    @Override
    public void dismiss(String firestoreDocumentId, Instant dismissedAt, Instant updatedAt) {
        updateLifecycle(
                firestoreDocumentId,
                Map.of(
                        "status", "DISMISSED",
                        "dismissedAt", toTimestamp(dismissedAt),
                        "updatedAt", toTimestamp(updatedAt)));
    }

    private void updateLifecycle(String firestoreDocumentId, Map<String, Object> updates) {
        try {
            firestore.collection(COLLECTION_NAME)
                    .document(firestoreDocumentId)
                    .update(updates)
                    .get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while updating health alert.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to update health alert.", exception);
        }
    }

    private Timestamp toTimestamp(Instant instant) {
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }
}
