package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreMedicalReportWriteRepository implements MedicalReportWriteRepository {

    private static final String COLLECTION_NAME = "medicalReports";

    private final Firestore firestore;

    public FirestoreMedicalReportWriteRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void create(MedicalReportDocument document) {
        try {
            firestore.collection(COLLECTION_NAME)
                    .document(document.firestoreDocumentId())
                    .set(toFirestoreData(document))
                    .get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while creating medical report document.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to create medical report document.", exception);
        }
    }

    @Override
    public void markOriginalStoredAndStartProcessing(
            String firestoreDocumentId,
            String storagePath,
            String fileName,
            int processingAttempt,
            Instant processingStartedAt
    ) {
        try {
            firestore.collection(COLLECTION_NAME)
                    .document(firestoreDocumentId)
                    .update(Map.of(
                            "storagePath", storagePath,
                            "fileName", fileName,
                            "status", "PROCESSING",
                            "processingAttempt", processingAttempt,
                            "processingStartedAt", toTimestamp(processingStartedAt),
                            "updatedAt", toTimestamp(processingStartedAt)))
                    .get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while updating medical report document.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to update medical report document.", exception);
        }
    }

    @Override
    public ProcessingAttemptTransition retryFailedReport(
            String firestoreDocumentId,
            String uid,
            Instant processingStartedAt
    ) {
        try {
            return firestore.runTransaction(transaction -> {
                DocumentReference reference = firestore.collection(COLLECTION_NAME).document(firestoreDocumentId);
                DocumentSnapshot snapshot = transaction.get(reference).get();
                if (!snapshot.exists()) {
                    return new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.NOT_FOUND, null);
                }
                Map<String, Object> data = snapshot.getData();
                if (data == null || !uid.equals(FirestoreDocumentMapper.toStringValue(data.get("uid")))) {
                    return new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.NOT_FOUND, null);
                }
                if (!"FAILED".equals(FirestoreDocumentMapper.toStringValue(data.get("status")))) {
                    return new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.INVALID_STATE, null);
                }
                Integer currentAttempt = FirestoreDocumentMapper.toInteger(data.get("processingAttempt"));
                int nextAttempt = currentAttempt == null ? 1 : currentAttempt + 1;
                transaction.update(reference, Map.of(
                        "status", "PROCESSING",
                        "processingAttempt", nextAttempt,
                        "processingStartedAt", toTimestamp(processingStartedAt),
                        "updatedAt", toTimestamp(processingStartedAt)));
                return new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.STARTED, nextAttempt);
            }).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while retrying medical report processing.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to retry medical report processing.", exception);
        }
    }

    @Override
    public boolean isCurrentProcessingAttempt(String firestoreDocumentId, int processingAttempt) {
        try {
            DocumentSnapshot snapshot = firestore.collection(COLLECTION_NAME)
                    .document(firestoreDocumentId)
                    .get()
                    .get();
            if (!snapshot.exists()) {
                return false;
            }
            Map<String, Object> data = snapshot.getData();
            if (data == null) {
                return false;
            }
            return "PROCESSING".equals(FirestoreDocumentMapper.toStringValue(data.get("status")))
                    && Integer.valueOf(processingAttempt).equals(FirestoreDocumentMapper.toInteger(data.get("processingAttempt")));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while checking medical report processing attempt.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to check medical report processing attempt.", exception);
        }
    }

    @Override
    public boolean markFailedIfCurrentAttempt(String firestoreDocumentId, int processingAttempt, Instant updatedAt) {
        return updateIfCurrentAttempt(firestoreDocumentId, processingAttempt, Map.of(
                "status", "FAILED",
                "updatedAt", toTimestamp(updatedAt)));
    }

    @Override
    public boolean applyFinalProcessingMutationIfCurrentAttempt(
            String firestoreDocumentId,
            int processingAttempt,
            MedicalReportProcessingMutation mutation
    ) {
        return updateIfCurrentAttempt(
                firestoreDocumentId,
                processingAttempt,
                toFirestoreUpdateData(mutation));
    }

    @Override
    public boolean applyExtractionMutationIfCurrentAttempt(
            String firestoreDocumentId,
            int processingAttempt,
            MedicalReportExtractionMutation mutation
    ) {
        return updateIfCurrentAttempt(
                firestoreDocumentId,
                processingAttempt,
                toFirestoreUpdateData(mutation));
    }

    private boolean updateIfCurrentAttempt(
            String firestoreDocumentId,
            int processingAttempt,
            Map<String, Object> updates
    ) {
        try {
            return firestore.runTransaction(transaction -> {
                DocumentReference reference = firestore.collection(COLLECTION_NAME).document(firestoreDocumentId);
                DocumentSnapshot snapshot = transaction.get(reference).get();
                if (!isCurrentAttempt(snapshot, processingAttempt)) {
                    return false;
                }
                transaction.update(reference, updates);
                return true;
            }).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while updating medical report processing attempt.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to update medical report processing attempt.", exception);
        }
    }

    @Override
    public List<RecoveredMedicalReport> recoverStaleProcessing(Instant staleBefore, Instant updatedAt) {
        try {
            QuerySnapshot snapshot = firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("status", "PROCESSING")
                    .get()
                    .get();
            List<RecoveredMedicalReport> recovered = new ArrayList<>();
            for (QueryDocumentSnapshot document : snapshot.getDocuments()) {
                Map<String, Object> data = document.getData();
                Instant processingStartedAt = FirestoreDocumentMapper.toInstant(data.get("processingStartedAt"));
                Integer processingAttempt = FirestoreDocumentMapper.toInteger(data.get("processingAttempt"));
                if (processingStartedAt != null
                        && processingAttempt != null
                        && processingStartedAt.isBefore(staleBefore)
                        && markFailedIfCurrentAttempt(document.getId(), processingAttempt, updatedAt)) {
                    recovered.add(new RecoveredMedicalReport(
                            FirestoreDocumentMapper.toStringValue(data.get("uid")),
                            FirestoreDocumentMapper.toStringValue(data.get("reportId"))));
                }
            }
            return List.copyOf(recovered);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while recovering stale medical reports.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to recover stale medical reports.", exception);
        }
    }

    @Override
    public List<RecoveredMedicalReport> deleteStaleUploading(Instant staleBefore) {
        try {
            QuerySnapshot snapshot = firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("status", "UPLOADING")
                    .get()
                    .get();
            List<RecoveredMedicalReport> deleted = new ArrayList<>();
            for (QueryDocumentSnapshot document : snapshot.getDocuments()) {
                if (!isStaleUploading(document.getData(), staleBefore)) {
                    continue;
                }
                DocumentReference reference = firestore.collection(COLLECTION_NAME).document(document.getId());
                Boolean applied = firestore.runTransaction(transaction -> {
                    DocumentSnapshot current = transaction.get(reference).get();
                    if (!current.exists() || !isStaleUploading(current.getData(), staleBefore)) {
                        return false;
                    }
                    transaction.delete(reference);
                    return true;
                }).get();
                if (Boolean.TRUE.equals(applied)) {
                    Map<String, Object> data = document.getData();
                    deleted.add(new RecoveredMedicalReport(
                            FirestoreDocumentMapper.toStringValue(data.get("uid")),
                            FirestoreDocumentMapper.toStringValue(data.get("reportId"))));
                }
            }
            return List.copyOf(deleted);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while cleaning up stale medical report uploads.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to clean up stale medical report uploads.", exception);
        }
    }

    private boolean isStaleUploading(Map<String, Object> data, Instant staleBefore) {
        if (data == null || !"UPLOADING".equals(FirestoreDocumentMapper.toStringValue(data.get("status")))) {
            return false;
        }
        Instant createdAt = FirestoreDocumentMapper.toInstant(data.get("createdAt"));
        if (createdAt == null) {
            createdAt = FirestoreDocumentMapper.toInstant(data.get("uploadedAt"));
        }
        return createdAt != null && createdAt.isBefore(staleBefore);
    }

    @Override
    public void deleteByFirestoreDocumentId(String firestoreDocumentId) {
        try {
            firestore.collection(COLLECTION_NAME)
                    .document(firestoreDocumentId)
                    .delete()
                    .get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while deleting medical report document.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to delete medical report document.", exception);
        }
    }

    private boolean isCurrentAttempt(DocumentSnapshot snapshot, int processingAttempt) {
        if (!snapshot.exists()) {
            return false;
        }
        Map<String, Object> data = snapshot.getData();
        if (data == null) {
            return false;
        }
        return "PROCESSING".equals(FirestoreDocumentMapper.toStringValue(data.get("status")))
                && Integer.valueOf(processingAttempt).equals(FirestoreDocumentMapper.toInteger(data.get("processingAttempt")));
    }

    private Map<String, Object> toFirestoreData(MedicalReportDocument document) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", document.uid());
        data.put("reportId", document.reportId());
        data.put("reportName", document.reportName());
        data.put("selectedReportType", document.selectedReportType() == null ? null : document.selectedReportType().name());
        data.put("detectedReportTypes", toEnumNames(document.detectedReportTypes()));
        data.put("status", document.status());
        data.put("reportDate", document.reportDate() == null ? null : document.reportDate().toString());
        data.put("uploadedAt", toTimestamp(document.uploadedAt()));
        data.put("processedAt", toTimestamp(document.processedAt()));
        data.put("fileName", document.fileName());
        data.put("storagePath", document.storagePath());
        data.put("rawExtractedText", document.rawExtractedText());
        data.put("extractionSource", document.extractionSource());
        data.put("ocrProvider", document.ocrProvider());
        data.put("ocrProviderVersion", document.ocrProviderVersion());
        data.put("processingAttempt", document.processingAttempt());
        data.put("processingStartedAt", toTimestamp(document.processingStartedAt()));
        data.put("extractionVersion", document.extractionVersion());
        data.put("biomarkers", List.of());
        data.put("createdAt", toTimestamp(document.createdAt()));
        data.put("updatedAt", toTimestamp(document.updatedAt()));
        return data;
    }

    private Map<String, Object> toFirestoreUpdateData(MedicalReportProcessingMutation mutation) {
        Map<String, Object> updates = new LinkedHashMap<>();
        MedicalReportProcessingMutation.updates(mutation).forEach((field, value) -> {
            if (value instanceof Instant instant) {
                updates.put(field, toTimestamp(instant));
            } else if ("detectedReportTypes".equals(field)) {
                @SuppressWarnings("unchecked")
                List<DetectedReportType> detectedReportTypes = (List<DetectedReportType>) value;
                updates.put(field, toEnumNames(detectedReportTypes));
            } else if ("biomarkers".equals(field)) {
                @SuppressWarnings("unchecked")
                List<BiomarkerDocument> biomarkers = (List<BiomarkerDocument>) value;
                updates.put(field, toBiomarkerData(biomarkers));
            } else {
                updates.put(field, value);
            }
        });
        return updates;
    }

    private Map<String, Object> toFirestoreUpdateData(MedicalReportExtractionMutation mutation) {
        Map<String, Object> updates = new LinkedHashMap<>();
        MedicalReportExtractionMutation.updates(mutation).forEach((field, value) -> {
            if (value instanceof Instant instant) {
                updates.put(field, toTimestamp(instant));
            } else {
                updates.put(field, value);
            }
        });
        return updates;
    }

    private List<Map<String, Object>> toBiomarkerData(List<BiomarkerDocument> biomarkers) {
        if (biomarkers == null) {
            return List.of();
        }
        return biomarkers.stream()
                .map(this::toBiomarkerData)
                .toList();
    }

    private Map<String, Object> toBiomarkerData(BiomarkerDocument biomarker) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("code", biomarker.code());
        data.put("displayName", biomarker.displayName());
        data.put("panelType", biomarker.panelType() == null ? null : biomarker.panelType().name());
        data.put("value", biomarker.value());
        data.put("valueComparator", biomarker.valueComparator() == null ? null : biomarker.valueComparator().name());
        data.put("unit", biomarker.unit());
        data.put("referenceMin", biomarker.referenceMin());
        data.put("referenceMax", biomarker.referenceMax());
        data.put("referenceRule", biomarker.referenceRule() == null ? null : biomarker.referenceRule().name());
        data.put("referenceSource", biomarker.referenceSource() == null ? null : biomarker.referenceSource().name());
        data.put("referenceRangeRaw", biomarker.referenceRangeRaw());
        data.put("flag", biomarker.flag());
        data.put("order", biomarker.order());
        return data;
    }

    private List<String> toEnumNames(List<? extends Enum<?>> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .map(Enum::name)
                .toList();
    }

    private Timestamp toTimestamp(Instant instant) {
        if (instant == null) {
            return null;
        }
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }
}
