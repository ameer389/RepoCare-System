package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;
import com.google.cloud.firestore.WriteResult;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ReportExpectationType;
import com.repocare.backend.firebase.document.ValueComparator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirestoreMedicalReportWriteRepositoryTests {

    private final Firestore firestore = mock(Firestore.class);
    private final CollectionReference collection = mock(CollectionReference.class);
    private final DocumentReference document = mock(DocumentReference.class);
    private final Transaction transaction = mock(Transaction.class);
    private final FirestoreMedicalReportWriteRepository repository = new FirestoreMedicalReportWriteRepository(firestore);

    @Test
    void createPersistsInitialUploadingMedicalReportShape() {
        arrangeDocument("rep-123");
        when(document.set(any())).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));

        repository.create(new MedicalReportDocument(
                "rep-123",
                "uid-123",
                "rep-123",
                "CBC - 2026-06-20",
                ReportExpectationType.CBC,
                List.of(),
                "UPLOADING",
                LocalDate.parse("2026-06-20"),
                Instant.parse("2026-06-21T10:00:00Z"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                Instant.parse("2026-06-21T10:00:00Z"),
                Instant.parse("2026-06-21T10:00:00Z")));

        ArgumentCaptor<Map<String, Object>> dataCaptor = ArgumentCaptor.forClass(Map.class);
        verify(document).set(dataCaptor.capture());
        assertThat(dataCaptor.getValue()).containsEntry("uid", "uid-123");
        assertThat(dataCaptor.getValue()).containsEntry("reportId", "rep-123");
        assertThat(dataCaptor.getValue()).containsEntry("selectedReportType", "CBC");
        assertThat(dataCaptor.getValue()).containsEntry("detectedReportTypes", List.of());
        assertThat(dataCaptor.getValue()).containsEntry("status", "UPLOADING");
        assertThat(dataCaptor.getValue()).containsEntry("biomarkers", List.of());
    }

    @Test
    void markOriginalStoredTransitionsReportToProcessingWithFileMetadataAndFirstAttempt() {
        arrangeDocument("rep-123");
        when(document.update(any(Map.class))).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));

        repository.markOriginalStoredAndStartProcessing(
                "rep-123",
                "users/uid-123/reports/rep-123/original",
                "cbc.pdf",
                1,
                Instant.parse("2026-06-21T10:01:00Z"));

        ArgumentCaptor<Map<String, Object>> dataCaptor = ArgumentCaptor.forClass(Map.class);
        verify(document).update(dataCaptor.capture());
        assertThat(dataCaptor.getValue()).containsEntry("storagePath", "users/uid-123/reports/rep-123/original");
        assertThat(dataCaptor.getValue()).containsEntry("fileName", "cbc.pdf");
        assertThat(dataCaptor.getValue()).containsEntry("status", "PROCESSING");
        assertThat(dataCaptor.getValue()).containsEntry("processingAttempt", 1);
    }

    @Test
    void deleteHardDeletesMedicalReportDocument() {
        arrangeDocument("rep-123");
        when(document.delete()).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));

        repository.deleteByFirestoreDocumentId("rep-123");

        verify(document).delete();
    }

    @Test
    void retryFailedReportAtomicallyStartsNextAttemptForOwnedFailedReport() throws Exception {
        arrangeDocument("rep-123");
        arrangeTransaction();
        DocumentSnapshot failedSnapshot = snapshot(true, Map.of(
                "uid", "uid-123",
                "status", "FAILED",
                "processingAttempt", 1));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(failedSnapshot));

        ProcessingAttemptTransition transition = repository.retryFailedReport(
                "rep-123",
                "uid-123",
                Instant.parse("2026-06-21T10:00:00Z"));

        assertThat(transition.status()).isEqualTo(ProcessingAttemptTransition.Status.STARTED);
        assertThat(transition.processingAttempt()).isEqualTo(2);
        ArgumentCaptor<Map<String, Object>> dataCaptor = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(document), dataCaptor.capture());
        assertThat(dataCaptor.getValue()).containsEntry("status", "PROCESSING");
        assertThat(dataCaptor.getValue()).containsEntry("processingAttempt", 2);
    }

    @Test
    void retryFailedReportRejectsMissingWrongOwnerOrNonFailedState() throws Exception {
        arrangeDocument("rep-123");
        arrangeTransaction();
        DocumentSnapshot missingSnapshot = snapshot(false, Map.of());
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(missingSnapshot));
        assertThat(repository.retryFailedReport("rep-123", "uid-123", Instant.parse("2026-06-21T10:00:00Z")).status())
                .isEqualTo(ProcessingAttemptTransition.Status.NOT_FOUND);

        DocumentSnapshot wrongOwnerSnapshot = snapshot(true, Map.of(
                "uid", "other",
                "status", "FAILED"));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(wrongOwnerSnapshot));
        assertThat(repository.retryFailedReport("rep-123", "uid-123", Instant.parse("2026-06-21T10:00:00Z")).status())
                .isEqualTo(ProcessingAttemptTransition.Status.NOT_FOUND);

        DocumentSnapshot processingSnapshot = snapshot(true, Map.of(
                "uid", "uid-123",
                "status", "PROCESSING",
                "processingAttempt", 1));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(processingSnapshot));
        assertThat(repository.retryFailedReport("rep-123", "uid-123", Instant.parse("2026-06-21T10:00:00Z")).status())
                .isEqualTo(ProcessingAttemptTransition.Status.INVALID_STATE);
    }

    @Test
    void currentAttemptGuardRejectsMissingDeletedOrStaleAttempts() throws Exception {
        arrangeDocument("rep-123");
        DocumentSnapshot currentSnapshot = snapshot(true, Map.of(
                "status", "PROCESSING",
                "processingAttempt", 2));
        when(document.get()).thenReturn(ApiFutures.immediateFuture(currentSnapshot));

        assertThat(repository.isCurrentProcessingAttempt("rep-123", 2)).isTrue();
        assertThat(repository.isCurrentProcessingAttempt("rep-123", 1)).isFalse();

        DocumentSnapshot missingSnapshot = snapshot(false, Map.of());
        when(document.get()).thenReturn(ApiFutures.immediateFuture(missingSnapshot));
        assertThat(repository.isCurrentProcessingAttempt("rep-123", 2)).isFalse();
    }

    @Test
    void markFailedIfCurrentAttemptDoesNotOverwriteDeletedOrNewerAttempt() throws Exception {
        arrangeDocument("rep-123");
        arrangeTransaction();
        DocumentSnapshot newerAttemptSnapshot = snapshot(true, Map.of(
                "status", "PROCESSING",
                "processingAttempt", 2));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(newerAttemptSnapshot));

        assertThat(repository.markFailedIfCurrentAttempt("rep-123", 1, Instant.parse("2026-06-21T10:00:00Z"))).isFalse();

        DocumentSnapshot currentAttemptSnapshot = snapshot(true, Map.of(
                "status", "PROCESSING",
                "processingAttempt", 2));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(currentAttemptSnapshot));
        assertThat(repository.markFailedIfCurrentAttempt("rep-123", 2, Instant.parse("2026-06-21T10:00:00Z"))).isTrue();
        ArgumentCaptor<Map<String, Object>> dataCaptor = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(document), dataCaptor.capture());
        assertThat(dataCaptor.getValue()).containsEntry("status", "FAILED");
    }

    @Test
    void guardedFinalMutationPersistsForCurrentProcessingAttemptInsideTransaction() throws Exception {
        arrangeDocument("rep-123");
        arrangeTransaction();
        DocumentSnapshot currentAttemptSnapshot = snapshot(true, Map.of(
                "status", "PROCESSING",
                "processingAttempt", 2));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(currentAttemptSnapshot));

        boolean applied = repository.applyFinalProcessingMutationIfCurrentAttempt(
                "rep-123",
                2,
                MedicalReportProcessingMutation.builder()
                        .status("COMPLETED")
                        .processedAt(Instant.parse("2026-06-21T10:05:00Z"))
                        .updatedAt(Instant.parse("2026-06-21T10:05:00Z"))
                        .detectedReportTypes(List.of(DetectedReportType.CBC))
                        .biomarkers(List.of(new BiomarkerDocument(
                                "HGB",
                                "Hemoglobin",
                                DetectedReportType.CBC,
                                14.2,
                                ValueComparator.EQ,
                                "g/dL",
                                13.0,
                                17.0,
                                ReferenceRule.RANGE,
                                ReferenceSource.REPORT,
                                "13 - 17",
                                "NORMAL",
                                1)))
                        .build());

        assertThat(applied).isTrue();
        ArgumentCaptor<Map<String, Object>> dataCaptor = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(document), dataCaptor.capture());
        assertThat(dataCaptor.getValue()).containsEntry("status", "COMPLETED");
        assertThat(dataCaptor.getValue()).containsEntry("detectedReportTypes", List.of("CBC"));
        assertThat(dataCaptor.getValue().get("processedAt")).isInstanceOf(com.google.cloud.Timestamp.class);
        assertThat((List<?>) dataCaptor.getValue().get("biomarkers")).hasSize(1);
        verify(document, never()).update(any(Map.class));
        verify(document, never()).set(any());
    }

    @Test
    void guardedFinalMutationRejectsStaleAttemptWithoutOverwritingNewerAttempt() throws Exception {
        arrangeDocument("rep-123");
        arrangeTransaction();
        DocumentSnapshot newerAttemptSnapshot = snapshot(true, Map.of(
                "status", "PROCESSING",
                "processingAttempt", 3));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(newerAttemptSnapshot));

        boolean applied = repository.applyFinalProcessingMutationIfCurrentAttempt(
                "rep-123",
                2,
                MedicalReportProcessingMutation.builder()
                        .status("COMPLETED")
                        .updatedAt(Instant.parse("2026-06-21T10:05:00Z"))
                        .build());

        assertThat(applied).isFalse();
        verify(transaction, never()).update(eq(document), any(Map.class));
    }

    @Test
    void guardedFinalMutationRejectsDeletedReportWithoutRecreatingIt() throws Exception {
        arrangeDocument("rep-123");
        arrangeTransaction();
        DocumentSnapshot deletedSnapshot = snapshot(false, Map.of());
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(deletedSnapshot));

        boolean applied = repository.applyFinalProcessingMutationIfCurrentAttempt(
                "rep-123",
                2,
                MedicalReportProcessingMutation.builder()
                        .status("COMPLETED")
                        .updatedAt(Instant.parse("2026-06-21T10:05:00Z"))
                        .build());

        assertThat(applied).isFalse();
        verify(transaction, never()).update(eq(document), any(Map.class));
        verify(document, never()).set(any());
    }

    @Test
    void guardedFinalMutationRejectsNonProcessingReport() throws Exception {
        arrangeDocument("rep-123");
        arrangeTransaction();
        DocumentSnapshot completedSnapshot = snapshot(true, Map.of(
                "status", "COMPLETED",
                "processingAttempt", 2));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(completedSnapshot));

        boolean applied = repository.applyFinalProcessingMutationIfCurrentAttempt(
                "rep-123",
                2,
                MedicalReportProcessingMutation.builder()
                        .status("FAILED")
                        .updatedAt(Instant.parse("2026-06-21T10:05:00Z"))
                        .build());

        assertThat(applied).isFalse();
        verify(transaction, never()).update(eq(document), any(Map.class));
    }

    @Test
    void guardedExtractionMutationPersistsOnlyInternalExtractionFieldsForCurrentProcessingAttempt() throws Exception {
        arrangeDocument("rep-123");
        arrangeTransaction();
        DocumentSnapshot currentAttemptSnapshot = snapshot(true, Map.of(
                "status", "PROCESSING",
                "processingAttempt", 2));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(currentAttemptSnapshot));

        boolean applied = repository.applyExtractionMutationIfCurrentAttempt(
                "rep-123",
                2,
                MedicalReportExtractionMutation.builder()
                        .rawExtractedText("raw extracted text")
                        .extractionSource(com.repocare.backend.report.extraction.ExtractionSource.NATIVE_PDF)
                        .ocrProvider("PDFBox")
                        .ocrProviderVersion("3.0.8")
                        .extractionVersion("medical-reports-extraction-v1")
                        .updatedAt(Instant.parse("2026-06-21T10:05:00Z"))
                        .build());

        assertThat(applied).isTrue();
        ArgumentCaptor<Map<String, Object>> dataCaptor = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(document), dataCaptor.capture());
        assertThat(dataCaptor.getValue()).containsEntry("rawExtractedText", "raw extracted text");
        assertThat(dataCaptor.getValue()).containsEntry("extractionSource", "NATIVE_PDF");
        assertThat(dataCaptor.getValue()).containsEntry("ocrProvider", "PDFBox");
        assertThat(dataCaptor.getValue()).containsEntry("ocrProviderVersion", "3.0.8");
        assertThat(dataCaptor.getValue()).containsEntry("extractionVersion", "medical-reports-extraction-v1");
        assertThat(dataCaptor.getValue()).doesNotContainKeys("status", "processedAt", "detectedReportTypes", "biomarkers");
        assertThat(dataCaptor.getValue().get("updatedAt")).isInstanceOf(com.google.cloud.Timestamp.class);
        verify(document, never()).update(any(Map.class));
        verify(document, never()).set(any());
    }

    @Test
    void guardedExtractionMutationWritesNullProviderFieldsToClearStaleMetadata() throws Exception {
        arrangeDocument("rep-123");
        arrangeTransaction();
        DocumentSnapshot currentAttemptSnapshot = snapshot(true, Map.of(
                "status", "PROCESSING",
                "processingAttempt", 2));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(currentAttemptSnapshot));

        boolean applied = repository.applyExtractionMutationIfCurrentAttempt(
                "rep-123",
                2,
                MedicalReportExtractionMutation.builder()
                        .rawExtractedText("ocr extracted text")
                        .extractionSource(com.repocare.backend.report.extraction.ExtractionSource.OCR)
                        .ocrProvider(null)
                        .ocrProviderVersion(null)
                        .extractionVersion("medical-reports-extraction-v1")
                        .updatedAt(Instant.parse("2026-06-21T10:05:00Z"))
                        .build());

        assertThat(applied).isTrue();
        ArgumentCaptor<Map<String, Object>> dataCaptor = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(document), dataCaptor.capture());
        assertThat(dataCaptor.getValue()).containsKeys("ocrProvider", "ocrProviderVersion");
        assertThat(dataCaptor.getValue()).containsEntry("ocrProvider", null);
        assertThat(dataCaptor.getValue()).containsEntry("ocrProviderVersion", null);
        assertThat(dataCaptor.getValue()).doesNotContainKeys("status", "processedAt", "detectedReportTypes", "biomarkers");
        verify(document, never()).set(any());
    }

    @Test
    void guardedExtractionMutationRejectsDeletedMismatchedAndTerminalAttempts() throws Exception {
        arrangeDocument("rep-123");
        arrangeTransaction();

        DocumentSnapshot deletedSnapshot = snapshot(false, Map.of());
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(deletedSnapshot));
        assertThat(repository.applyExtractionMutationIfCurrentAttempt("rep-123", 1, extractionMutation())).isFalse();

        DocumentSnapshot newerAttemptSnapshot = snapshot(true, Map.of(
                "status", "PROCESSING",
                "processingAttempt", 2));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(newerAttemptSnapshot));
        assertThat(repository.applyExtractionMutationIfCurrentAttempt("rep-123", 1, extractionMutation())).isFalse();

        for (String terminalStatus : List.of("COMPLETED", "FAILED", "UNSUPPORTED")) {
            DocumentSnapshot terminalSnapshot = snapshot(true, Map.of(
                    "status", terminalStatus,
                    "processingAttempt", 1));
            when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(terminalSnapshot));
            assertThat(repository.applyExtractionMutationIfCurrentAttempt("rep-123", 1, extractionMutation())).isFalse();
        }

        verify(transaction, never()).update(eq(document), any(Map.class));
        verify(document, never()).set(any());
    }

    @Test
    void staleRecoveryFailsOnlyStaleProcessingReportsWithAttemptMetadata() throws Exception {
        Query processingQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        QueryDocumentSnapshot stale = querySnapshot("stale", Map.of(
                "uid", "uid-123",
                "reportId", "rep-123",
                "status", "PROCESSING",
                "processingAttempt", 1,
                "processingStartedAt", com.google.cloud.Timestamp.parseTimestamp("2026-06-21T09:00:00Z")));
        QueryDocumentSnapshot recent = querySnapshot("recent", Map.of(
                "status", "PROCESSING",
                "processingAttempt", 1,
                "processingStartedAt", com.google.cloud.Timestamp.parseTimestamp("2026-06-21T09:50:00Z")));
        QueryDocumentSnapshot legacy = querySnapshot("legacy", Map.of(
                "status", "PROCESSING",
                "processingAttempt", 1));
        when(firestore.collection("medicalReports")).thenReturn(collection);
        when(collection.whereEqualTo("status", "PROCESSING")).thenReturn(processingQuery);
        when(processingQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        when(querySnapshot.getDocuments()).thenReturn(List.of(stale, recent, legacy));
        when(collection.document("stale")).thenReturn(document);
        arrangeTransaction();
        DocumentSnapshot currentAttemptSnapshot = snapshot(true, Map.of(
                "status", "PROCESSING",
                "processingAttempt", 1));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(currentAttemptSnapshot));

        List<RecoveredMedicalReport> recovered = repository.recoverStaleProcessing(
                Instant.parse("2026-06-21T09:30:00Z"),
                Instant.parse("2026-06-21T10:00:00Z"));

        assertThat(recovered).containsExactly(new RecoveredMedicalReport("uid-123", "rep-123"));
    }

    @Test
    void staleUploadCleanupDeletesOnlyOldUploadingDocumentsThatAreStillUploadingInsideTheTransaction() throws Exception {
        Query uploadingQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        QueryDocumentSnapshot stale = querySnapshot("stale", Map.of(
                "uid", "uid-123",
                "reportId", "rep-stale",
                "status", "UPLOADING",
                "createdAt", com.google.cloud.Timestamp.parseTimestamp("2026-06-21T09:00:00Z")));
        QueryDocumentSnapshot raced = querySnapshot("raced", Map.of(
                "uid", "uid-123",
                "reportId", "rep-raced",
                "status", "UPLOADING",
                "createdAt", com.google.cloud.Timestamp.parseTimestamp("2026-06-21T09:00:00Z")));
        QueryDocumentSnapshot recent = querySnapshot("recent", Map.of(
                "status", "UPLOADING",
                "createdAt", com.google.cloud.Timestamp.parseTimestamp("2026-06-21T09:55:00Z")));
        QueryDocumentSnapshot undated = querySnapshot("undated", Map.of("status", "UPLOADING"));
        DocumentReference racedDocument = mock(DocumentReference.class);
        when(firestore.collection("medicalReports")).thenReturn(collection);
        when(collection.whereEqualTo("status", "UPLOADING")).thenReturn(uploadingQuery);
        when(uploadingQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        when(querySnapshot.getDocuments()).thenReturn(List.of(stale, raced, recent, undated));
        when(collection.document("stale")).thenReturn(document);
        when(collection.document("raced")).thenReturn(racedDocument);
        arrangeTransaction();
        DocumentSnapshot stillUploading = snapshot(true, Map.of(
                "status", "UPLOADING",
                "createdAt", com.google.cloud.Timestamp.parseTimestamp("2026-06-21T09:00:00Z")));
        // Another instance (or the upload itself) moved it on between the query and the transaction.
        DocumentSnapshot movedOn = snapshot(true, Map.of(
                "status", "PROCESSING",
                "createdAt", com.google.cloud.Timestamp.parseTimestamp("2026-06-21T09:00:00Z")));
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(stillUploading));
        when(transaction.get(racedDocument)).thenReturn(ApiFutures.immediateFuture(movedOn));

        List<RecoveredMedicalReport> deleted = repository.deleteStaleUploading(Instant.parse("2026-06-21T09:30:00Z"));

        assertThat(deleted).containsExactly(new RecoveredMedicalReport("uid-123", "rep-stale"));
        verify(transaction).delete(document);
        verify(transaction, never()).delete(racedDocument);
        verify(collection, never()).document("recent");
        verify(collection, never()).document("undated");
    }

    private void arrangeDocument(String documentId) {
        when(firestore.collection("medicalReports")).thenReturn(collection);
        when(collection.document(documentId)).thenReturn(document);
    }

    private void arrangeTransaction() {
        when(firestore.runTransaction(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Transaction.Function<Object> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
    }

    private DocumentSnapshot snapshot(boolean exists, Map<String, Object> data) {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(exists);
        when(snapshot.getData()).thenReturn(data);
        return snapshot;
    }

    private QueryDocumentSnapshot querySnapshot(String id, Map<String, Object> data) {
        QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(data);
        return snapshot;
    }

    private MedicalReportExtractionMutation extractionMutation() {
        return MedicalReportExtractionMutation.builder()
                .rawExtractedText("raw extracted text")
                .extractionSource(com.repocare.backend.report.extraction.ExtractionSource.OCR)
                .extractionVersion("medical-reports-extraction-v1")
                .updatedAt(Instant.parse("2026-06-21T10:05:00Z"))
                .build();
    }
}
