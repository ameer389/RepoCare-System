package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ReportExpectationType;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.HealthProfileRepository;
import com.repocare.backend.firebase.repository.MedicalReportExtractionMutation;
import com.repocare.backend.firebase.repository.MedicalReportProcessingMutation;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import com.repocare.backend.report.extraction.DocumentExtractionException;
import com.repocare.backend.report.extraction.DocumentExtractionService;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import com.repocare.backend.report.extraction.MedicalReportExtractionProperties;
import com.repocare.backend.report.extraction.NativePdfTextExtractor;
import com.repocare.backend.report.extraction.NativeTextQualityGate;
import com.repocare.backend.report.extraction.OcrProvider;
import com.repocare.backend.report.parsing.MedicalReportTextNormalizer;
import com.repocare.backend.report.parsing.PanelParser;
import com.repocare.backend.report.parsing.PanelParserRegistry;
import com.repocare.backend.report.structured.StructuredBiomarkerDocumentMapper;
import com.repocare.backend.report.structured.StructuredReportPipeline;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

@ExtendWith(OutputCaptureExtension.class)
class MedicalReportProcessingJobTests {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-21T10:00:00Z"), ZoneOffset.UTC);

    private final MedicalReportReadRepository readRepository = mock(MedicalReportReadRepository.class);
    private final MedicalReportWriteRepository writeRepository = mock(MedicalReportWriteRepository.class);
    private final ReportFileStorage reportFileStorage = mock(ReportFileStorage.class);
    private final DocumentExtractionService documentExtractionService = mock(DocumentExtractionService.class);
    private final HealthProfileRepository healthProfileRepository = mock(HealthProfileRepository.class);
    private final MedicalReportAlertIntegrationService alertIntegrationService =
            mock(MedicalReportAlertIntegrationService.class);

    @Test
    void supportedCbcExtractionDetectsParsesStructuresAndGuardedlyCompletes() {
        arrangeSuccessfulExtraction("CBC\nHGB 14.2 g/dL 13 - 17", ReportExpectationType.CBC);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        verify(writeRepository).applyExtractionMutationIfCurrentAttempt(eq("rep-1"), eq(1), any(MedicalReportExtractionMutation.class));
        Map<String, Object> updates = finalMutation();
        assertThat(updates).containsEntry("status", "COMPLETED");
        assertThat(updates).containsEntry("processedAt", Instant.parse("2026-06-21T10:00:00Z"));
        assertThat(updates).containsEntry("detectedReportTypes", List.of(DetectedReportType.CBC));
        List<BiomarkerDocument> biomarkers = biomarkers(updates);
        assertThat(biomarkers).hasSize(23);
        BiomarkerDocument hgb = biomarker(biomarkers, "HGB");
        assertThat(hgb.panelType()).isEqualTo(DetectedReportType.CBC);
        assertThat(hgb.value()).isEqualTo(14.2);
        assertThat(hgb.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(hgb.unit()).isEqualTo("g/dL");
        assertThat(hgb.referenceMin()).isEqualTo(13.0);
        assertThat(hgb.referenceMax()).isEqualTo(17.0);
        assertThat(hgb.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(hgb.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(hgb.flag()).isEqualTo("NORMAL");
        assertThat(hgb.order()).isEqualTo(1);
        verify(writeRepository, never()).markFailedIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void successfulOcrExtractionMetadataPersistsThroughGuardedExtractionMutation() {
        StoredReportFile file = new StoredReportFile("users/uid/reports/rep-1/original", "scan.pdf", "application/pdf", "pdf".getBytes());
        when(readRepository.findByFirestoreDocumentId("rep-1")).thenReturn(Optional.of(report("PROCESSING", ReportExpectationType.CBC)));
        when(reportFileStorage.loadOriginal(file.storagePath())).thenReturn(file);
        when(documentExtractionService.extract(file)).thenReturn(document(
                "CBC\nHGB 14.2 g/dL 13 - 17",
                ExtractionSource.OCR,
                "Google Document AI",
                "pretrained-ocr-v2.1-2024-08-07"));
        when(writeRepository.applyExtractionMutationIfCurrentAttempt(eq("rep-1"), eq(1), any())).thenReturn(true);
        when(writeRepository.applyFinalProcessingMutationIfCurrentAttempt(eq("rep-1"), eq(1), any())).thenReturn(true);
        when(healthProfileRepository.findByUid("uid")).thenReturn(Optional.empty());

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        Map<String, Object> extractionUpdates = extractionMutation();
        assertThat(extractionUpdates).containsEntry("rawExtractedText", "CBC\nHGB 14.2 g/dL 13 - 17");
        assertThat(extractionUpdates).containsEntry("extractionSource", "OCR");
        assertThat(extractionUpdates).containsEntry("ocrProvider", "Google Document AI");
        assertThat(extractionUpdates).containsEntry("ocrProviderVersion", "pretrained-ocr-v2.1-2024-08-07");
        assertThat(extractionUpdates).containsEntry("extractionVersion", "medical-reports-extraction-v1");
        assertThat(finalMutation()).containsEntry("status", "COMPLETED");
    }

    @Test
    void supportsAllFivePanelsThroughTheSameOrchestrationPath() {
        assertCompletes(ReportExpectationType.LFT, "LFT\nALT 31 U/L <55", DetectedReportType.LFT, "ALT");
        assertCompletes(ReportExpectationType.KFT, "KFT\nCreatinine 0.9 mg/dL 0.7 - 1.3", DetectedReportType.KFT, "CREATININE");
        assertCompletes(ReportExpectationType.LIPID_PROFILE, "Lipid Profile\nTC 182 mg/dL\nHDL 51 mg/dL", DetectedReportType.LIPID_PROFILE, "TOTAL_CHOLESTEROL");
        assertCompletes(ReportExpectationType.BLOOD_GLUCOSE, "FBS 110 mg/dL", DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING");
    }

    @Test
    void realPdfBoxBloodGlucoseExtractionCompletesWithFastingAndPostprandialSchema() {
        arrangeSuccessfulExtraction("""
                REPORT ON BLOOD SUGAR ESTIMATION
                FASTING SUGAR
                90Blood Sugar 70 - 110 mg / dl 70 - 110 mg %
                Present (+)Urine Sugar
                Present ++Urine Acetone
                2 HRS AFTER LUNCH
                120Blood Sugar 70 - 140 mg / dl < 140 mg %
                AbsentUrine Sugar
                AbsentUrine Acetone
                """, ReportExpectationType.BLOOD_GLUCOSE);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        Map<String, Object> updates = finalMutation();
        assertThat(updates).containsEntry("status", "COMPLETED");
        assertThat(updates).containsEntry("detectedReportTypes", List.of(DetectedReportType.BLOOD_GLUCOSE));
        List<BiomarkerDocument> biomarkers = biomarkers(updates);
        assertThat(biomarkers).hasSize(5);

        BiomarkerDocument fasting = biomarker(biomarkers, "GLUCOSE_FASTING");
        assertThat(fasting.value()).isEqualTo(90.0);
        assertThat(fasting.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(fasting.unit()).isEqualTo("mg/dL");
        assertThat(fasting.referenceMin()).isEqualTo(70.0);
        assertThat(fasting.referenceMax()).isEqualTo(110.0);
        assertThat(fasting.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(fasting.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(fasting.flag()).isEqualTo("NORMAL");

        BiomarkerDocument postprandial = biomarker(biomarkers, "GLUCOSE_POSTPRANDIAL_2H");
        assertThat(postprandial.value()).isEqualTo(120.0);
        assertThat(postprandial.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(postprandial.unit()).isEqualTo("mg/dL");
        assertThat(postprandial.referenceMin()).isEqualTo(70.0);
        assertThat(postprandial.referenceMax()).isEqualTo(140.0);
        assertThat(postprandial.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(postprandial.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(postprandial.flag()).isEqualTo("NORMAL");

        assertThat(biomarker(biomarkers, "GLUCOSE_RANDOM").value()).isNull();
        assertThat(biomarker(biomarkers, "GLUCOSE_UNSPECIFIED").value()).isNull();
        assertThat(biomarker(biomarkers, "HBA1C").value()).isNull();
    }

    @Test
    void realPdfBoxRandomBloodGlucoseMgPercentExtractionCompletesWithRandomSchemaOnly() {
        arrangeSuccessfulExtraction("""
                BLOOD
                85Random Blood Sugar  mg % 70 - 140 mg %
                AbsentUrine Sugar
                No sampleUrine Acetone
                """, ReportExpectationType.BLOOD_GLUCOSE);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        Map<String, Object> updates = finalMutation();
        assertThat(updates).containsEntry("status", "COMPLETED");
        assertThat(updates).containsEntry("detectedReportTypes", List.of(DetectedReportType.BLOOD_GLUCOSE));
        List<BiomarkerDocument> biomarkers = biomarkers(updates);
        assertThat(biomarkers).hasSize(5);

        BiomarkerDocument random = biomarker(biomarkers, "GLUCOSE_RANDOM");
        assertThat(random.value()).isEqualTo(85.0);
        assertThat(random.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(random.unit()).isEqualTo("mg/dL");
        assertThat(random.referenceMin()).isEqualTo(70.0);
        assertThat(random.referenceMax()).isEqualTo(140.0);
        assertThat(random.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(random.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(random.flag()).isEqualTo("NORMAL");

        assertThat(biomarker(biomarkers, "GLUCOSE_FASTING").value()).isNull();
        assertThat(biomarker(biomarkers, "GLUCOSE_UNSPECIFIED").value()).isNull();
        assertThat(biomarker(biomarkers, "HBA1C").value()).isNull();
        assertThat(biomarker(biomarkers, "GLUCOSE_POSTPRANDIAL_2H").value()).isNull();
    }

    @Test
    void mixedPhysicalReportPersistsFlatOrderedDetectedPanelsAndBiomarkers() {
        arrangeSuccessfulExtraction("""
                CBC
                HGB 14.2 g/dL 13 - 17
                LFT
                ALT 31 U/L <55
                """, ReportExpectationType.MIXED);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        Map<String, Object> updates = finalMutation();
        assertThat(updates).containsEntry("status", "COMPLETED");
        assertThat(updates).containsEntry("detectedReportTypes", List.of(DetectedReportType.CBC, DetectedReportType.LFT));
        List<BiomarkerDocument> biomarkers = biomarkers(updates);
        assertThat(biomarkers).hasSize(35);
        assertThat(biomarkers.get(0).panelType()).isEqualTo(DetectedReportType.CBC);
        assertThat(biomarkers.get(22).panelType()).isEqualTo(DetectedReportType.CBC);
        assertThat(biomarkers.get(23).panelType()).isEqualTo(DetectedReportType.LFT);
        assertThat(biomarkers).noneMatch(biomarker -> "MIXED".equals(biomarker.panelType().name()));
    }

    @Test
    void selectedTypeMismatchAndMixedExpectationDoNotPreventCompletion() {
        arrangeSuccessfulExtraction("LFT\nALT 31 U/L <55", ReportExpectationType.CBC);
        job().processCurrentAttempt("rep-1", "rep-1", 1);
        assertThat(finalMutation()).containsEntry("status", "COMPLETED")
                .containsEntry("detectedReportTypes", List.of(DetectedReportType.LFT));

        resetProcessingMocks();
        arrangeSuccessfulExtraction("CBC\nHGB 14.2 g/dL 13 - 17", ReportExpectationType.MIXED);
        job().processCurrentAttempt("rep-1", "rep-1", 1);
        assertThat(finalMutation()).containsEntry("status", "COMPLETED")
                .containsEntry("detectedReportTypes", List.of(DetectedReportType.CBC));
    }

    @Test
    void zeroDetectedSupportedPanelsFinalizesUnsupported() {
        arrangeSuccessfulExtraction("Thyroid Profile\nTSH 2.1 uIU/mL", ReportExpectationType.CBC);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        Map<String, Object> updates = finalMutation();
        assertThat(updates).containsEntry("status", "UNSUPPORTED");
        assertThat(updates).containsEntry("detectedReportTypes", List.of());
        assertThat(updates).containsEntry("biomarkers", List.of());
        verify(writeRepository, never()).markFailedIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
        verify(alertIntegrationService).reconcileUnsupported("uid", "rep-1");
    }

    @Test
    void completedCurrentAttemptReconcilesAlertsOnlyAfterAcceptedFinalMutation() {
        arrangeSuccessfulExtraction("CBC\nHGB 18.2 g/dL 13 - 17", ReportExpectationType.CBC);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<BiomarkerDocument>> biomarkersCaptor = ArgumentCaptor.forClass(List.class);
        verify(writeRepository).applyFinalProcessingMutationIfCurrentAttempt(eq("rep-1"), eq(1), any());
        verify(alertIntegrationService).reconcileCompleted(eq("uid"), eq("rep-1"), biomarkersCaptor.capture());
        assertThat(biomarker(biomarkersCaptor.getValue(), "HGB").flag()).isEqualTo("HIGH");
    }

    @Test
    void negativeHemoglobinIsStoredEmptyWithoutFlagSoItCannotRaiseAnAbnormalAlert() {
        arrangeSuccessfulExtraction(
                "CBC\nHemoglobin : -13.5 g/dL 13.0-17.0\nWBC 6.1 10^3/uL 4.0-11.0", ReportExpectationType.CBC);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<BiomarkerDocument>> biomarkersCaptor = ArgumentCaptor.forClass(List.class);
        verify(alertIntegrationService).reconcileCompleted(eq("uid"), eq("rep-1"), biomarkersCaptor.capture());
        BiomarkerDocument hemoglobin = biomarker(biomarkersCaptor.getValue(), "HGB");
        assertThat(hemoglobin.value()).isNull();
        assertThat(hemoglobin.valueComparator()).isNull();
        assertThat(hemoglobin.flag()).isNull();
        assertThat(biomarker(biomarkersCaptor.getValue(), "WBC").value()).isEqualTo(6.1);
        assertThat(new MedicalReportAlertIntegrationService(null, null)
                .countDistinctAbnormalCodes(biomarkersCaptor.getValue())).isZero();
    }

    @Test
    void rejectedCompletedFinalMutationDoesNotReconcileAlerts() {
        arrangeSuccessfulExtraction("CBC\nHGB 18.2 g/dL 13 - 17", ReportExpectationType.CBC);
        when(writeRepository.applyFinalProcessingMutationIfCurrentAttempt(eq("rep-1"), eq(1), any()))
                .thenReturn(false);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        verifyNoInteractions(alertIntegrationService);
    }

    @Test
    void rejectedUnsupportedFinalMutationDoesNotReconcileAlerts() {
        arrangeSuccessfulExtraction("Thyroid Profile\nTSH 2.1 uIU/mL", ReportExpectationType.CBC);
        when(writeRepository.applyFinalProcessingMutationIfCurrentAttempt(eq("rep-1"), eq(1), any()))
                .thenReturn(false);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        verifyNoInteractions(alertIntegrationService);
    }

    @Test
    void failedCurrentAttemptReconcilesFailureButRejectedStaleFailureDoesNot() {
        StoredReportFile file = new StoredReportFile(
                "users/uid/reports/rep-1/original", "scan.pdf", "application/pdf", "pdf".getBytes());
        when(readRepository.findByFirestoreDocumentId("rep-1"))
                .thenReturn(Optional.of(report("PROCESSING", ReportExpectationType.CBC)));
        when(reportFileStorage.loadOriginal(file.storagePath())).thenReturn(file);
        when(documentExtractionService.extract(file)).thenThrow(new DocumentExtractionException("OCR unavailable"));
        when(writeRepository.markFailedIfCurrentAttempt("rep-1", 3, CLOCK.instant()))
                .thenReturn(true, false);

        job().processCurrentAttempt("rep-1", "rep-1", 3);
        verify(alertIntegrationService).reconcileFailed("uid", "rep-1");

        org.mockito.Mockito.clearInvocations(alertIntegrationService);
        job().processCurrentAttempt("rep-1", "rep-1", 3);
        verifyNoInteractions(alertIntegrationService);
    }

    @Test
    void alertFailureAfterCompletedMutationCannotMarkReportFailed() {
        arrangeSuccessfulExtraction("CBC\nHGB 18.2 g/dL 13 - 17", ReportExpectationType.CBC);
        doThrow(new RuntimeException("alerts unavailable"))
                .when(alertIntegrationService)
                .reconcileCompleted(eq("uid"), eq("rep-1"), any());

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        verify(writeRepository).applyFinalProcessingMutationIfCurrentAttempt(eq("rep-1"), eq(1), any());
        verify(writeRepository, never()).markFailedIfCurrentAttempt(any(), anyInt(), any());
    }

    @Test
    void detectedSupportedPanelWithNoUsableStructuredMeasurementsFails() {
        arrangeSuccessfulExtraction("CBC\nHGB 14.2 kg", ReportExpectationType.CBC);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        verify(writeRepository).markFailedIfCurrentAttempt("rep-1", 1, Instant.parse("2026-06-21T10:00:00Z"));
        verify(writeRepository, never()).applyFinalProcessingMutationIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void partiallyUsableDetectedPanelStillCompletes() {
        arrangeSuccessfulExtraction("""
                CBC
                HGB 14.2 kg
                WBC 5.1 10^3/uL
                """, ReportExpectationType.CBC);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        Map<String, Object> updates = finalMutation();
        assertThat(updates).containsEntry("status", "COMPLETED");
        List<BiomarkerDocument> biomarkers = biomarkers(updates);
        assertThat(biomarker(biomarkers, "HGB").value()).isNull();
        assertThat(biomarker(biomarkers, "WBC").value()).isEqualTo(5.1);
    }

    @Test
    void parserFailureGuardedlyMarksCurrentAttemptFailed() {
        arrangeSuccessfulExtraction("CBC\nHGB 14.2 g/dL", ReportExpectationType.CBC);

        jobWithParserRegistry(new PanelParserRegistry(List.of(new PanelParser() {
            @Override
            public DetectedReportType panelType() {
                return DetectedReportType.CBC;
            }

            @Override
            public List<com.repocare.backend.report.parsing.RawBiomarkerCandidate> parse(
                    com.repocare.backend.report.parsing.NormalizedDocument document,
                    com.repocare.backend.report.parsing.PanelDetectionResult detectionResult
            ) {
                throw new IllegalStateException("parser failed");
            }
        }))).processCurrentAttempt("rep-1", "rep-1", 1);

        verify(writeRepository).markFailedIfCurrentAttempt("rep-1", 1, Instant.parse("2026-06-21T10:00:00Z"));
    }

    @Test
    void phase7FailureGuardedlyMarksCurrentAttemptFailed() {
        arrangeSuccessfulExtraction("CBC\nHGB 14.2 g/dL", ReportExpectationType.CBC);

        jobWithStructuredPipeline(null).processCurrentAttempt("rep-1", "rep-1", 1);

        verify(writeRepository).markFailedIfCurrentAttempt("rep-1", 1, Instant.parse("2026-06-21T10:00:00Z"));
    }

    @Test
    void missingDemographicsDoNotFailProcessingAndMayLeaveFallbackUnavailable() {
        arrangeSuccessfulExtraction("Lipid Profile\nHDL 51 mg/dL", ReportExpectationType.LIPID_PROFILE);
        when(healthProfileRepository.findByUid("uid")).thenReturn(Optional.empty());

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        Map<String, Object> updates = finalMutation();
        BiomarkerDocument hdl = biomarker(biomarkers(updates), "HDL_C");
        assertThat(updates).containsEntry("status", "COMPLETED");
        assertThat(hdl.referenceRule()).isEqualTo(ReferenceRule.NONE);
        assertThat(hdl.referenceSource()).isEqualTo(ReferenceSource.NONE);
        assertThat(hdl.flag()).isNull();
    }

    @Test
    void profileReadFailureUsesEmptyDemographicsAndDoesNotFailOtherwiseSafeReport() {
        arrangeSuccessfulExtraction("CBC\nHGB 14.2 g/dL 13 - 17", ReportExpectationType.CBC);
        when(healthProfileRepository.findByUid("uid")).thenThrow(new RuntimeException("profile read failed"));

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        Map<String, Object> updates = finalMutation();
        BiomarkerDocument hgb = biomarker(biomarkers(updates), "HGB");
        assertThat(updates).containsEntry("status", "COMPLETED");
        assertThat(hgb.value()).isEqualTo(14.2);
        assertThat(hgb.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(hgb.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(hgb.flag()).isEqualTo("NORMAL");
        verify(writeRepository, never()).markFailedIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void rejectedExtractionCheckpointDoesNotFinalizeOrRecreate() {
        StoredReportFile file = new StoredReportFile("users/uid/reports/rep-1/original", "cbc.pdf", "application/pdf", "pdf".getBytes());
        when(readRepository.findByFirestoreDocumentId("rep-1")).thenReturn(Optional.of(report("PROCESSING", ReportExpectationType.CBC)));
        when(reportFileStorage.loadOriginal(file.storagePath())).thenReturn(file);
        when(documentExtractionService.extract(file)).thenReturn(document("CBC\nHGB 14.2 g/dL", ExtractionSource.NATIVE_PDF, "PDFBox", "3.0.8"));
        when(writeRepository.applyExtractionMutationIfCurrentAttempt(eq("rep-1"), eq(1), any())).thenReturn(false);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        verify(writeRepository).applyExtractionMutationIfCurrentAttempt(eq("rep-1"), eq(1), any());
        verify(writeRepository, never()).applyFinalProcessingMutationIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
        verify(writeRepository, never()).markFailedIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
        verify(writeRepository, never()).deleteByFirestoreDocumentId(any());
    }

    @Test
    void rejectedFinalMutationDoesNotRetryUnguardedWrite() {
        arrangeSuccessfulExtraction("CBC\nHGB 14.2 g/dL", ReportExpectationType.CBC);
        when(writeRepository.applyFinalProcessingMutationIfCurrentAttempt(eq("rep-1"), eq(1), any())).thenReturn(false);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        verify(writeRepository).applyFinalProcessingMutationIfCurrentAttempt(eq("rep-1"), eq(1), any());
        verify(writeRepository, never()).deleteByFirestoreDocumentId(any());
        verify(writeRepository, never()).create(any());
    }

    @Test
    void extractionFailureAndOcrUnavailableGuardedlyMarkCurrentAttemptFailed() {
        StoredReportFile file = new StoredReportFile("users/uid/reports/rep-1/original", "scan.pdf", "application/pdf", "pdf".getBytes());
        when(readRepository.findByFirestoreDocumentId("rep-1")).thenReturn(Optional.of(report("PROCESSING", ReportExpectationType.CBC)));
        when(reportFileStorage.loadOriginal(file.storagePath())).thenReturn(file);
        when(documentExtractionService.extract(file)).thenThrow(new DocumentExtractionException("OCR unavailable"));

        job().processCurrentAttempt("rep-1", "rep-1", 3);

        verify(writeRepository).markFailedIfCurrentAttempt("rep-1", 3, Instant.parse("2026-06-21T10:00:00Z"));
        verify(writeRepository, never()).applyExtractionMutationIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void stackOverflowWhileExtractingGuardedlyMarksCurrentAttemptFailedInsteadOfLeavingItProcessing() {
        StoredReportFile file = new StoredReportFile("users/uid/reports/rep-1/original", "nested.pdf", "application/pdf", "pdf".getBytes());
        when(readRepository.findByFirestoreDocumentId("rep-1")).thenReturn(Optional.of(report("PROCESSING", ReportExpectationType.CBC)));
        when(reportFileStorage.loadOriginal(file.storagePath())).thenReturn(file);
        when(documentExtractionService.extract(file)).thenThrow(new StackOverflowError());
        when(writeRepository.markFailedIfCurrentAttempt("rep-1", 3, Instant.parse("2026-06-21T10:00:00Z"))).thenReturn(true);

        job().processCurrentAttempt("rep-1", "rep-1", 3);

        verify(writeRepository).markFailedIfCurrentAttempt("rep-1", 3, Instant.parse("2026-06-21T10:00:00Z"));
        verify(alertIntegrationService).reconcileFailed("uid", "rep-1");
        verify(writeRepository, never()).applyExtractionMutationIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
        verify(writeRepository, never()).applyFinalProcessingMutationIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void processingFailureIsLoggedAsACategoryWithoutExceptionText(CapturedOutput output) {
        StoredReportFile file = new StoredReportFile("users/uid/reports/rep-1/original", "scan.pdf", "application/pdf", "pdf".getBytes());
        when(readRepository.findByFirestoreDocumentId("rep-1")).thenReturn(Optional.of(report("PROCESSING", ReportExpectationType.CBC)));
        when(reportFileStorage.loadOriginal(file.storagePath())).thenReturn(file);
        when(documentExtractionService.extract(file))
                .thenThrow(new DocumentExtractionException("OCR failed near 'Hemoglobin 13.5 g/dL' in scan.pdf"));

        job().processCurrentAttempt("rep-1", "rep-1", 3);

        assertThat(output).contains("Medical report processing failed for report rep-1: category=EXTRACTION");
        assertThat(output).doesNotContain("Hemoglobin", "13.5", "scan.pdf", "OCR failed near");
    }

    @Test
    void failureCategoriesAreFixedNamesPerFailureKind() {
        assertThat(MedicalReportProcessingJob.failureCategory(
                new com.repocare.backend.report.extraction.ExtractionLimitExceededException("x"))).isEqualTo("LIMIT_EXCEEDED");
        assertThat(MedicalReportProcessingJob.failureCategory(new DocumentExtractionException("x"))).isEqualTo("EXTRACTION");
        assertThat(MedicalReportProcessingJob.failureCategory(new ReportFileNotFoundException())).isEqualTo("FILE_MISSING");
        assertThat(MedicalReportProcessingJob.failureCategory(new ReportFileStorageException("x"))).isEqualTo("STORAGE");
        assertThat(MedicalReportProcessingJob.failureCategory(
                new com.repocare.backend.firebase.FirestorePersistenceException("x"))).isEqualTo("PERSISTENCE");
        assertThat(MedicalReportProcessingJob.failureCategory(new StackOverflowError())).isEqualTo("STACK_OVERFLOW");
        assertThat(MedicalReportProcessingJob.failureCategory(new IllegalStateException("x"))).isEqualTo("UNEXPECTED");
    }

    @Test
    void invalidOcrSourceGuardedlyMarksCurrentAttemptFailedWithoutPersistingExtraction() {
        StoredReportFile file = new StoredReportFile("users/uid/reports/rep-1/original", "scan.png", "image/png", "image".getBytes());
        NativePdfTextExtractor nativePdfTextExtractor = mock(NativePdfTextExtractor.class);
        NativeTextQualityGate nativeTextQualityGate = mock(NativeTextQualityGate.class);
        OcrProvider ocrProvider = mock(OcrProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<OcrProvider> ocrProviderObjectProvider = mock(ObjectProvider.class);
        when(ocrProviderObjectProvider.getIfAvailable()).thenReturn(ocrProvider);
        DocumentExtractionService extractionService = new DocumentExtractionService(
                nativePdfTextExtractor,
                nativeTextQualityGate,
                ocrProviderObjectProvider);
        when(readRepository.findByFirestoreDocumentId("rep-1")).thenReturn(Optional.of(report("PROCESSING", ReportExpectationType.CBC)));
        when(reportFileStorage.loadOriginal(file.storagePath())).thenReturn(file);
        when(ocrProvider.extract(any())).thenReturn(document("ocr extracted text", ExtractionSource.NATIVE_PDF, "bad-ocr", "v1"));

        jobWithExtractionService(extractionService).processCurrentAttempt("rep-1", "rep-1", 3);

        verify(writeRepository).markFailedIfCurrentAttempt("rep-1", 3, Instant.parse("2026-06-21T10:00:00Z"));
        verify(writeRepository, never()).applyExtractionMutationIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
        verify(writeRepository, never()).applyFinalProcessingMutationIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void missingReportDoesNotRecreateOrMarkFailure() {
        when(readRepository.findByFirestoreDocumentId("rep-1")).thenReturn(Optional.empty());

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        verify(writeRepository, never()).applyExtractionMutationIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
        verify(writeRepository, never()).markFailedIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void rawTextExceedingConfiguredUtf8LimitFailsWithoutTruncation() {
        StoredReportFile file = new StoredReportFile("users/uid/reports/rep-1/original", "cbc.pdf", "application/pdf", "pdf".getBytes());
        when(readRepository.findByFirestoreDocumentId("rep-1")).thenReturn(Optional.of(report("PROCESSING", ReportExpectationType.CBC)));
        when(reportFileStorage.loadOriginal(file.storagePath())).thenReturn(file);
        when(documentExtractionService.extract(file)).thenReturn(document("abcdef", ExtractionSource.NATIVE_PDF, "PDFBox", "3.0.8"));

        jobWithLimit(5).processCurrentAttempt("rep-1", "rep-1", 1);

        verify(writeRepository).markFailedIfCurrentAttempt("rep-1", 1, Instant.parse("2026-06-21T10:00:00Z"));
        verify(writeRepository, never()).applyExtractionMutationIfCurrentAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    private void assertCompletes(ReportExpectationType selectedType, String text, DetectedReportType expectedPanel, String expectedCode) {
        resetProcessingMocks();
        arrangeSuccessfulExtraction(text, selectedType);

        job().processCurrentAttempt("rep-1", "rep-1", 1);

        Map<String, Object> updates = finalMutation();
        assertThat(updates).containsEntry("status", "COMPLETED");
        assertThat(updates).containsEntry("detectedReportTypes", List.of(expectedPanel));
        assertThat(biomarker(biomarkers(updates), expectedCode).value()).isNotNull();
    }

    private void arrangeSuccessfulExtraction(String text, ReportExpectationType selectedType) {
        StoredReportFile file = new StoredReportFile("users/uid/reports/rep-1/original", "report.pdf", "application/pdf", "pdf".getBytes());
        when(readRepository.findByFirestoreDocumentId("rep-1")).thenReturn(Optional.of(report("PROCESSING", selectedType)));
        when(reportFileStorage.loadOriginal(file.storagePath())).thenReturn(file);
        when(documentExtractionService.extract(file)).thenReturn(document(text, ExtractionSource.NATIVE_PDF, "PDFBox", "3.0.8"));
        when(writeRepository.applyExtractionMutationIfCurrentAttempt(eq("rep-1"), eq(1), any())).thenReturn(true);
        when(writeRepository.applyFinalProcessingMutationIfCurrentAttempt(eq("rep-1"), eq(1), any())).thenReturn(true);
        when(healthProfileRepository.findByUid("uid")).thenReturn(Optional.of(new HealthProfileDocument(
                "uid",
                35,
                "MALE",
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                Instant.parse("2026-06-20T10:00:00Z"))));
    }

    private void resetProcessingMocks() {
        org.mockito.Mockito.reset(
                readRepository,
                writeRepository,
                reportFileStorage,
                documentExtractionService,
                healthProfileRepository,
                alertIntegrationService);
    }

    private MedicalReportProcessingJob job() {
        return jobWithLimit(500_000);
    }

    private MedicalReportProcessingJob jobWithLimit(int rawTextLimit) {
        return jobWithExtractionServiceAndLimit(documentExtractionService, rawTextLimit);
    }

    private MedicalReportProcessingJob jobWithExtractionService(DocumentExtractionService extractionService) {
        return jobWithExtractionServiceAndLimit(extractionService, 500_000);
    }

    private MedicalReportProcessingJob jobWithParserRegistry(PanelParserRegistry parserRegistry) {
        return new MedicalReportProcessingJob(
                readRepository,
                writeRepository,
                reportFileStorage,
                documentExtractionService,
                healthProfileRepository,
                new MedicalReportTextNormalizer(),
                new com.repocare.backend.report.parsing.PanelDetector(),
                parserRegistry,
                new StructuredReportPipeline(),
                new StructuredBiomarkerDocumentMapper(),
                new MedicalReportExtractionProperties(null, null, null, null, null, 500_000, null),
                alertIntegrationService,
                CLOCK);
    }

    private MedicalReportProcessingJob jobWithStructuredPipeline(StructuredReportPipeline pipeline) {
        return new MedicalReportProcessingJob(
                readRepository,
                writeRepository,
                reportFileStorage,
                documentExtractionService,
                healthProfileRepository,
                new MedicalReportTextNormalizer(),
                new com.repocare.backend.report.parsing.PanelDetector(),
                PanelParserRegistry.v1Default(),
                pipeline,
                new StructuredBiomarkerDocumentMapper(),
                new MedicalReportExtractionProperties(null, null, null, null, null, 500_000, null),
                alertIntegrationService,
                CLOCK);
    }

    private MedicalReportProcessingJob jobWithExtractionServiceAndLimit(
            DocumentExtractionService extractionService,
            int rawTextLimit
    ) {
        return new MedicalReportProcessingJob(
                readRepository,
                writeRepository,
                reportFileStorage,
                extractionService,
                healthProfileRepository,
                new MedicalReportTextNormalizer(),
                new com.repocare.backend.report.parsing.PanelDetector(),
                PanelParserRegistry.v1Default(),
                new StructuredReportPipeline(),
                new StructuredBiomarkerDocumentMapper(),
                new MedicalReportExtractionProperties(null, null, null, null, null, rawTextLimit, null),
                alertIntegrationService,
                CLOCK);
    }

    private Map<String, Object> finalMutation() {
        ArgumentCaptor<MedicalReportProcessingMutation> mutationCaptor = ArgumentCaptor.forClass(MedicalReportProcessingMutation.class);
        verify(writeRepository).applyFinalProcessingMutationIfCurrentAttempt(eq("rep-1"), eq(1), mutationCaptor.capture());
        return updates(mutationCaptor.getValue());
    }

    private Map<String, Object> extractionMutation() {
        ArgumentCaptor<MedicalReportExtractionMutation> mutationCaptor = ArgumentCaptor.forClass(MedicalReportExtractionMutation.class);
        verify(writeRepository).applyExtractionMutationIfCurrentAttempt(eq("rep-1"), eq(1), mutationCaptor.capture());
        return updates(mutationCaptor.getValue());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> updates(MedicalReportProcessingMutation mutation) {
        try {
            Field field = MedicalReportProcessingMutation.class.getDeclaredField("updates");
            field.setAccessible(true);
            return (Map<String, Object>) field.get(mutation);
        } catch (NoSuchFieldException | IllegalAccessException exception) {
            throw new AssertionError(exception);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> updates(MedicalReportExtractionMutation mutation) {
        try {
            Field field = MedicalReportExtractionMutation.class.getDeclaredField("updates");
            field.setAccessible(true);
            return (Map<String, Object>) field.get(mutation);
        } catch (NoSuchFieldException | IllegalAccessException exception) {
            throw new AssertionError(exception);
        }
    }

    @SuppressWarnings("unchecked")
    private List<BiomarkerDocument> biomarkers(Map<String, Object> updates) {
        return (List<BiomarkerDocument>) updates.get("biomarkers");
    }

    private BiomarkerDocument biomarker(List<BiomarkerDocument> biomarkers, String code) {
        return biomarkers.stream()
                .filter(biomarker -> biomarker.code().equals(code))
                .findFirst()
                .orElseThrow();
    }

    private ExtractedDocument document(String text, ExtractionSource source, String providerName, String providerVersion) {
        return new ExtractedDocument(text, List.of(new ExtractedPage(1, text)), source, providerName, providerVersion);
    }

    private MedicalReportDocument report(String status, ReportExpectationType selectedType) {
        return new MedicalReportDocument(
                "rep-1",
                "uid",
                "rep-1",
                "Report",
                selectedType,
                List.of(),
                status,
                LocalDate.parse("2026-06-20"),
                Instant.parse("2026-06-20T10:00:00Z"),
                null,
                "report.pdf",
                "users/uid/reports/rep-1/original",
                null,
                null,
                null,
                null,
                1,
                Instant.parse("2026-06-21T09:00:00Z"),
                null,
                List.of(),
                Instant.parse("2026-06-20T10:00:00Z"),
                Instant.parse("2026-06-20T10:00:00Z"));
    }
}
