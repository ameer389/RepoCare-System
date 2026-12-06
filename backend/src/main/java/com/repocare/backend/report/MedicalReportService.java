package com.repocare.backend.report;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.common.time.RepoCareTime;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReportExpectationType;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import com.repocare.backend.firebase.repository.ProcessingAttemptTransition;
import com.repocare.backend.firebase.repository.ReportInsightCleanupRepository;
import com.repocare.backend.report.dto.BiomarkerResponse;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.report.dto.GetMedicalReportsResponse;
import com.repocare.backend.report.dto.MedicalReportSummaryResponse;
import com.repocare.backend.report.dto.RetryMedicalReportResponse;
import com.repocare.backend.report.dto.UploadMedicalReportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

@Service
public class MedicalReportService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedicalReportService.class);
    /** shared/dto-specs/Medical-Reports/UploadMedicalReportRequest.md: at most 100 characters after trimming. */
    static final int MAX_REPORT_NAME_LENGTH = 100;
    private static final Map<String, String> ALLOWED_CONTENT_TYPES_BY_EXTENSION = Map.of(
            "pdf", "application/pdf",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png");

    private final MedicalReportReadRepository medicalReportReadRepository;
    private final MedicalReportWriteRepository medicalReportWriteRepository;
    private final ReportInsightCleanupRepository reportInsightCleanupRepository;
    private final ReportFileStorage reportFileStorage;
    private final ReportIdGenerator reportIdGenerator;
    private final MedicalReportUploadProperties uploadProperties;
    private final MedicalReportProcessingLifecycleService processingLifecycleService;
    private final MedicalReportProcessingJob processingJob;
    private final MedicalReportAlertIntegrationService alertIntegrationService;
    private final Clock clock;

    @Autowired
    public MedicalReportService(
            MedicalReportReadRepository medicalReportReadRepository,
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportInsightCleanupRepository reportInsightCleanupRepository,
            ReportFileStorage reportFileStorage,
            ReportIdGenerator reportIdGenerator,
            MedicalReportUploadProperties uploadProperties,
            MedicalReportProcessingLifecycleService processingLifecycleService,
            MedicalReportProcessingJob processingJob,
            MedicalReportAlertIntegrationService alertIntegrationService
    ) {
        this(
                medicalReportReadRepository,
                medicalReportWriteRepository,
                reportInsightCleanupRepository,
                reportFileStorage,
                reportIdGenerator,
                uploadProperties,
                processingLifecycleService,
                processingJob,
                alertIntegrationService,
                Clock.systemUTC());
    }

    MedicalReportService(
            MedicalReportReadRepository medicalReportReadRepository,
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportInsightCleanupRepository reportInsightCleanupRepository,
            ReportFileStorage reportFileStorage,
            ReportIdGenerator reportIdGenerator,
            MedicalReportUploadProperties uploadProperties,
            MedicalReportProcessingLifecycleService processingLifecycleService,
            MedicalReportProcessingJob processingJob,
            MedicalReportAlertIntegrationService alertIntegrationService,
            Clock clock
    ) {
        this.medicalReportReadRepository = medicalReportReadRepository;
        this.medicalReportWriteRepository = medicalReportWriteRepository;
        this.reportInsightCleanupRepository = reportInsightCleanupRepository;
        this.reportFileStorage = reportFileStorage;
        this.reportIdGenerator = reportIdGenerator;
        this.uploadProperties = uploadProperties;
        this.processingLifecycleService = processingLifecycleService;
        this.processingJob = processingJob;
        this.alertIntegrationService = alertIntegrationService;
        this.clock = clock;
    }

    public UploadMedicalReportResponse uploadReport(
            AuthenticatedFirebasePrincipal principal,
            List<MultipartFile> files,
            String reportType,
            String reportName,
            String reportDate
    ) {
        ValidatedUploadRequest request = validateUpload(files, reportType, reportName, reportDate);
        String reportId = reportIdGenerator.generate();
        Instant now = Instant.now(clock);
        String storagePath = storagePath(principal.uid(), reportId);
        MedicalReportDocument uploadingReport = new MedicalReportDocument(
                reportId,
                principal.uid(),
                reportId,
                request.reportName(),
                request.selectedReportType(),
                List.of(),
                "UPLOADING",
                request.reportDate(),
                now,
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
                now,
                now);

        medicalReportWriteRepository.create(uploadingReport);

        StoredReportFile storedFile = null;
        try {
            storedFile = reportFileStorage.storeOriginal(new OriginalReportFile(
                    principal.uid(),
                    reportId,
                    request.fileName(),
                    request.contentType(),
                    request.content()));
            medicalReportWriteRepository.markOriginalStoredAndStartProcessing(
                    reportId,
                    storedFile.storagePath(),
                    storedFile.fileName(),
                    1,
                    Instant.now(clock));
        } catch (RuntimeException exception) {
            cleanupFailedUpload(reportId, storedFile, exception);
            throw exception;
        }

        if (!storagePath.equals(storedFile.storagePath())) {
            LOGGER.warn("Stored medical report path differed from expected resource path for report {}.", reportId);
        }
        try {
            dispatchCurrentAttempt(principal.uid(), reportId, reportId, 1);
        } catch (ReportProcessingDispatchException exception) {
            // Executor full: roll the upload back (file and document, no Health Alert) so a 503 leaves nothing behind
            // and a later re-upload does not create a duplicate.
            cleanupFailedUpload(reportId, storedFile, exception);
            throw exception;
        }
        return new UploadMedicalReportResponse(reportId, "PROCESSING");
    }

    public RetryMedicalReportResponse retryReport(AuthenticatedFirebasePrincipal principal, String reportId) {
        MedicalReportDocument report = medicalReportReadRepository.findByUidAndReportId(principal.uid(), reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Medical report not found."));
        ProcessingAttemptTransition transition = medicalReportWriteRepository.retryFailedReport(
                report.firestoreDocumentId(),
                principal.uid(),
                Instant.now(clock));
        if (transition.status() == ProcessingAttemptTransition.Status.NOT_FOUND) {
            throw new ResourceNotFoundException("Medical report not found.");
        }
        if (transition.status() == ProcessingAttemptTransition.Status.INVALID_STATE) {
            throw new MedicalReportValidationException(List.of(
                    new ApiError("status", "Only failed reports can be retried.")));
        }
        runAlertIntegration(
                report.reportId(),
                () -> alertIntegrationService.clearForRetry(principal.uid(), report.reportId()));
        try {
            dispatchCurrentAttempt(
                    principal.uid(), report.firestoreDocumentId(), report.reportId(), transition.processingAttempt());
        } catch (ReportProcessingDispatchException exception) {
            restoreFailedAfterRejectedRetry(
                    principal.uid(), report.firestoreDocumentId(), report.reportId(), transition.processingAttempt());
            throw exception;
        }
        return new RetryMedicalReportResponse(report.reportId(), "PROCESSING");
    }

    public GetMedicalReportsResponse getReports(AuthenticatedFirebasePrincipal principal) {
        List<MedicalReportSummaryResponse> reports = medicalReportReadRepository
                .findByUidOrderByUploadedAtDesc(principal.uid())
                .stream()
                .map(this::toSummaryResponse)
                .toList();
        return new GetMedicalReportsResponse(reports);
    }

    public GetMedicalReportResponse getReport(AuthenticatedFirebasePrincipal principal, String reportId) {
        MedicalReportDocument report = medicalReportReadRepository.findByUidAndReportId(principal.uid(), reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Medical report not found."));
        return toDetailResponse(report);
    }

    public StoredReportFile getReportFile(AuthenticatedFirebasePrincipal principal, String reportId) {
        MedicalReportDocument report = medicalReportReadRepository.findByUidAndReportId(principal.uid(), reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Medical report not found."));
        if (!StringUtils.hasText(report.storagePath())) {
            throw new ReportFileNotFoundException();
        }
        StoredReportFile file = reportFileStorage.loadOriginal(report.storagePath());
        String fileName = StringUtils.hasText(file.fileName()) ? file.fileName() : report.fileName();
        return new StoredReportFile(file.storagePath(), fileName, file.contentType(), file.content());
    }

    public void deleteReport(AuthenticatedFirebasePrincipal principal, String reportId) {
        MedicalReportDocument report = medicalReportReadRepository.findByUidAndReportId(principal.uid(), reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Medical report not found."));
        alertIntegrationService.clearForDeletedReport(principal.uid(), reportId);
        if (StringUtils.hasText(report.storagePath())) {
            reportFileStorage.deleteOriginal(report.storagePath());
        }
        reportInsightCleanupRepository.deleteByUidAndReportId(principal.uid(), reportId);
        medicalReportWriteRepository.deleteByFirestoreDocumentId(report.firestoreDocumentId());
        // A processing attempt that finished between the first cleanup and the document delete may have created an
        // alert; the report is gone now, so later attempts can no longer finalize (guarded writes) and this clears it.
        runAlertIntegration(reportId, () -> alertIntegrationService.clearForDeletedReport(principal.uid(), reportId));
    }

    private MedicalReportSummaryResponse toSummaryResponse(MedicalReportDocument report) {
        return new MedicalReportSummaryResponse(
                report.reportId(),
                report.reportName(),
                enumName(report.selectedReportType()),
                detectedReportTypeNames(report.detectedReportTypes()),
                report.status(),
                report.reportDate(),
                report.uploadedAt());
    }

    private GetMedicalReportResponse toDetailResponse(MedicalReportDocument report) {
        return new GetMedicalReportResponse(
                report.reportId(),
                report.reportName(),
                enumName(report.selectedReportType()),
                detectedReportTypeNames(report.detectedReportTypes()),
                report.status(),
                report.reportDate(),
                report.uploadedAt(),
                report.processedAt(),
                report.biomarkers() == null ? List.of() : report.biomarkers().stream()
                        .sorted(BiomarkerDisplayOrder.COMPARATOR)
                        .map(this::toBiomarkerResponse)
                        .toList());
    }

    private BiomarkerResponse toBiomarkerResponse(BiomarkerDocument biomarker) {
        return new BiomarkerResponse(
                biomarker.code(),
                biomarker.displayName(),
                enumName(biomarker.panelType()),
                biomarker.value(),
                enumName(biomarker.valueComparator()),
                biomarker.unit(),
                biomarker.referenceMin(),
                biomarker.referenceMax(),
                enumName(biomarker.referenceRule()),
                biomarker.flag(),
                biomarker.order());
    }

    private List<String> detectedReportTypeNames(List<DetectedReportType> detectedReportTypes) {
        if (detectedReportTypes == null) {
            return List.of();
        }
        return detectedReportTypes.stream()
                .map(DetectedReportType::name)
                .toList();
    }

    private String enumName(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private ValidatedUploadRequest validateUpload(
            List<MultipartFile> files,
            String reportType,
            String reportName,
            String reportDate
    ) {
        List<ApiError> errors = new ArrayList<>();
        MultipartFile file = validateFilePresence(files, errors);
        ReportExpectationType selectedReportType = validateReportType(reportType, errors);
        LocalDate parsedReportDate = validateReportDate(reportDate, errors);
        String resolvedReportName = validateReportName(reportName, selectedReportType, parsedReportDate, errors);

        if (!errors.isEmpty()) {
            throw new MedicalReportValidationException(errors);
        }
        if (resolvedReportName != null
                && resolvedReportName.codePointCount(0, resolvedReportName.length()) > MAX_REPORT_NAME_LENGTH) {
            throw new MedicalReportUnprocessableException(List.of(new ApiError(
                    "reportName", "Report name must be at most " + MAX_REPORT_NAME_LENGTH + " characters.")));
        }

        byte[] content = readContent(file);
        long maxBytes = uploadProperties.maxFileSize().toBytes();
        if (content.length > maxBytes) {
            throw new MedicalReportPayloadTooLargeException("Uploaded report exceeds the maximum allowed size.");
        }
        String fileName = safeFileName(file.getOriginalFilename());
        String extension = extension(fileName);
        String contentType = normalizedContentType(file.getContentType());
        String expectedContentType = ALLOWED_CONTENT_TYPES_BY_EXTENSION.get(extension);
        if (expectedContentType == null
                || !expectedContentType.equals(contentType)
                || !ReportFileSignatures.matches(contentType, content)) {
            throw new MedicalReportValidationException(List.of(
                    new ApiError("file", "Unsupported file format.")));
        }

        return new ValidatedUploadRequest(
                content,
                fileName,
                contentType,
                selectedReportType,
                resolvedReportName,
                parsedReportDate);
    }

    private MultipartFile validateFilePresence(List<MultipartFile> files, List<ApiError> errors) {
        if (files == null || files.isEmpty()) {
            errors.add(new ApiError("file", "File is required."));
            return null;
        }
        if (files.size() > 1) {
            errors.add(new ApiError("file", "Only one file is allowed."));
            return null;
        }
        MultipartFile file = files.get(0);
        if (file == null || file.isEmpty()) {
            errors.add(new ApiError("file", "File must not be empty."));
            return null;
        }
        return file;
    }

    private ReportExpectationType validateReportType(String reportType, List<ApiError> errors) {
        return ReportExpectationType.fromFirestoreValue(reportType)
                .orElseGet(() -> {
                    errors.add(new ApiError("reportType", "Unsupported report type."));
                    return null;
                });
    }

    private LocalDate validateReportDate(String reportDate, List<ApiError> errors) {
        if (!StringUtils.hasText(reportDate)) {
            errors.add(new ApiError("reportDate", "Report date is required."));
            return null;
        }
        try {
            LocalDate parsed = LocalDate.parse(reportDate);
            if (parsed.isAfter(RepoCareTime.today(clock))) {
                errors.add(new ApiError("reportDate", "Report date must not be in the future."));
            }
            return parsed;
        } catch (DateTimeParseException exception) {
            errors.add(new ApiError("reportDate", "Report date must be a valid date."));
            return null;
        }
    }

    private String validateReportName(
            String reportName,
            ReportExpectationType selectedReportType,
            LocalDate reportDate,
            List<ApiError> errors
    ) {
        if (reportName != null) {
            if (!StringUtils.hasText(reportName)) {
                errors.add(new ApiError("reportName", "Report name must not be blank."));
                return null;
            }
            return reportName.trim();
        }
        if (selectedReportType != null && reportDate != null) {
            return selectedReportType.name() + " - " + reportDate;
        }
        return null;
    }

    private byte[] readContent(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException exception) {
            throw new ReportFileStorageException("Failed to read uploaded medical report file.", exception);
        }
    }

    private String normalizedContentType(String contentType) {
        return contentType == null ? "" : contentType.toLowerCase(Locale.ROOT).trim();
    }

    private String safeFileName(String fileName) {
        String candidate = StringUtils.hasText(fileName) ? fileName.replace('\\', '/') : "medical-report";
        int lastSlash = candidate.lastIndexOf('/');
        if (lastSlash >= 0) {
            candidate = candidate.substring(lastSlash + 1);
        }
        candidate = candidate.replaceAll("[^A-Za-z0-9._-]", "_");
        return StringUtils.hasText(candidate) ? candidate : "medical-report";
    }

    private String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private void cleanupFailedUpload(String reportId, StoredReportFile storedFile, RuntimeException primaryFailure) {
        try {
            if (storedFile != null && StringUtils.hasText(storedFile.storagePath())) {
                reportFileStorage.deleteOriginal(storedFile.storagePath());
            }
        } catch (RuntimeException cleanupFailure) {
            // Class name only: a storage failure message or cause can quote the object path, which contains the uid.
            LOGGER.warn("Failed to clean up stored medical report file after upload failure for report {}: {}",
                    reportId, cleanupFailure.getClass().getName());
        }
        try {
            medicalReportWriteRepository.deleteByFirestoreDocumentId(reportId);
        } catch (RuntimeException cleanupFailure) {
            LOGGER.warn("Failed to clean up medical report document after upload failure for report {}: {}",
                    reportId, cleanupFailure.getClass().getName());
        }
    }

    /**
     * The executor rejected a retry after the report moved to {@code PROCESSING} (attempt N+1) and its failure alert was
     * cleared. Put it back to {@code FAILED} (still retryable) and restore the failure alert. The guarded write only
     * applies while attempt N+1 is still current, so a concurrent delete is not undone. If this write itself fails,
     * stale-processing recovery moves the report to {@code FAILED} later; the client still gets the 503.
     */
    private void restoreFailedAfterRejectedRetry(String uid, String firestoreDocumentId, String reportId, int attempt) {
        boolean restored;
        try {
            restored = medicalReportWriteRepository.markFailedIfCurrentAttempt(
                    firestoreDocumentId, attempt, Instant.now(clock));
        } catch (RuntimeException restoreFailure) {
            LOGGER.warn("Failed to restore FAILED after rejected retry dispatch for report {}: {}",
                    reportId, restoreFailure.getClass().getName());
            return;
        }
        if (restored) {
            runAlertIntegration(reportId, () -> alertIntegrationService.reconcileFailed(uid, reportId));
        }
    }

    private String storagePath(String uid, String reportId) {
        return ReportFileStorage.originalStoragePath(uid, reportId);
    }

    private void dispatchCurrentAttempt(
            String uid,
            String firestoreDocumentId,
            String reportId,
            int processingAttempt
    ) {
        processingLifecycleService.dispatchCurrentAttempt(
                firestoreDocumentId,
                uid,
                reportId,
                processingAttempt,
                () -> processingJob.processCurrentAttempt(firestoreDocumentId, reportId, processingAttempt));
    }

    private void runAlertIntegration(String reportId, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            LOGGER.warn("Health Alert reconciliation failed for medical report {}.", reportId);
        }
    }

    private record ValidatedUploadRequest(
            byte[] content,
            String fileName,
            String contentType,
            ReportExpectationType selectedReportType,
            String reportName,
            LocalDate reportDate
    ) {
    }
}
