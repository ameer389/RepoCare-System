package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreHealthAlertReadRepository implements HealthAlertReadRepository {

    private static final String COLLECTION_NAME = "healthAlerts";

    private final Firestore firestore;

    public FirestoreHealthAlertReadRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public List<HealthAlertDocument> findByUid(String uid) {
        try {
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(this::toDocument)
                    .filter(this::hasRequiredReasonCode)
                    .sorted(Comparator.comparing(
                            HealthAlertDocument::createdAt,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading health alerts.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read health alerts.", exception);
        }
    }

    @Override
    public Optional<HealthAlertDocument> findByUidAndAlertId(String uid, String alertId) {
        return findByUid(uid).stream()
                .filter(alert -> alertId.equals(alert.alertId()))
                .findFirst();
    }

    private HealthAlertDocument toDocument(DocumentSnapshot snapshot) {
        Map<String, Object> data = snapshot.getData();
        if (data == null) {
            throw new FirestorePersistenceException("Health alert document data is empty.");
        }
        String alertId = firstPresent(toStringValue(data.get("alertId")), snapshot.getId());
        return new HealthAlertDocument(
                snapshot.getId(),
                toStringValue(data.get("uid")),
                alertId,
                toStringValue(data.get("reasonCode")),
                toStringValue(data.get("title")),
                toStringValue(data.get("message")),
                toStringValue(data.get("severity")),
                toStringValue(data.get("sourceType")),
                toStringValue(data.get("sourceId")),
                toStringValue(data.get("status")),
                toInstant(data.get("createdAt")),
                toInstant(data.get("readAt")),
                toInstant(data.get("dismissedAt")),
                toInstant(data.get("updatedAt")));
    }

    private boolean hasRequiredReasonCode(HealthAlertDocument alert) {
        return alert.reasonCode() != null && !alert.reasonCode().isBlank();
    }

    private String firstPresent(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
