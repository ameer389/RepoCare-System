package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toDouble;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toLocalDate;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toMapList;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreMedicalReportReadRepository implements MedicalReportReadRepository {

    private static final String COLLECTION_NAME = "medicalReports";

    private final Firestore firestore;

    public FirestoreMedicalReportReadRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public List<MedicalReportDocument> findByUidOrderByUploadedAtDesc(String uid) {
        try {
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(this::toDocument)
                    .filter(report -> isApiVisibleStatus(report.status()))
                    .sorted(Comparator.comparing(
                            MedicalReportDocument::uploadedAt,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading medical reports.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read medical reports.", exception);
        }
    }

    @Override
    public Optional<MedicalReportDocument> findByUidAndReportId(String uid, String reportId) {
        return findByUidOrderByUploadedAtDesc(uid).stream()
                .filter(report -> reportId.equals(report.reportId()))
                .findFirst();
    }

    private MedicalReportDocument toDocument(DocumentSnapshot snapshot) {
        Map<String, Object> data = snapshot.getData();
        if (data == null) {
            throw new FirestorePersistenceException("Medical report document data is empty.");
        }
        String reportId = firstPresent(toStringValue(data.get("reportId")), snapshot.getId());
        return new MedicalReportDocument(
                snapshot.getId(),
                toStringValue(data.get("uid")),
                reportId,
                toStringValue(data.get("reportName")),
                toStringValue(data.get("reportType")),
                toStringValue(data.get("status")),
                toLocalDate(data.get("reportDate")),
                toInstant(data.get("uploadedAt")),
                toInstant(data.get("processedAt")),
                toBiomarkers(data.get("biomarkers")));
    }

    private List<BiomarkerDocument> toBiomarkers(Object value) {
        return toMapList(value).stream()
                .map(this::toBiomarker)
                .sorted(Comparator.comparing(BiomarkerDocument::order, Comparator.nullsLast(Integer::compareTo)))
                .toList();
    }

    private BiomarkerDocument toBiomarker(Map<String, Object> data) {
        return new BiomarkerDocument(
                toStringValue(data.get("displayName")),
                toStringValue(data.get("code")),
                toDouble(data.get("value")),
                toStringValue(data.get("unit")),
                toDouble(data.get("referenceMin")),
                toDouble(data.get("referenceMax")),
                toStringValue(data.get("flag")),
                FirestoreDocumentMapper.toInteger(data.get("order")));
    }

    private boolean isApiVisibleStatus(String status) {
        return "PROCESSING".equals(status)
                || "COMPLETED".equals(status)
                || "FAILED".equals(status)
                || "UNSUPPORTED".equals(status);
    }

    private String firstPresent(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
