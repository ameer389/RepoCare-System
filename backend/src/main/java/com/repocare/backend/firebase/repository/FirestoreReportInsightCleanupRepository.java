package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

/**
 * Removes legacy {@code reportInsights} documents when a medical report is deleted. Report Insights V1 neither
 * writes nor reads this collection (insights are computed on read).
 */
@Repository
public class FirestoreReportInsightCleanupRepository implements ReportInsightCleanupRepository {

    private static final String COLLECTION_NAME = "reportInsights";

    private final Firestore firestore;

    public FirestoreReportInsightCleanupRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void deleteByUidAndReportId(String uid, String reportId) {
        try {
            for (DocumentSnapshot document : firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .get()
                    .get()
                    .getDocuments()) {
                Map<String, Object> data = document.getData();
                if (data != null && reportId.equals(toStringValue(data.get("reportId")))) {
                    document.getReference().delete().get();
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while deleting report insight.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to delete report insight.", exception);
        }
    }
}
