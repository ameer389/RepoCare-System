package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ReportExpectationType;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import com.repocare.backend.firebase.repository.ProcessingAttemptTransition;
import com.repocare.backend.firebase.repository.ReportInsightCleanupRepository;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.report.dto.GetMedicalReportsResponse;
import com.repocare.backend.report.dto.RetryMedicalReportResponse;
import com.repocare.backend.report.dto.UploadMedicalReportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

@ExtendWith(OutputCaptureExtension.class)
class MedicalReportServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    /** A real PDF header: uploads are checked by file signature, not only by extension and Content-Type. */
    private static final byte[] PDF_BYTES = "%PDF-1.7\n%report\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-21T10:00:00Z"), ZoneOffset.UTC);

    private final MedicalReportReadRepository readRepository = mock(MedicalReportReadRepository.class);
    private final MedicalReportWriteRepository writeRepository = mock(MedicalReportWriteRepository.class);
    private final ReportInsightCleanupRepository insightCleanupRepository = mock(ReportInsightCleanupRepository.class);
    private final ReportFileStorage reportFileStorage = mock(ReportFileStorage.class);
    private final ReportIdGenerator reportIdGenerator = mock(ReportIdGenerator.class);
    private final MedicalReportProcessingLifecycleService processingLifecycleService =
            mock(MedicalReportProcessingLifecycleService.class);
    private final MedicalReportProcessingJob processingJob = mock(MedicalReportProcessingJob.class);
    private final MedicalReportAlertIntegrationService alertIntegrationService =
            mock(MedicalReportAlertIntegrationService.class);
    private final MedicalReportUploadProperties uploadProperties =
            new MedicalReportUploadProperties(DataSize.ofMegabytes(5));
    private final MedicalReportService service = new MedicalReportService(
            readRepository,
            writeRepository,
            insightCleanupRepository,
            reportFileStorage,
            reportIdGenerator,
            uploadProperties,
            processingLifecycleService,
            processingJob,
            alertIntegrationService,
            CLOCK);

    @Test
    void getReportsPassesAuthenticatedUidAndReturnsSummaryDtosOnly() {
        when(readRepository.findByUidOrderByUploadedAtDesc("uid-123"))
                .thenReturn(List.of(report("rep-1", ReportExpectationType.CBC, "COMPLETED",
                        List.of(DetectedReportType.CBC), List.of())));

        GetMedicalReportsResponse response = service.getReports(PRINCIPAL);

        assertThat(response.reports()).hasSize(1);
        assertThat(response.reports().get(0).reportId()).isEqualTo("rep-1");
        assertThat(response.reports().get(0).reportType()).isEqualTo("CBC");
        assertThat(response.reports().get(0).detectedReportTypes()).containsExactly("CBC");
        assertThat(recordFields(response.reports().get(0).getClass())).doesNotContain("biomarkers", "rawOcrText", "storagePath");
        verify(readRepository).findByUidOrderByUploadedAtDesc("uid-123");
    }

    @Test
    void getReportMapsAllowedBiomarkerFieldsInDisplayOrder() {
        MedicalReportDocument report = report("rep-1", ReportExpectationType.MIXED, "COMPLETED",
                List.of(DetectedReportType.CBC, DetectedReportType.BLOOD_GLUCOSE),
                List.of(
                        new BiomarkerDocument("GLUCOSE", "Glucose", DetectedReportType.BLOOD_GLUCOSE, 104.0,
                                ValueComparator.GT, "mg/dL", 70.0, 99.0, ReferenceRule.LTE,
                                ReferenceSource.REPORT, "70 - 99", "HIGH", 2),
                        new BiomarkerDocument("HGB", "Hemoglobin", DetectedReportType.CBC, 14.2,
                                ValueComparator.EQ, "g/dL", 13.0, 17.0, ReferenceRule.RANGE,
                                ReferenceSource.TRUSTED_FALLBACK, "13 - 17", "NORMAL", 1)));
        when(readRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(report));

        GetMedicalReportResponse response = service.getReport(PRINCIPAL, "rep-1");

        assertThat(response.reportId()).isEqualTo("rep-1");
        assertThat(response.reportType()).isEqualTo("MIXED");
        assertThat(response.detectedReportTypes()).containsExactly("CBC", "BLOOD_GLUCOSE");
        assertThat(response.biomarkers()).extracting("code").containsExactly("HGB", "GLUCOSE");
        assertThat(response.biomarkers().get(0).panelType()).isEqualTo("CBC");
        assertThat(response.biomarkers().get(0).valueComparator()).isEqualTo("EQ");
        assertThat(response.biomarkers().get(0).referenceRule()).isEqualTo("RANGE");
        assertThat(response.biomarkers().get(0).order()).isEqualTo(1);
        assertThat(recordFields(response.getClass())).doesNotContain("rawOcrText", "storagePath", "extractionVersion");
        assertThat(recordFields(response.biomarkers().get(0).getClass()))
                .contains("order")
                .doesNotContain("referenceSource", "referenceRangeRaw", "interpretationCategory", "storagePath");
        verify(readRepository).findByUidAndReportId("uid-123", "rep-1");
    }

    @Test
    void getReportOrdersBiomarkersByPanelThenOrderInsidePanel() {
        GetMedicalReportResponse response = getReportWithBiomarkers(
                displayed("CREATININE", DetectedReportType.KFT, 1),
                displayed("RBC", DetectedReportType.CBC, 2),
                displayed("UREA", DetectedReportType.KFT, 2),
                displayed("HGB", DetectedReportType.CBC, 1),
                displayed("HCT", DetectedReportType.CBC, 3));

        assertThat(response.biomarkers()).extracting("code")
                .containsExactly("HGB", "RBC", "HCT", "CREATININE", "UREA");
    }

    @Test
    void getReportSinglePanelStillOrdersByOrder() {
        GetMedicalReportResponse response = getReportWithBiomarkers(
                displayed("HCT", DetectedReportType.CBC, 3),
                displayed("HGB", DetectedReportType.CBC, 1),
                displayed("RBC", DetectedReportType.CBC, 2));

        assertThat(response.biomarkers()).extracting("code").containsExactly("HGB", "RBC", "HCT");
    }

    @Test
    void getReportPutsNullOrderLastInsideItsPanelAndNullPanelLast() {
        GetMedicalReportResponse response = getReportWithBiomarkers(
                displayed("UNKNOWN", null, 1),
                displayed("CREATININE", DetectedReportType.KFT, 1),
                displayed("NO_ORDER", DetectedReportType.CBC, null),
                displayed("HGB", DetectedReportType.CBC, 1));

        assertThat(response.biomarkers()).extracting("code")
                .containsExactly("HGB", "NO_ORDER", "CREATININE", "UNKNOWN");
    }

    @Test
    void uploadRejectsMissingFileBeforeCreatingReportOrStoringFile() {
        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL, null, "CBC", "Report", "2026-06-20"))
                .isInstanceOf(MedicalReportValidationException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadRejectsEmptyFileBeforeCreatingReportOrStoringFile() {
        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL, List.of(file("cbc.pdf", "application/pdf")), "CBC", "Report", "2026-06-20"))
                .isInstanceOf(MedicalReportValidationException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadRejectsMultipleFilesBeforeCreatingReportOrStoringFile() {
        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("one.pdf", "application/pdf", "1".getBytes()), file("two.pdf", "application/pdf", "2".getBytes())),
                "CBC", "Report", "2026-06-20"))
                .isInstanceOf(MedicalReportValidationException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadRejectsUnsupportedExtensionOrContentTypeBeforeCreatingReportOrStoringFile() {
        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.txt", "text/plain", "text".getBytes())), "CBC", "Report", "2026-06-20"))
                .isInstanceOf(MedicalReportValidationException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadRejectsInvalidReportTypeBeforeCreatingReportOrStoringFile() {
        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "URINE", "Report", "2026-06-20"))
                .isInstanceOf(MedicalReportValidationException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadAcceptsMixedSelectedExpectationAndCreatesProcessingReport() {
        when(reportIdGenerator.generate()).thenReturn("rep-123");
        when(reportFileStorage.storeOriginal(any())).thenReturn(new StoredReportFile(
                "users/uid-123/reports/rep-123/original",
                "chemistry.pdf",
                "application/pdf",
                PDF_BYTES));

        UploadMedicalReportResponse response = service.uploadReport(
                PRINCIPAL,
                List.of(file("chemistry.pdf", "application/pdf", PDF_BYTES)),
                "MIXED",
                null,
                "2026-06-20");

        assertThat(response.reportId()).isEqualTo("rep-123");
        assertThat(response.status()).isEqualTo("PROCESSING");
        ArgumentCaptor<MedicalReportDocument> reportCaptor = ArgumentCaptor.forClass(MedicalReportDocument.class);
        verify(writeRepository).create(reportCaptor.capture());
        MedicalReportDocument created = reportCaptor.getValue();
        assertThat(created.reportId()).isEqualTo("rep-123");
        assertThat(created.uid()).isEqualTo("uid-123");
        assertThat(created.reportName()).isEqualTo("MIXED - 2026-06-20");
        assertThat(created.selectedReportType()).isEqualTo(ReportExpectationType.MIXED);
        assertThat(created.detectedReportTypes()).isEmpty();
        assertThat(created.status()).isEqualTo("UPLOADING");
        assertThat(created.biomarkers()).isEmpty();
        ArgumentCaptor<OriginalReportFile> fileCaptor = ArgumentCaptor.forClass(OriginalReportFile.class);
        verify(reportFileStorage).storeOriginal(fileCaptor.capture());
        assertThat(fileCaptor.getValue().uid()).isEqualTo("uid-123");
        assertThat(fileCaptor.getValue().reportId()).isEqualTo("rep-123");
        assertThat(fileCaptor.getValue().fileName()).isEqualTo("chemistry.pdf");
        verify(writeRepository).markOriginalStoredAndStartProcessing(
                "rep-123",
                "users/uid-123/reports/rep-123/original",
                "chemistry.pdf",
                1,
                Instant.parse("2026-06-21T10:00:00Z"));
        verify(processingLifecycleService).dispatchCurrentAttempt(
                org.mockito.ArgumentMatchers.eq("rep-123"),
                org.mockito.ArgumentMatchers.eq("uid-123"),
                org.mockito.ArgumentMatchers.eq("rep-123"),
                org.mockito.ArgumentMatchers.eq(1),
                org.mockito.ArgumentMatchers.any(Runnable.class));
    }

    @Test
    void uploadRejectsMissingReportDateBeforeCreatingReportOrStoringFile() {
        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", null))
                .isInstanceOf(MedicalReportValidationException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadRejectsFutureReportDateBeforeCreatingReportOrStoringFile() {
        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-06-22"))
                .isInstanceOf(MedicalReportValidationException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadAcceptsRiyadhTodayReportDateWhenUtcDateIsStillYesterday() {
        MedicalReportService riyadhService = serviceWithClock(fixedClock("2026-10-10T21:30:00Z"));
        stubSuccessfulUpload();

        UploadMedicalReportResponse response = riyadhService.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-10-11");

        assertThat(response.reportId()).isEqualTo("rep-123");
        verify(writeRepository).create(any());
    }

    @Test
    void uploadRejectsReportDateAfterRiyadhTodayWhenUtcDateIsStillYesterday() {
        MedicalReportService riyadhService = serviceWithClock(fixedClock("2026-10-10T21:30:00Z"));

        assertThatThrownBy(() -> riyadhService.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-10-12"))
                .isInstanceOf(MedicalReportValidationException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadAcceptsRiyadhTodayReportDateWhenUtcAndRiyadhDatesMatch() {
        MedicalReportService riyadhService = serviceWithClock(fixedClock("2026-10-10T12:00:00Z"));
        stubSuccessfulUpload();

        UploadMedicalReportResponse response = riyadhService.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-10-10");

        assertThat(response.reportId()).isEqualTo("rep-123");
        verify(writeRepository).create(any());
    }

    @Test
    void uploadRejectsReportDateAfterRiyadhTodayWhenUtcAndRiyadhDatesMatch() {
        MedicalReportService riyadhService = serviceWithClock(fixedClock("2026-10-10T12:00:00Z"));

        assertThatThrownBy(() -> riyadhService.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-10-11"))
                .isInstanceOf(MedicalReportValidationException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadRejectsBlankOptionalReportNameBeforeCreatingReportOrStoringFile() {
        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "   ", "2026-06-20"))
                .isInstanceOf(MedicalReportValidationException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadAcceptsAReportNameOfExactlyOneHundredCharactersAfterTrimming() {
        when(reportIdGenerator.generate()).thenReturn("rep-123");
        when(reportFileStorage.storeOriginal(any())).thenReturn(new StoredReportFile(
                "users/uid-123/reports/rep-123/original", "report", "application/pdf", PDF_BYTES));
        UploadMedicalReportResponse response = service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "  " + "n".repeat(100) + "  ", "2026-06-20");

        assertThat(response.status()).isEqualTo("PROCESSING");
    }

    @Test
    void uploadRejectsAReportNameOverOneHundredCharactersWith422BeforeCreatingReportOrStoringFile() {
        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "n".repeat(101), "2026-06-20"))
                .isInstanceOfSatisfying(MedicalReportUnprocessableException.class, exception ->
                        assertThat(exception.getErrors()).containsExactly(new com.repocare.backend.common.response.ApiError(
                                "reportName", "Report name must be at most 100 characters.")));

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadRejectsContentWhoseSignatureDoesNotMatchItsDeclaredTypeBeforeCreatingReportOrStoringFile() {
        byte[] pngBytes = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0};
        byte[] jpegBytes = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
        for (MockMultipartFile mislabeled : List.of(
                file("cbc.pdf", "application/pdf", "not a pdf at all".getBytes()),
                file("cbc.pdf", "application/pdf", pngBytes),
                file("scan.png", "image/png", jpegBytes),
                file("scan.jpg", "image/jpeg", PDF_BYTES),
                file("scan.jpeg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8}))) {
            assertThatThrownBy(() -> service.uploadReport(PRINCIPAL, List.of(mislabeled), "CBC", "Report", "2026-06-20"))
                    .isInstanceOfSatisfying(MedicalReportValidationException.class, exception ->
                            assertThat(exception.getErrors()).containsExactly(
                                    new com.repocare.backend.common.response.ApiError("file", "Unsupported file format.")));
        }

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadAcceptsRealPngJpegAndPdfWithLeadingBytesBeforeTheHeader() {
        when(reportIdGenerator.generate()).thenReturn("rep-123");
        when(reportFileStorage.storeOriginal(any())).thenReturn(new StoredReportFile(
                "users/uid-123/reports/rep-123/original", "report", "application/pdf", PDF_BYTES));
        byte[] pngBytes = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0};
        byte[] jpegBytes = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
        byte[] pdfAfterJunk = ("\n\n  " + "%PDF-1.4\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        for (MockMultipartFile valid : List.of(
                file("scan.png", "image/png", pngBytes),
                file("scan.jpg", "image/jpeg", jpegBytes),
                file("scan.JPEG", "image/jpeg", jpegBytes),
                file("lab.pdf", "application/pdf", pdfAfterJunk))) {
            assertThat(service.uploadReport(PRINCIPAL, List.of(valid), "CBC", "Report", "2026-06-20").status())
                    .isEqualTo("PROCESSING");
        }
    }

    @Test
    void uploadRejectsOversizedFileWithPayloadTooLargeBeforeCreatingReportOrStoringFile() {
        MedicalReportService smallLimitService = new MedicalReportService(
                readRepository,
                writeRepository,
                insightCleanupRepository,
                reportFileStorage,
                reportIdGenerator,
                new MedicalReportUploadProperties(DataSize.ofBytes(2)),
                processingLifecycleService,
                processingJob,
                alertIntegrationService,
                CLOCK);

        assertThatThrownBy(() -> smallLimitService.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-06-20"))
                .isInstanceOf(MedicalReportPayloadTooLargeException.class);

        verifyNoInteractions(writeRepository, reportFileStorage);
    }

    @Test
    void uploadCreationFailureDoesNotStoreFile() {
        when(reportIdGenerator.generate()).thenReturn("rep-123");
        doThrow(new FirestorePersistenceException("create failed")).when(writeRepository).create(any());

        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-06-20"))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("create failed");

        verifyNoInteractions(reportFileStorage);
        verifyNoInteractions(processingLifecycleService);
    }

    @Test
    void uploadStorageFailureDeletesIncompleteReport() {
        when(reportIdGenerator.generate()).thenReturn("rep-123");
        ReportFileStorageException storageFailure = new ReportFileStorageException("storage failed", new RuntimeException());
        when(reportFileStorage.storeOriginal(any())).thenThrow(storageFailure);

        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-06-20"))
                .isSameAs(storageFailure);

        verify(writeRepository).deleteByFirestoreDocumentId("rep-123");
        verifyNoInteractions(processingLifecycleService);
    }

    @Test
    void uploadPostStoragePersistenceFailureCleansFileAndIncompleteReportWithoutHidingOriginalFailure() {
        when(reportIdGenerator.generate()).thenReturn("rep-123");
        when(reportFileStorage.storeOriginal(any())).thenReturn(new StoredReportFile(
                "users/uid-123/reports/rep-123/original",
                "cbc.pdf",
                "application/pdf",
                PDF_BYTES));
        FirestorePersistenceException updateFailure = new FirestorePersistenceException("update failed");
        doThrow(updateFailure).when(writeRepository).markOriginalStoredAndStartProcessing(any(), any(), any(), anyInt(), any());
        doThrow(new ReportFileStorageException("cleanup failed", new RuntimeException()))
                .when(reportFileStorage).deleteOriginal("users/uid-123/reports/rep-123/original");

        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-06-20"))
                .isSameAs(updateFailure);

        verify(reportFileStorage).deleteOriginal("users/uid-123/reports/rep-123/original");
        verify(writeRepository).deleteByFirestoreDocumentId("rep-123");
        verifyNoInteractions(processingLifecycleService);
    }

    @Test
    void uploadDispatchRejectionRollsBackInsteadOfPreservingDurableFailedReport() {
        // Reverses the earlier rule (a rejected upload kept a durable FAILED report for retry): the client got 500
        // while a FAILED report and a failure alert stayed behind, so a re-upload created a duplicate.
        stubSuccessfulUpload();
        ReportProcessingDispatchException busy = busy();
        doThrow(busy).when(processingLifecycleService).dispatchCurrentAttempt(
                org.mockito.ArgumentMatchers.eq("rep-123"),
                org.mockito.ArgumentMatchers.eq("uid-123"),
                org.mockito.ArgumentMatchers.eq("rep-123"),
                org.mockito.ArgumentMatchers.eq(1),
                org.mockito.ArgumentMatchers.any(Runnable.class));

        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-06-20"))
                .isSameAs(busy);

        InOrder rollback = inOrder(writeRepository, reportFileStorage);
        rollback.verify(writeRepository).markOriginalStoredAndStartProcessing(
                org.mockito.ArgumentMatchers.eq("rep-123"), any(), any(), org.mockito.ArgumentMatchers.eq(1), any());
        rollback.verify(reportFileStorage).deleteOriginal("users/uid-123/reports/rep-123/original");
        rollback.verify(writeRepository).deleteByFirestoreDocumentId("rep-123");
        verify(writeRepository, never()).markFailedIfCurrentAttempt(any(), anyInt(), any());
        // No Health Alert is created for a report that is rolled back.
        verifyNoInteractions(alertIntegrationService);
    }

    @Test
    void uploadDispatchRejectionStillReturnsBusyWhenRollbackFailsAndLogsWithoutSensitiveData(CapturedOutput output) {
        stubSuccessfulUpload();
        ReportProcessingDispatchException busy = busy();
        doThrow(busy).when(processingLifecycleService)
                .dispatchCurrentAttempt(any(), any(), any(), anyInt(), any(Runnable.class));
        doThrow(new ReportFileStorageException("delete failed for users/uid-123/reports/rep-123/original cbc.pdf",
                new RuntimeException("gcs: users/uid-123/reports/rep-123/original")))
                .when(reportFileStorage).deleteOriginal("users/uid-123/reports/rep-123/original");
        doThrow(new FirestorePersistenceException("delete failed for uid-123"))
                .when(writeRepository).deleteByFirestoreDocumentId("rep-123");

        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-06-20"))
                .isSameAs(busy);

        assertThat(output.getAll())
                .contains("Failed to clean up stored medical report file after upload failure for report rep-123: "
                        + ReportFileStorageException.class.getName())
                .contains("Failed to clean up medical report document after upload failure for report rep-123: "
                        + FirestorePersistenceException.class.getName())
                .doesNotContain("uid-123", "cbc.pdf", "users/", "delete failed", "gcs:");
        verifyNoInteractions(alertIntegrationService);
    }

    @Test
    void existingUploadCleanupFailuresAreStillLoggedWithoutSensitiveData(CapturedOutput output) {
        stubSuccessfulUpload();
        FirestorePersistenceException updateFailure = new FirestorePersistenceException("update failed");
        doThrow(updateFailure).when(writeRepository)
                .markOriginalStoredAndStartProcessing(any(), any(), any(), anyInt(), any());
        doThrow(new ReportFileStorageException("cleanup failed for users/uid-123/reports/rep-123/original",
                new RuntimeException("gcs: users/uid-123")))
                .when(reportFileStorage).deleteOriginal("users/uid-123/reports/rep-123/original");

        assertThatThrownBy(() -> service.uploadReport(PRINCIPAL,
                List.of(file("cbc.pdf", "application/pdf", PDF_BYTES)), "CBC", "Report", "2026-06-20"))
                .isSameAs(updateFailure);

        assertThat(output.getAll())
                .contains("Failed to clean up stored medical report file after upload failure for report rep-123: "
                        + ReportFileStorageException.class.getName())
                .doesNotContain("uid-123", "cbc.pdf", "users/", "cleanup failed", "gcs:");
    }

    @Test
    void retryFailedReportTransitionsSameReportToProcessingWithoutStorageWork() {
        MedicalReportDocument report = report("rep-1", ReportExpectationType.CBC, "FAILED", List.of(), List.of(),
                "cbc.pdf", "users/uid-123/reports/rep-1/original");
        when(readRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(report));
        when(writeRepository.retryFailedReport("rep-1", "uid-123", Instant.parse("2026-06-21T10:00:00Z")))
                .thenReturn(new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.STARTED, 2));

        RetryMedicalReportResponse response = service.retryReport(PRINCIPAL, "rep-1");

        assertThat(response.reportId()).isEqualTo("rep-1");
        assertThat(response.status()).isEqualTo("PROCESSING");
        verify(writeRepository).retryFailedReport("rep-1", "uid-123", Instant.parse("2026-06-21T10:00:00Z"));
        InOrder retryOrder = org.mockito.Mockito.inOrder(alertIntegrationService, processingLifecycleService);
        retryOrder.verify(alertIntegrationService).clearForRetry("uid-123", "rep-1");
        retryOrder.verify(processingLifecycleService).dispatchCurrentAttempt(
                org.mockito.ArgumentMatchers.eq("rep-1"),
                org.mockito.ArgumentMatchers.eq("uid-123"),
                org.mockito.ArgumentMatchers.eq("rep-1"),
                org.mockito.ArgumentMatchers.eq(2),
                org.mockito.ArgumentMatchers.any(Runnable.class));
        verifyNoInteractions(reportFileStorage);
    }

    @Test
    void retryAlertCleanupFailureDoesNotStrandProcessingOrPreventDispatch() {
        MedicalReportDocument report = report("rep-1", ReportExpectationType.CBC, "FAILED", List.of(), List.of(),
                "cbc.pdf", "users/uid-123/reports/rep-1/original");
        when(readRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(report));
        when(writeRepository.retryFailedReport("rep-1", "uid-123", Instant.parse("2026-06-21T10:00:00Z")))
                .thenReturn(new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.STARTED, 2));
        doThrow(new RuntimeException("alerts unavailable"))
                .when(alertIntegrationService).clearForRetry("uid-123", "rep-1");

        RetryMedicalReportResponse response = service.retryReport(PRINCIPAL, "rep-1");

        assertThat(response.status()).isEqualTo("PROCESSING");
        verify(processingLifecycleService).dispatchCurrentAttempt(
                org.mockito.ArgumentMatchers.eq("rep-1"),
                org.mockito.ArgumentMatchers.eq("uid-123"),
                org.mockito.ArgumentMatchers.eq("rep-1"),
                org.mockito.ArgumentMatchers.eq(2),
                org.mockito.ArgumentMatchers.any(Runnable.class));
    }

    @Test
    void retryDispatchRejectionRestoresFailedForTheNewAttemptAndRestoresFailureAlert() {
        stubFailedReportRetriedToAttempt(2);
        ReportProcessingDispatchException busy = busy();
        doThrow(busy).when(processingLifecycleService)
                .dispatchCurrentAttempt(any(), any(), any(), anyInt(), any(Runnable.class));
        when(writeRepository.markFailedIfCurrentAttempt("rep-1", 2, Instant.parse("2026-06-21T10:00:00Z")))
                .thenReturn(true);

        assertThatThrownBy(() -> service.retryReport(PRINCIPAL, "rep-1")).isSameAs(busy);

        InOrder order = inOrder(alertIntegrationService, processingLifecycleService, writeRepository);
        order.verify(alertIntegrationService).clearForRetry("uid-123", "rep-1");
        order.verify(processingLifecycleService).dispatchCurrentAttempt(
                org.mockito.ArgumentMatchers.eq("rep-1"),
                org.mockito.ArgumentMatchers.eq("uid-123"),
                org.mockito.ArgumentMatchers.eq("rep-1"),
                org.mockito.ArgumentMatchers.eq(2),
                any(Runnable.class));
        order.verify(writeRepository).markFailedIfCurrentAttempt("rep-1", 2, Instant.parse("2026-06-21T10:00:00Z"));
        order.verify(alertIntegrationService).reconcileFailed("uid-123", "rep-1");
        verify(writeRepository, never()).deleteByFirestoreDocumentId(any());
        verifyNoInteractions(reportFileStorage);
    }

    @Test
    void retryDispatchRejectionForAStaleOrDeletedAttemptDoesNotGenerateFailureAlert() {
        stubFailedReportRetriedToAttempt(2);
        ReportProcessingDispatchException busy = busy();
        doThrow(busy).when(processingLifecycleService)
                .dispatchCurrentAttempt(any(), any(), any(), anyInt(), any(Runnable.class));
        when(writeRepository.markFailedIfCurrentAttempt("rep-1", 2, Instant.parse("2026-06-21T10:00:00Z")))
                .thenReturn(false);

        assertThatThrownBy(() -> service.retryReport(PRINCIPAL, "rep-1")).isSameAs(busy);

        verify(alertIntegrationService, never()).reconcileFailed(any(), any());
        verify(writeRepository, never()).deleteByFirestoreDocumentId(any());
    }

    @Test
    void retryRejectionAlertFailureDoesNotReplaceBusyFailureOrMutateReportAgain() {
        stubFailedReportRetriedToAttempt(2);
        ReportProcessingDispatchException busy = busy();
        doThrow(busy).when(processingLifecycleService)
                .dispatchCurrentAttempt(any(), any(), any(), anyInt(), any(Runnable.class));
        when(writeRepository.markFailedIfCurrentAttempt("rep-1", 2, Instant.parse("2026-06-21T10:00:00Z")))
                .thenReturn(true);
        doThrow(new RuntimeException("alerts unavailable"))
                .when(alertIntegrationService).reconcileFailed("uid-123", "rep-1");

        assertThatThrownBy(() -> service.retryReport(PRINCIPAL, "rep-1")).isSameAs(busy);

        verify(writeRepository, times(1)).markFailedIfCurrentAttempt(any(), anyInt(), any());
        verify(writeRepository, never()).deleteByFirestoreDocumentId(any());
    }

    @Test
    void retryRejectionStillReturnsBusyWhenRestoringFailedFailsAndLogsWithoutSensitiveData(CapturedOutput output) {
        stubFailedReportRetriedToAttempt(2);
        ReportProcessingDispatchException busy = busy();
        doThrow(busy).when(processingLifecycleService)
                .dispatchCurrentAttempt(any(), any(), any(), anyInt(), any(Runnable.class));
        when(writeRepository.markFailedIfCurrentAttempt(any(), anyInt(), any()))
                .thenThrow(new FirestorePersistenceException("write failed for uid-123"));

        assertThatThrownBy(() -> service.retryReport(PRINCIPAL, "rep-1")).isSameAs(busy);

        // Stale-processing recovery moves the report to FAILED later; no alert is raised for an unknown state.
        verify(alertIntegrationService, never()).reconcileFailed(any(), any());
        assertThat(output.getAll())
                .contains("Failed to restore FAILED after rejected retry dispatch for report rep-1: "
                        + FirestorePersistenceException.class.getName())
                .doesNotContain("uid-123", "write failed");
    }

    @Test
    void retryRejectsNonFailedReportWithBadRequestValidation() {
        when(readRepository.findByUidAndReportId("uid-123", "rep-1"))
                .thenReturn(Optional.of(report("rep-1", ReportExpectationType.CBC, "COMPLETED", List.of(), List.of())));
        when(writeRepository.retryFailedReport("rep-1", "uid-123", Instant.parse("2026-06-21T10:00:00Z")))
                .thenReturn(new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.INVALID_STATE, null));

        assertThatThrownBy(() -> service.retryReport(PRINCIPAL, "rep-1"))
                .isInstanceOf(MedicalReportValidationException.class);
        verifyNoInteractions(processingLifecycleService);
    }

    @Test
    void retryReturnsNotFoundForWrongUidOrDeletedDuringTransition() {
        when(readRepository.findByUidAndReportId("uid-123", "missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.retryReport(PRINCIPAL, "missing"))
                .isInstanceOf(ResourceNotFoundException.class);

        when(readRepository.findByUidAndReportId("uid-123", "deleted"))
                .thenReturn(Optional.of(report("deleted", ReportExpectationType.CBC, "FAILED", List.of(), List.of())));
        when(writeRepository.retryFailedReport("deleted", "uid-123", Instant.parse("2026-06-21T10:00:00Z")))
                .thenReturn(new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.NOT_FOUND, null));

        assertThatThrownBy(() -> service.retryReport(PRINCIPAL, "deleted"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void ownerCanRetrieveOriginalFile() {
        MedicalReportDocument report = report("rep-1", ReportExpectationType.CBC, "PROCESSING", List.of(), List.of(),
                "cbc.pdf", "users/uid-123/reports/rep-1/original");
        when(readRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(report));
        when(reportFileStorage.loadOriginal("users/uid-123/reports/rep-1/original"))
                .thenReturn(new StoredReportFile("users/uid-123/reports/rep-1/original", "cbc.pdf", "application/pdf", PDF_BYTES));

        StoredReportFile file = service.getReportFile(PRINCIPAL, "rep-1");

        assertThat(file.content()).containsExactly(PDF_BYTES);
        assertThat(file.contentType()).isEqualTo("application/pdf");
        assertThat(file.fileName()).isEqualTo("cbc.pdf");
    }

    @Test
    void fileRetrievalReturnsNotFoundForWrongUidMissingReportLegacyMissingPathOrMissingStorageObject() {
        when(readRepository.findByUidAndReportId("uid-123", "missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getReportFile(PRINCIPAL, "missing"))
                .isInstanceOf(ResourceNotFoundException.class);

        when(readRepository.findByUidAndReportId("uid-123", "legacy"))
                .thenReturn(Optional.of(report("legacy", ReportExpectationType.CBC, "COMPLETED", List.of(), List.of())));
        assertThatThrownBy(() -> service.getReportFile(PRINCIPAL, "legacy"))
                .isInstanceOf(ReportFileNotFoundException.class);

        when(readRepository.findByUidAndReportId("uid-123", "lost"))
                .thenReturn(Optional.of(report("lost", ReportExpectationType.CBC, "COMPLETED", List.of(), List.of(),
                        "lost.pdf", "users/uid-123/reports/lost/original")));
        when(reportFileStorage.loadOriginal("users/uid-123/reports/lost/original"))
                .thenThrow(new ReportFileNotFoundException());
        assertThatThrownBy(() -> service.getReportFile(PRINCIPAL, "lost"))
                .isInstanceOf(ReportFileNotFoundException.class);
    }

    @Test
    void ownerCanDeleteReportFileInsightAndFirestoreRecord() {
        MedicalReportDocument report = report("rep-1", ReportExpectationType.CBC, "COMPLETED", List.of(), List.of(),
                "cbc.pdf", "users/uid-123/reports/rep-1/original");
        when(readRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(report));

        service.deleteReport(PRINCIPAL, "rep-1");

        InOrder order = inOrder(alertIntegrationService, reportFileStorage, insightCleanupRepository, writeRepository);
        order.verify(alertIntegrationService).clearForDeletedReport("uid-123", "rep-1");
        order.verify(reportFileStorage).deleteOriginal("users/uid-123/reports/rep-1/original");
        order.verify(insightCleanupRepository).deleteByUidAndReportId("uid-123", "rep-1");
        order.verify(writeRepository).deleteByFirestoreDocumentId("rep-1");
        order.verify(alertIntegrationService).clearForDeletedReport("uid-123", "rep-1");
    }

    @Test
    void secondAlertCleanupAfterDocumentDeleteIsBestEffort() {
        MedicalReportDocument report = report("rep-1", ReportExpectationType.CBC, "PROCESSING", List.of(), List.of(),
                "cbc.pdf", "users/uid-123/reports/rep-1/original");
        when(readRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(report));
        doNothing().doThrow(new RuntimeException("alerts unavailable"))
                .when(alertIntegrationService).clearForDeletedReport("uid-123", "rep-1");

        service.deleteReport(PRINCIPAL, "rep-1");

        verify(writeRepository).deleteByFirestoreDocumentId("rep-1");
        verify(alertIntegrationService, times(2)).clearForDeletedReport("uid-123", "rep-1");
    }

    @Test
    void deleteAlertCleanupFailureStopsBeforeDeletingReportOrRelatedResources() {
        MedicalReportDocument report = report("rep-1", ReportExpectationType.CBC, "COMPLETED", List.of(), List.of(),
                "cbc.pdf", "users/uid-123/reports/rep-1/original");
        when(readRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(report));
        doThrow(new RuntimeException("alerts unavailable"))
                .when(alertIntegrationService).clearForDeletedReport("uid-123", "rep-1");

        assertThatThrownBy(() -> service.deleteReport(PRINCIPAL, "rep-1"))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("alerts unavailable");

        verify(reportFileStorage, never()).deleteOriginal(any());
        verify(insightCleanupRepository, never()).deleteByUidAndReportId(any(), any());
        verify(writeRepository, never()).deleteByFirestoreDocumentId(any());
    }

    @Test
    void deleteDoesNotRequireLegacyReportStoragePathAndUsesUidOwnership() {
        when(readRepository.findByUidAndReportId("uid-123", "legacy"))
                .thenReturn(Optional.of(report("legacy", ReportExpectationType.CBC, "PROCESSING", List.of(), List.of())));

        service.deleteReport(PRINCIPAL, "legacy");

        verify(reportFileStorage, never()).deleteOriginal(any());
        verify(insightCleanupRepository).deleteByUidAndReportId("uid-123", "legacy");
        verify(writeRepository).deleteByFirestoreDocumentId("legacy");
    }

    @Test
    void deleteAllowsEveryApiVisibleReportStatus() {
        for (String status : List.of("PROCESSING", "COMPLETED", "FAILED", "UNSUPPORTED")) {
            when(readRepository.findByUidAndReportId("uid-123", "rep-" + status))
                    .thenReturn(Optional.of(report("rep-" + status, ReportExpectationType.CBC, status, List.of(), List.of(),
                            "cbc.pdf", "users/uid-123/reports/rep-" + status + "/original")));

            service.deleteReport(PRINCIPAL, "rep-" + status);

            verify(writeRepository).deleteByFirestoreDocumentId("rep-" + status);
        }
    }

    @Test
    void getReportReturnsNotFoundWhenRepositoryFindsNothingForUid() {
        when(readRepository.findByUidAndReportId("uid-123", "other-report")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getReport(PRINCIPAL, "other-report"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Medical report not found.");
    }

    private Clock fixedClock(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
    }

    private MedicalReportService serviceWithClock(Clock clock) {
        return new MedicalReportService(
                readRepository,
                writeRepository,
                insightCleanupRepository,
                reportFileStorage,
                reportIdGenerator,
                uploadProperties,
                processingLifecycleService,
                processingJob,
                alertIntegrationService,
                clock);
    }

    private ReportProcessingDispatchException busy() {
        return new ReportProcessingDispatchException(30, new org.springframework.core.task.TaskRejectedException("full"));
    }

    private void stubFailedReportRetriedToAttempt(int attempt) {
        when(readRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(report("rep-1",
                ReportExpectationType.CBC, "FAILED", List.of(), List.of(), "cbc.pdf",
                "users/uid-123/reports/rep-1/original")));
        when(writeRepository.retryFailedReport("rep-1", "uid-123", Instant.parse("2026-06-21T10:00:00Z")))
                .thenReturn(new ProcessingAttemptTransition(ProcessingAttemptTransition.Status.STARTED, attempt));
    }

    private void stubSuccessfulUpload() {
        when(reportIdGenerator.generate()).thenReturn("rep-123");
        when(reportFileStorage.storeOriginal(any())).thenReturn(new StoredReportFile(
                "users/uid-123/reports/rep-123/original",
                "cbc.pdf",
                "application/pdf",
                PDF_BYTES));
    }

    private MockMultipartFile file(String fileName, String contentType) {
        return file(fileName, contentType, new byte[0]);
    }

    private MockMultipartFile file(String fileName, String contentType, byte[] content) {
        return new MockMultipartFile("file", fileName, contentType, content);
    }

    private GetMedicalReportResponse getReportWithBiomarkers(BiomarkerDocument... biomarkers) {
        when(readRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(report("rep-1",
                ReportExpectationType.MIXED, "COMPLETED", List.of(DetectedReportType.CBC, DetectedReportType.KFT),
                List.of(biomarkers))));
        return service.getReport(PRINCIPAL, "rep-1");
    }

    private static BiomarkerDocument displayed(String code, DetectedReportType panelType, Integer order) {
        return new BiomarkerDocument(code, code, panelType, 1.0, ValueComparator.EQ, "u", null, null, null, null,
                null, "NORMAL", order);
    }

    private MedicalReportDocument report(
            String reportId,
            ReportExpectationType selectedReportType,
            String status,
            List<DetectedReportType> detectedReportTypes,
            List<BiomarkerDocument> biomarkers
    ) {
        return report(reportId, selectedReportType, status, detectedReportTypes, biomarkers, null, null);
    }

    private MedicalReportDocument report(
            String reportId,
            ReportExpectationType selectedReportType,
            String status,
            List<DetectedReportType> detectedReportTypes,
            List<BiomarkerDocument> biomarkers,
            String fileName,
            String storagePath
    ) {
        return new MedicalReportDocument(
                reportId,
                "uid-123",
                reportId,
                "Report",
                selectedReportType,
                detectedReportTypes,
                status,
                LocalDate.parse("2026-06-20"),
                Instant.parse("2026-06-20T13:25:11Z"),
                null,
                fileName,
                storagePath,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                biomarkers,
                Instant.parse("2026-06-20T13:25:11Z"),
                Instant.parse("2026-06-20T13:25:11Z"));
    }

    private List<String> recordFields(Class<?> recordClass) {
        return Arrays.stream(recordClass.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
    }
}
