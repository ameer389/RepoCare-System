package com.repocare.backend.report;

import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.repository.MedicalReportExtractionMutation;
import com.repocare.backend.firebase.repository.MedicalReportProcessingMutation;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import com.repocare.backend.firebase.repository.HealthProfileRepository;
import com.repocare.backend.report.extraction.DocumentExtractionException;
import com.repocare.backend.report.extraction.DocumentExtractionService;
import com.repocare.backend.report.extraction.ExtractionLimitExceededException;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.MedicalReportExtractionProperties;
import com.repocare.backend.report.parsing.MedicalReportTextNormalizer;
import com.repocare.backend.report.parsing.NormalizedDocument;
import com.repocare.backend.report.parsing.PanelDetectionResult;
import com.repocare.backend.report.parsing.PanelDetector;
import com.repocare.backend.report.parsing.PanelParserRegistry;
import com.repocare.backend.report.parsing.RawBiomarkerCandidate;
import com.repocare.backend.report.rules.BiologicalSex;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.structured.StructuredBiomarkerDocumentMapper;
import com.repocare.backend.report.structured.StructuredReportPipeline;
import com.repocare.backend.report.structured.StructuredReportResult;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class MedicalReportProcessingJob {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedicalReportProcessingJob.class);

    private final MedicalReportReadRepository medicalReportReadRepository;
    private final MedicalReportWriteRepository medicalReportWriteRepository;
    private final ReportFileStorage reportFileStorage;
    private final DocumentExtractionService documentExtractionService;
    private final HealthProfileRepository healthProfileRepository;
    private final MedicalReportTextNormalizer textNormalizer;
    private final PanelDetector panelDetector;
    private final PanelParserRegistry panelParserRegistry;
    private final StructuredReportPipeline structuredReportPipeline;
    private final StructuredBiomarkerDocumentMapper biomarkerDocumentMapper;
    private final MedicalReportExtractionProperties extractionProperties;
    private final MedicalReportAlertIntegrationService alertIntegrationService;
    private final Clock clock;

    @Autowired
    public MedicalReportProcessingJob(
            MedicalReportReadRepository medicalReportReadRepository,
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportFileStorage reportFileStorage,
            DocumentExtractionService documentExtractionService,
            HealthProfileRepository healthProfileRepository,
            MedicalReportExtractionProperties extractionProperties,
            MedicalReportAlertIntegrationService alertIntegrationService
    ) {
        this(
                medicalReportReadRepository,
                medicalReportWriteRepository,
                reportFileStorage,
                documentExtractionService,
                healthProfileRepository,
                new MedicalReportTextNormalizer(),
                new PanelDetector(),
                PanelParserRegistry.v1Default(),
                new StructuredReportPipeline(),
                new StructuredBiomarkerDocumentMapper(),
                extractionProperties,
                alertIntegrationService,
                Clock.systemUTC());
    }

    MedicalReportProcessingJob(
            MedicalReportReadRepository medicalReportReadRepository,
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportFileStorage reportFileStorage,
            DocumentExtractionService documentExtractionService,
            HealthProfileRepository healthProfileRepository,
            MedicalReportTextNormalizer textNormalizer,
            PanelDetector panelDetector,
            PanelParserRegistry panelParserRegistry,
            StructuredReportPipeline structuredReportPipeline,
            StructuredBiomarkerDocumentMapper biomarkerDocumentMapper,
            MedicalReportExtractionProperties extractionProperties,
            MedicalReportAlertIntegrationService alertIntegrationService,
            Clock clock
    ) {
        this.medicalReportReadRepository = medicalReportReadRepository;
        this.medicalReportWriteRepository = medicalReportWriteRepository;
        this.reportFileStorage = reportFileStorage;
        this.documentExtractionService = documentExtractionService;
        this.healthProfileRepository = healthProfileRepository;
        this.textNormalizer = textNormalizer;
        this.panelDetector = panelDetector;
        this.panelParserRegistry = panelParserRegistry;
        this.structuredReportPipeline = structuredReportPipeline;
        this.biomarkerDocumentMapper = biomarkerDocumentMapper;
        this.extractionProperties = extractionProperties;
        this.alertIntegrationService = alertIntegrationService;
        this.clock = clock;
    }

    public void processCurrentAttempt(String firestoreDocumentId, String reportId, int processingAttempt) {
        MedicalReportDocument report = null;
        try {
            report = medicalReportReadRepository.findByFirestoreDocumentId(firestoreDocumentId)
                    .orElse(null);
            if (report == null) {
                return;
            }
            if (!StringUtils.hasText(report.storagePath())) {
                throw new ReportFileNotFoundException();
            }

            StoredReportFile originalFile = reportFileStorage.loadOriginal(report.storagePath());
            ExtractedDocument extractedDocument = documentExtractionService.extract(originalFile);
            validateRawTextSize(extractedDocument.text());

            Instant now = Instant.now(clock);
            boolean extractionCheckpointApplied = medicalReportWriteRepository.applyExtractionMutationIfCurrentAttempt(
                    firestoreDocumentId,
                    processingAttempt,
                    MedicalReportExtractionMutation.builder()
                            .rawExtractedText(extractedDocument.text())
                            .extractionSource(extractedDocument.source())
                            .ocrProvider(extractedDocument.providerName())
                            .ocrProviderVersion(extractedDocument.providerVersion())
                            .extractionVersion(extractionProperties.extractionVersion())
                            .updatedAt(now)
                            .build());
            if (!extractionCheckpointApplied) {
                return;
            }

            NormalizedDocument normalizedDocument = textNormalizer.normalize(extractedDocument);
            PanelDetectionResult detectionResult = panelDetector.detect(normalizedDocument);
            if (detectionResult.detectedPanelTypes().isEmpty()) {
                boolean applied = medicalReportWriteRepository.applyFinalProcessingMutationIfCurrentAttempt(
                        firestoreDocumentId,
                        processingAttempt,
                        MedicalReportProcessingMutation.builder()
                                .status("UNSUPPORTED")
                                .processedAt(now)
                                .updatedAt(now)
                                .detectedReportTypes(List.of())
                                .biomarkers(List.of())
                                .build());
                if (applied) {
                    MedicalReportDocument finalizedReport = report;
                    runAlertIntegration(
                            reportId,
                            () -> alertIntegrationService.reconcileUnsupported(finalizedReport.uid(), reportId));
                }
                return;
            }

            List<RawBiomarkerCandidate> rawCandidates = panelParserRegistry.parseDetectedPanels(normalizedDocument, detectionResult);
            StructuredReportResult structuredResult = structuredReportPipeline.structure(
                    rawCandidates,
                    detectionResult.detectedPanelTypes(),
                    demographicContext(report.uid()));
            if (!structuredResult.hasUsableSupportedEvidence()) {
                logFailure(reportId, "NO_USABLE_VALUES");
                markFailedAndReconcile(report, firestoreDocumentId, reportId, processingAttempt, now);
                return;
            }

            List<BiomarkerDocument> biomarkers = biomarkerDocumentMapper.toDocuments(structuredResult);
            boolean applied = medicalReportWriteRepository.applyFinalProcessingMutationIfCurrentAttempt(
                    firestoreDocumentId,
                    processingAttempt,
                    MedicalReportProcessingMutation.builder()
                            .status("COMPLETED")
                            .processedAt(now)
                            .updatedAt(now)
                            .detectedReportTypes(structuredResult.detectedReportTypes())
                            .biomarkers(biomarkers)
                            .build());
            if (applied) {
                MedicalReportDocument finalizedReport = report;
                runAlertIntegration(
                        reportId,
                        () -> alertIntegrationService.reconcileCompleted(
                                finalizedReport.uid(), reportId, biomarkers));
            }
        } catch (RuntimeException | StackOverflowError exception) {
            // StackOverflowError: a hostile or deeply nested uploaded PDF can overflow the parser stack. Without this
            // catch the attempt would stay PROCESSING until the next restart's stale recovery.
            logFailure(reportId, failureCategory(exception));
            markFailedAndReconcile(
                    report, firestoreDocumentId, reportId, processingAttempt, Instant.now(clock));
        }
    }

    private void markFailedAndReconcile(
            MedicalReportDocument report,
            String firestoreDocumentId,
            String reportId,
            int processingAttempt,
            Instant now
    ) {
        boolean applied = medicalReportWriteRepository.markFailedIfCurrentAttempt(
                firestoreDocumentId,
                processingAttempt,
                now);
        if (applied && report != null) {
            runAlertIntegration(reportId, () -> alertIntegrationService.reconcileFailed(report.uid(), reportId));
        }
    }

    /**
     * One WARN per failed attempt with a fixed category and the opaque report id only: never the exception message,
     * which can carry extracted text, file names or provider details (docs/CODE_CONVENTIONS.md, Logging).
     */
    private void logFailure(String reportId, String category) {
        LOGGER.warn("Medical report processing failed for report {}: category={}", reportId, category);
    }

    static String failureCategory(Throwable failure) {
        if (failure instanceof ExtractionLimitExceededException) {
            return "LIMIT_EXCEEDED";
        }
        if (failure instanceof DocumentExtractionException) {
            return "EXTRACTION";
        }
        if (failure instanceof ReportFileNotFoundException) {
            return "FILE_MISSING";
        }
        if (failure instanceof ReportFileStorageException) {
            return "STORAGE";
        }
        if (failure instanceof FirestorePersistenceException) {
            return "PERSISTENCE";
        }
        if (failure instanceof StackOverflowError) {
            return "STACK_OVERFLOW";
        }
        return "UNEXPECTED";
    }

    private void runAlertIntegration(String reportId, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            LOGGER.warn("Health Alert integration failed after medical report finalization for report {}.", reportId);
        }
    }

    private DemographicContext demographicContext(String uid) {
        try {
            return healthProfileRepository.findByUid(uid)
                    .map(this::demographicContext)
                    .orElseGet(() -> new DemographicContext(null, null));
        } catch (RuntimeException exception) {
            return new DemographicContext(null, null);
        }
    }

    private DemographicContext demographicContext(HealthProfileDocument profile) {
        return new DemographicContext(profile.getAge(), biologicalSex(profile.getGender()));
    }

    private BiologicalSex biologicalSex(String gender) {
        if ("MALE".equalsIgnoreCase(gender)) {
            return BiologicalSex.MALE;
        }
        if ("FEMALE".equalsIgnoreCase(gender)) {
            return BiologicalSex.FEMALE;
        }
        return null;
    }

    private void validateRawTextSize(String rawText) {
        int rawTextBytes = rawText == null ? 0 : rawText.getBytes(StandardCharsets.UTF_8).length;
        if (rawTextBytes > extractionProperties.maxPersistedRawTextUtf8Bytes()) {
            throw new DocumentExtractionException("Extracted medical report text exceeds the persistence size limit.");
        }
    }
}
