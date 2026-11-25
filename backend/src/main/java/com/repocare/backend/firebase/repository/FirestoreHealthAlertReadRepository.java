package com.repocare.backend.firebase.repository;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import java.util.Comparator;
import java.util.List;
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

    /**
     * Reads the alert by its document ID (generated alerts use document ID = alertId). Only when that does not yield an
     * owned valid alert, one UID-scoped equality query on the alertId field covers documents whose ID differs. The owner
     * is checked before a document is mapped, so another user's alert is never parsed or returned.
     */
    @Override
    public Optional<HealthAlertDocument> findByUidAndAlertId(String uid, String alertId) {
        if (uid == null || uid.isBlank() || alertId == null || alertId.isBlank()) {
            return Optional.empty();
        }
        try {
            if (FirestoreDocumentIds.isDirectDocumentId(alertId)) {
                DocumentSnapshot snapshot = firestore.collection(COLLECTION_NAME).document(alertId).get().get();
                Optional<HealthAlertDocument> direct = ownedValid(uid, alertId, snapshot);
                if (direct.isPresent()) {
                    return direct;
                }
            }
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .whereEqualTo("alertId", alertId)
                    .limit(1)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(snapshot -> ownedValid(uid, alertId, snapshot))
                    .flatMap(Optional::stream)
                    .findFirst();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading health alert.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read health alert.", exception);
        }
    }

    private Optional<HealthAlertDocument> ownedValid(String uid, String alertId, DocumentSnapshot snapshot) {
        if (!HealthAlertSnapshots.isOwnedValidAlert(uid, snapshot)) {
            return Optional.empty();
        }
        HealthAlertDocument alert = HealthAlertSnapshots.toDocument(snapshot);
        return alertId.equals(alert.alertId()) ? Optional.of(alert) : Optional.empty();
    }

    private HealthAlertDocument toDocument(DocumentSnapshot snapshot) {
        return HealthAlertSnapshots.toDocument(snapshot);
    }

    private boolean hasRequiredReasonCode(HealthAlertDocument alert) {
        return alert.reasonCode() != null && !alert.reasonCode().isBlank();
    }
}
