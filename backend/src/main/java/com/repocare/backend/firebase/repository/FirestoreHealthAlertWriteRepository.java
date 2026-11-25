package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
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
import java.util.function.Function;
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
    public AlertStatusUpdate updateStatus(
            String firestoreDocumentId,
            String uid,
            Function<HealthAlertDocument, AlertStatusUpdate> transition
    ) {
        if (uid == null || uid.isBlank() || !FirestoreDocumentIds.isDirectDocumentId(firestoreDocumentId)) {
            return AlertStatusUpdate.notFound();
        }
        try {
            return firestore.runTransaction(transaction -> {
                DocumentReference reference = firestore.collection(COLLECTION_NAME).document(firestoreDocumentId);
                DocumentSnapshot snapshot = transaction.get(reference).get();
                if (!HealthAlertSnapshots.isOwnedValidAlert(uid, snapshot)) {
                    return AlertStatusUpdate.notFound();
                }
                AlertStatusUpdate update = transition.apply(HealthAlertSnapshots.toDocument(snapshot));
                if (update.result() == AlertStatusUpdate.Result.UPDATED) {
                    HealthAlertDocument updated = update.alert();
                    Map<String, Object> changes = new LinkedHashMap<>();
                    changes.put("status", updated.status());
                    changes.put("readAt", toTimestamp(updated.readAt()));
                    changes.put("dismissedAt", toTimestamp(updated.dismissedAt()));
                    changes.put("updatedAt", toTimestamp(updated.updatedAt()));
                    transaction.update(reference, changes);
                }
                return update;
            }).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while updating health alert.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to update health alert.", exception);
        }
    }

    @Override
    public void deleteByUidAndSourceExceptReasonCodes(
            String uid,
            String sourceType,
            String sourceId,
            Set<String> retainedReasonCodes
    ) {
        try {
            // Equality filters only (automatic single-field indexes, no composite index): reads only this source's
            // alerts, not all of the user's alerts. The fields are re-checked before deleting.
            for (QueryDocumentSnapshot snapshot : firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .whereEqualTo("sourceType", sourceType)
                    .whereEqualTo("sourceId", sourceId)
                    .get()
                    .get()
                    .getDocuments()) {
                Map<String, Object> data = snapshot.getData();
                Object reasonCode = data == null ? null : data.get("reasonCode");
                if (data != null
                        && uid.equals(data.get("uid"))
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

    private Timestamp toTimestamp(Instant instant) {
        if (instant == null) {
            return null;
        }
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
