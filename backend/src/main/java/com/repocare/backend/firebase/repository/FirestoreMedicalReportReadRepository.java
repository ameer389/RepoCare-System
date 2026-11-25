package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toDouble;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toLocalDate;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toMapList;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ReportExpectationType;
import com.repocare.backend.firebase.document.ValueComparator;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreMedicalReportReadRepository implements MedicalReportReadRepository {

    private static final String COLLECTION_NAME = "medicalReports";
    private static final String COMPLETED_STATUS = "COMPLETED";

    private final Firestore firestore;

    public FirestoreMedicalReportReadRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    /**
     * Every report field except {@code rawExtractedText} (up to the configured raw-text limit per report). No list
     * caller (Reports list, Health Summary, Trends, AI context) uses the raw text, so the list read never loads it.
     */
    static final String[] LIST_FIELDS = {
            "uid", "reportId", "reportName", "selectedReportType", "reportType", "detectedReportTypes", "status",
            "reportDate", "uploadedAt", "processedAt", "fileName", "storagePath", "extractionSource", "ocrProvider",
            "ocrProviderVersion", "processingAttempt", "processingStartedAt", "extractionVersion", "biomarkers",
            "createdAt", "updatedAt"};

    @Override
    public List<MedicalReportDocument> findByUidOrderByUploadedAtDesc(String uid) {
        try {
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .select(LIST_FIELDS)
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

    /**
     * Reads the report by its document ID (reports are created with document ID = reportId). Only when that does not
     * yield an owned visible report, one UID-scoped equality query on the reportId field covers documents whose ID
     * differs from their reportId. Equality-only filters are served by the automatic single-field indexes (no
     * composite index). The owner is checked before a document is mapped, so another user's document is never parsed
     * or returned.
     */
    @Override
    public Optional<MedicalReportDocument> findByUidAndReportId(String uid, String reportId) {
        if (uid == null || uid.isBlank() || reportId == null || reportId.isBlank()) {
            return Optional.empty();
        }
        try {
            if (FirestoreDocumentIds.isDirectDocumentId(reportId)) {
                DocumentSnapshot snapshot = firestore.collection(COLLECTION_NAME).document(reportId).get().get();
                Optional<MedicalReportDocument> direct = ownedVisible(uid, reportId, snapshot);
                if (direct.isPresent()) {
                    return direct;
                }
            }
            return findByReportIdField(uid, reportId);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading medical report.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read medical report.", exception);
        }
    }

    /** One batched document read for the direct IDs, then the same reportId-field fallback for any ID not found. */
    @Override
    public List<MedicalReportDocument> findByUidAndReportIds(String uid, Collection<String> reportIds) {
        if (uid == null || uid.isBlank() || reportIds == null) {
            return List.of();
        }
        List<String> ids = reportIds.stream()
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        try {
            Map<String, MedicalReportDocument> found = new LinkedHashMap<>();
            DocumentReference[] references = ids.stream()
                    .filter(FirestoreDocumentIds::isDirectDocumentId)
                    .map(id -> firestore.collection(COLLECTION_NAME).document(id))
                    .toArray(DocumentReference[]::new);
            if (references.length > 0) {
                for (DocumentSnapshot snapshot : firestore.getAll(references).get()) {
                    if (snapshot != null) {
                        ownedVisible(uid, snapshot.getId(), snapshot)
                                .ifPresent(report -> found.putIfAbsent(report.reportId(), report));
                    }
                }
            }
            for (String id : ids) {
                if (!found.containsKey(id)) {
                    findByReportIdField(uid, id).ifPresent(report -> found.put(id, report));
                }
            }
            return List.copyOf(found.values());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading medical reports.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read medical reports.", exception);
        }
    }

    /** Equality-only query (uid, status) with limit 1: no composite index, at most one document read. */
    @Override
    public boolean existsCompletedByUid(String uid) {
        if (uid == null || uid.isBlank()) {
            return false;
        }
        try {
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .whereEqualTo("status", COMPLETED_STATUS)
                    .limit(1)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .anyMatch(snapshot -> uid.equals(toStringValue(snapshot.get("uid")))
                            && COMPLETED_STATUS.equals(toStringValue(snapshot.get("status"))));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading medical reports.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read medical reports.", exception);
        }
    }

    private Optional<MedicalReportDocument> findByReportIdField(String uid, String reportId)
            throws InterruptedException, ExecutionException {
        return firestore.collection(COLLECTION_NAME)
                .whereEqualTo("uid", uid)
                .whereEqualTo("reportId", reportId)
                .limit(1)
                .get()
                .get()
                .getDocuments()
                .stream()
                .map(snapshot -> ownedVisible(uid, reportId, snapshot))
                .flatMap(Optional::stream)
                .findFirst();
    }

    /** The mapped report when the snapshot exists, belongs to uid, has an API-visible status and is that reportId. */
    private Optional<MedicalReportDocument> ownedVisible(String uid, String reportId, DocumentSnapshot snapshot) {
        if (snapshot == null || !snapshot.exists() || !uid.equals(toStringValue(snapshot.get("uid")))) {
            return Optional.empty();
        }
        MedicalReportDocument report = toDocument(snapshot);
        return uid.equals(report.uid()) && isApiVisibleStatus(report.status()) && reportId.equals(report.reportId())
                ? Optional.of(report) : Optional.empty();
    }

    @Override
    public Optional<MedicalReportDocument> findByFirestoreDocumentId(String firestoreDocumentId) {
        try {
            DocumentSnapshot snapshot = firestore.collection(COLLECTION_NAME)
                    .document(firestoreDocumentId)
                    .get()
                    .get();
            if (!snapshot.exists()) {
                return Optional.empty();
            }
            return Optional.of(toDocument(snapshot));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading medical report.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read medical report.", exception);
        }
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
                toSelectedReportType(data),
                toDetectedReportTypes(data.get("detectedReportTypes")),
                toStringValue(data.get("status")),
                toLocalDate(data.get("reportDate")),
                toInstant(data.get("uploadedAt")),
                toInstant(data.get("processedAt")),
                toStringValue(data.get("fileName")),
                toStringValue(data.get("storagePath")),
                toStringValue(data.get("rawExtractedText")),
                toStringValue(data.get("extractionSource")),
                toStringValue(data.get("ocrProvider")),
                toStringValue(data.get("ocrProviderVersion")),
                FirestoreDocumentMapper.toInteger(data.get("processingAttempt")),
                toInstant(data.get("processingStartedAt")),
                toStringValue(data.get("extractionVersion")),
                toBiomarkers(data.get("biomarkers")),
                toInstant(data.get("createdAt")),
                toInstant(data.get("updatedAt")));
    }

    private ReportExpectationType toSelectedReportType(Map<String, Object> data) {
        return ReportExpectationType.fromFirestoreValue(data.get("selectedReportType"))
                .or(() -> ReportExpectationType.fromFirestoreValue(data.get("reportType")))
                .orElse(null);
    }

    private List<DetectedReportType> toDetectedReportTypes(Object value) {
        if (value instanceof List<?> values) {
            return values.stream()
                    .map(DetectedReportType::fromFirestoreValue)
                    .flatMap(Optional::stream)
                    .toList();
        }
        return List.of();
    }

    private List<BiomarkerDocument> toBiomarkers(Object value) {
        return toMapList(value).stream()
                .map(this::toBiomarker)
                .sorted(Comparator.comparing(BiomarkerDocument::order, Comparator.nullsLast(Integer::compareTo)))
                .toList();
    }

    private BiomarkerDocument toBiomarker(Map<String, Object> data) {
        return new BiomarkerDocument(
                toStringValue(data.get("code")),
                toStringValue(data.get("displayName")),
                DetectedReportType.fromFirestoreValue(data.get("panelType")).orElse(null),
                toDouble(data.get("value")),
                ValueComparator.fromFirestoreValue(data.get("valueComparator")).orElse(null),
                toStringValue(data.get("unit")),
                toDouble(data.get("referenceMin")),
                toDouble(data.get("referenceMax")),
                ReferenceRule.fromFirestoreValue(data.get("referenceRule")).orElse(null),
                ReferenceSource.fromFirestoreValue(data.get("referenceSource")).orElse(null),
                toStringValue(data.get("referenceRangeRaw")),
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
