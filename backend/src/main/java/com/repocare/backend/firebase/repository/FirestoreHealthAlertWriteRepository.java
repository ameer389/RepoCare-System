package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
    public boolean createIfAbsent(HealthAlertDocument document) {
        try {
            return firestore.runTransaction(transaction -> {
                DocumentReference reference = firestore.collection(COLLECTION_NAME)
                        .document(document.firestoreDocumentId());
                if (transaction.get(reference).get().exists()) {
                    return false;
                }
                transaction.set(reference, toFirestoreData(document));
                return true;
            }).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while creating health alert.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to create health alert.", exception);
        }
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

    @Override
    public void deleteByUidAndSourceExceptReasonCodes(
            String uid,
            String sourceType,
            String sourceId,
            Set<String> retainedReasonCodes
    ) {
        try {
            for (QueryDocumentSnapshot snapshot : firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .get()
                    .get()
                    .getDocuments()) {
                Map<String, Object> data = snapshot.getData();
                Object reasonCode = data == null ? null : data.get("reasonCode");
                if (data != null
                        && sourceType.equals(data.get("sourceType"))
                        && Objects.equals(sourceId, data.get("sourceId"))
                        && (reasonCode == null || !retainedReasonCodes.contains(reasonCode))) {
                    snapshot.getReference().delete().get();
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while deleting health alerts.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to delete health alerts.", exception);
        }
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

    private Map<String, Object> toFirestoreData(HealthAlertDocument document) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", document.uid());
        data.put("alertId", document.alertId());
        data.put("reasonCode", document.reasonCode());
        data.put("title", document.title());
        data.put("message", document.message());
        data.put("severity", document.severity());
        data.put("sourceType", document.sourceType());
        data.put("sourceId", document.sourceId());
        data.put("status", document.status());
        data.put("createdAt", toTimestamp(document.createdAt()));
        data.put("readAt", null);
        data.put("dismissedAt", null);
        data.put("updatedAt", toTimestamp(document.updatedAt()));
        return data;
    }
}
