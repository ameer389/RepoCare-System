package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toMapList;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.AbnormalFindingDocument;
import com.repocare.backend.firebase.document.ReportInsightDocument;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreReportInsightReadRepository implements ReportInsightReadRepository, ReportInsightCleanupRepository {

    private static final String COLLECTION_NAME = "reportInsights";

    private final Firestore firestore;

    public FirestoreReportInsightReadRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public Optional<ReportInsightDocument> findByUidAndReportId(String uid, String reportId) {
        try {
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(this::toDocument)
                    .filter(insight -> reportId.equals(insight.reportId()))
                    .findFirst();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading report insight.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read report insight.", exception);
        }
    }

    @Override
    public void deleteByUidAndReportId(String uid, String reportId) {
        try {
            for (DocumentSnapshot document : firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .get()
                    .get()
                    .getDocuments()) {
                ReportInsightDocument insight = toDocument(document);
                if (reportId.equals(insight.reportId())) {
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

    private ReportInsightDocument toDocument(DocumentSnapshot snapshot) {
        Map<String, Object> data = snapshot.getData();
        if (data == null) {
            throw new FirestorePersistenceException("Report insight document data is empty.");
        }
        String insightId = firstPresent(toStringValue(data.get("insightId")), snapshot.getId());
        return new ReportInsightDocument(
                snapshot.getId(),
                toStringValue(data.get("uid")),
                insightId,
                toStringValue(data.get("reportId")),
                toStringValue(data.get("summary")),
                toFindings(data.get("abnormalFindings")),
                toStringValue(data.get("recommendedFollowUp")),
                toStringValue(data.get("riskLevel")),
                toInstant(data.get("generatedAt")),
                toInstant(data.get("updatedAt")));
    }

    private List<AbnormalFindingDocument> toFindings(Object value) {
        return toMapList(value).stream()
                .map(data -> new AbnormalFindingDocument(
                        toStringValue(data.get("biomarkerCode")),
                        toStringValue(data.get("displayName")),
                        toStringValue(data.get("flag")),
                        toStringValue(data.get("message"))))
                .toList();
    }

    private String firstPresent(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
