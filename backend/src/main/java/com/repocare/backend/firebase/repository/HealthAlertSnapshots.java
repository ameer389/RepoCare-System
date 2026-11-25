package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.firestore.DocumentSnapshot;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import java.util.Map;

/** Maps {@code healthAlerts} snapshots; shared by the read path and the transactional status update. */
final class HealthAlertSnapshots {

    private HealthAlertSnapshots() {
    }

    static HealthAlertDocument toDocument(DocumentSnapshot snapshot) {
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

    /** Owned by uid and a valid v1 alert (legacy records without reasonCode are never exposed). Checked before mapping. */
    static boolean isOwnedValidAlert(String uid, DocumentSnapshot snapshot) {
        if (snapshot == null || !snapshot.exists() || !uid.equals(toStringValue(snapshot.get("uid")))) {
            return false;
        }
        String reasonCode = toStringValue(snapshot.get("reasonCode"));
        return reasonCode != null && !reasonCode.isBlank();
    }

    private static String firstPresent(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
