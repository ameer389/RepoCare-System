package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.MedicalReportDocument;
import java.time.Instant;
import java.util.List;

public interface MedicalReportWriteRepository {

    void create(MedicalReportDocument document);

    void markOriginalStoredAndStartProcessing(
            String firestoreDocumentId,
            String storagePath,
            String fileName,
            int processingAttempt,
            Instant processingStartedAt
    );

    ProcessingAttemptTransition retryFailedReport(String firestoreDocumentId, String uid, Instant processingStartedAt);

    boolean isCurrentProcessingAttempt(String firestoreDocumentId, int processingAttempt);

    boolean applyFinalProcessingMutationIfCurrentAttempt(
            String firestoreDocumentId,
            int processingAttempt,
            MedicalReportProcessingMutation mutation
    );

    boolean applyExtractionMutationIfCurrentAttempt(
            String firestoreDocumentId,
            int processingAttempt,
            MedicalReportExtractionMutation mutation
    );

    boolean markFailedIfCurrentAttempt(String firestoreDocumentId, int processingAttempt, Instant updatedAt);

    List<RecoveredMedicalReport> recoverStaleProcessing(Instant staleBefore, Instant updatedAt);

    void deleteByFirestoreDocumentId(String firestoreDocumentId);
}
