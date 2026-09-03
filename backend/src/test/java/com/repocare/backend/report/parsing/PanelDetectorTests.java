package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

class PanelDetectorTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final PanelDetector detector = new PanelDetector();

    @Test
    void detectsExplicitHeadersForAllFivePanels() {
        assertDetected("Complete Blood Count\nHGB 14.1 g/dL", DetectedReportType.CBC);
        assertDetected("Liver Function Tests\nALT 31 U/L", DetectedReportType.LFT);
        assertDetected("Renal Function Panel\nCreatinine 0.91 mg/dL", DetectedReportType.KFT);
        assertDetected("Lipid Profile\nTotal Cholesterol 182 mg/dL", DetectedReportType.LIPID_PROFILE);
        assertDetected("Blood Glucose\nFBS 88 mg/dL", DetectedReportType.BLOOD_GLUCOSE);
    }

    @Test
    void explicitHeadersWithColonAndApprovedVariantsStillWork() {
        assertDetected("CBC:\nHGB 14.1 g/dL", DetectedReportType.CBC);
        assertDetected("Hepatic Function Panel:\nAST 28 U/L", DetectedReportType.LFT);
        assertDetected("Kidney Function Tests:\nUrea 26 mg/dL", DetectedReportType.KFT);
        assertDetected("Lipid Panel:\nHDL 51 mg/dL", DetectedReportType.LIPID_PROFILE);
        assertDetected("Glucose Test:\nRBS 122 mg/dL", DetectedReportType.BLOOD_GLUCOSE);
    }

    @Test
    void narrativeMentionsAreNotStrongHeaders() {
        assertThat(detect("""
                History: prior Liver Function Tests were normal
                ALT 31 U/L
                """).detectedPanelTypes()).doesNotContain(DetectedReportType.LFT);

        assertThat(detect("""
                Patient previously had a lipid profile
                Total Cholesterol 182 mg/dL
                """).detectedPanelTypes()).doesNotContain(DetectedReportType.LIPID_PROFILE);
    }

    @Test
    void realHeadingMustBeLocalToCompatibleResultRow() {
        assertThat(detectPages("Liver Function Tests", "ALT 31 U/L").detectedPanelTypes())
                .doesNotContain(DetectedReportType.LFT);

        assertThat(detect("""
                Liver Function Tests
                ALT 31 U/L
                """).detectedPanelTypes()).contains(DetectedReportType.LFT);
    }

    @Test
    void weakAmbiguousEvidenceAloneDoesNotDetect() {
        PanelDetectionResult result = detect("ALT 31 U/L\nCreatinine 0.91 mg/dL\nGlucose 104 mg/dL\nCholesterol 182 mg/dL");

        assertThat(result.detectedPanelTypes()).isEmpty();
    }

    @Test
    void detectsRequiredUntitledClustersAndMultiplePanelsInOneFile() {
        PanelDetectionResult result = detect("""
                RBC 4.9 10^6/uL
                HGB 14.5 g/dL
                HCT 43 %
                ALT 31 U/L
                AST 28 U/L
                Albumin 4.1 g/dL
                Total Cholesterol 182 mg/dL
                HDL 51 mg/dL
                Creatinine 0.91 mg/dL
                Urea 26 mg/dL
                Uric Acid 5.2 mg/dL
                """);

        assertThat(result.detectedPanelTypes())
                .containsExactlyInAnyOrder(DetectedReportType.CBC, DetectedReportType.LFT,
                        DetectedReportType.KFT, DetectedReportType.LIPID_PROFILE);
    }

    @Test
    void clusterEvidenceSplitAcrossUnrelatedPagesDoesNotDetect() {
        assertThat(detectPages("RBC 4.9 10^6/uL", "HGB 14.5 g/dL", "HCT 43 %").detectedPanelTypes())
                .doesNotContain(DetectedReportType.CBC);
        assertThat(detectPages("ALT 31 U/L", "AST 28 U/L", "Albumin 4.1 g/dL").detectedPanelTypes())
                .doesNotContain(DetectedReportType.LFT);
        assertThat(detectPages("Creatinine 0.91 mg/dL", "Urea 26 mg/dL", "Uric Acid 5.2 mg/dL").detectedPanelTypes())
                .doesNotContain(DetectedReportType.KFT);
        assertThat(detectPages("Total Cholesterol 182 mg/dL", "HDL 51 mg/dL").detectedPanelTypes())
                .doesNotContain(DetectedReportType.LIPID_PROFILE);
    }

    @Test
    void clusterEvidenceSeparatedBySectionHeadingOrBlankBlockDoesNotCombine() {
        assertThat(detect("""
                RBC 4.9 10^6/uL
                HGB 14.5 g/dL
                Thyroid Profile
                HCT 43 %
                """).detectedPanelTypes()).doesNotContain(DetectedReportType.CBC);

        assertThat(detect("""
                RBC 4.9 10^6/uL
                HGB 14.5 g/dL

                HCT 43 %
                """).detectedPanelTypes()).doesNotContain(DetectedReportType.CBC);
    }

    @ParameterizedTest
    @EnumSource(value = DetectedReportType.class, names = {"CBC", "LFT", "KFT", "LIPID_PROFILE"})
    void validContiguousSameSectionClusterStillDetects(DetectedReportType panelType) {
        String text = switch (panelType) {
            case CBC -> """
                    RBC 4.9 10^6/uL
                    HGB 14.5 g/dL
                    HCT 43 %
                    """;
            case LFT -> """
                    ALT 31 U/L
                    AST 28 U/L
                    Albumin 4.1 g/dL
                    """;
            case KFT -> """
                    Creatinine 0.91 mg/dL
                    Urea 26 mg/dL
                    Uric Acid 5.2 mg/dL
                    """;
            case LIPID_PROFILE -> """
                    Total Cholesterol 182 mg/dL
                    HDL 51 mg/dL
                    """;
            case BLOOD_GLUCOSE -> throw new IllegalArgumentException("blood glucose uses strong single-test evidence");
        };

        assertThat(detect(text).detectedPanelTypes()).contains(panelType);
    }

    @Test
    void chemistryMixedReportCanDetectSeveralSupportedSectionsWithoutMixedType() {
        PanelDetectionResult result = detect("""
                Liver Function Tests
                ALT 31 U/L
                AST 28 U/L
                Albumin 4.1 g/dL
                Kidney Function Tests
                Creatinine 0.91 mg/dL
                BUN 13 mg/dL
                Uric Acid 5.1 mg/dL
                Lipid Profile
                Triglycerides 130 mg/dL
                LDL 99 mg/dL
                Blood Chemistry
                Serum Glucose 91 mg/dL
                """);

        assertThat(result.detectedPanelTypes())
                .containsExactlyInAnyOrder(DetectedReportType.LFT, DetectedReportType.KFT,
                        DetectedReportType.LIPID_PROFILE, DetectedReportType.BLOOD_GLUCOSE);
        assertThat(result.detectedPanelTypes()).doesNotContainNull();
    }

    @Test
    void urinalysisOnlyDocumentDetectsNoSupportedPanelAndRecordsBlockedEvidence() {
        PanelDetectionResult result = detect("""
                Urinalysis
                Urine Glucose 104 mg/dL
                Urine Albumin 10 mg/L
                Urine Creatinine 55 mg/dL
                urine WBC 4 /HPF
                urine RBC 2 /HPF
                """);

        assertThat(result.detectedPanelTypes()).isEmpty();
        assertThat(result.evidenceFor(DetectedReportType.BLOOD_GLUCOSE))
                .anyMatch(evidence -> evidence.kind() == DetectionEvidenceKind.BLOCKED_NEGATIVE_SPECIMEN);
        assertThat(result.evidenceFor(DetectedReportType.KFT))
                .anyMatch(evidence -> evidence.kind() == DetectionEvidenceKind.BLOCKED_NEGATIVE_SPECIMEN);
        assertThat(result.evidenceFor(DetectedReportType.CBC))
                .anyMatch(evidence -> evidence.kind() == DetectionEvidenceKind.BLOCKED_NEGATIVE_SPECIMEN);
    }

    @Test
    void negativeSpecimenBlocksOnlyLocalEvidence() {
        PanelDetectionResult result = detect("""
                Urinalysis
                Urine Glucose 104 mg/dL
                urine WBC 4 /HPF

                Blood Chemistry
                Serum Glucose 91 mg/dL
                Complete Blood Count
                WBC 6.8 10^3/uL
                RBC 4.9 10^6/uL
                HGB 14.5 g/dL
                """);

        assertThat(result.detectedPanelTypes())
                .contains(DetectedReportType.BLOOD_GLUCOSE, DetectedReportType.CBC);
    }

    @Test
    void ppbsIsStrongBloodGlucoseEvidenceUnlessBlockedByUrineContext() {
        PanelDetectionResult result = detect("PPBS 130 mg/dL");

        assertThat(result.detectedPanelTypes()).containsExactly(DetectedReportType.BLOOD_GLUCOSE);
        assertThat(result.evidenceFor(DetectedReportType.BLOOD_GLUCOSE))
                .anySatisfy(evidence -> {
                    assertThat(evidence.kind()).isEqualTo(DetectionEvidenceKind.STRONG_ANALYTE);
                    assertThat(evidence.reason()).isEqualTo("GLUCOSE_POSTPRANDIAL_2H");
                });

        assertThat(detect("""
                Urinalysis
                Urine PPBS 130 mg/dL
                """).detectedPanelTypes()).isEmpty();
    }

    @Test
    void detectsRealPdfBoxBloodGlucoseRowsWithValueBeforeLabelAndUrineRowsNearby() {
        PanelDetectionResult result = detect("""
                REPORT ON BLOOD SUGAR ESTIMATION
                FASTING SUGAR
                90Blood Sugar 70 - 110 mg / dl 70 - 110 mg %
                Present (+)Urine Sugar
                Present ++Urine Acetone
                2 HRS AFTER LUNCH
                120Blood Sugar 70 - 140 mg / dl < 140 mg %
                AbsentUrine Sugar
                AbsentUrine Acetone
                """);

        assertThat(result.detectedPanelTypes()).containsExactly(DetectedReportType.BLOOD_GLUCOSE);
    }

    @Test
    void detectsRealPdfBoxRandomBloodSugarMgPercentRowWithoutSelectedTypeEvidence() {
        PanelDetectionResult result = detect("""
                BLOOD
                85Random Blood Sugar  mg % 70 - 140 mg %
                AbsentUrine Sugar
                No sampleUrine Acetone
                """);

        assertThat(result.detectedPanelTypes()).containsExactly(DetectedReportType.BLOOD_GLUCOSE);
        assertThat(result.evidenceFor(DetectedReportType.BLOOD_GLUCOSE))
                .anySatisfy(evidence -> {
                    assertThat(evidence.kind()).isEqualTo(DetectionEvidenceKind.STRONG_ANALYTE);
                    assertThat(evidence.reason()).isEqualTo("GLUCOSE_RANDOM");
                });
    }

    @Test
    void selectedBloodGlucoseExpectationStillDoesNotForceDetection() {
        assertThat(detect("""
                BLOOD
                AbsentUrine Sugar
                No sampleUrine Acetone
                """).detectedPanelTypes()).isEmpty();
    }

    @Test
    void unrelatedNarrativeMentionDoesNotDetectPanel() {
        PanelDetectionResult result = detect("History mentions liver enzymes and cholesterol. No laboratory result rows follow.");

        assertThat(result.detectedPanelTypes()).isEmpty();
    }

    private void assertDetected(String text, DetectedReportType panelType) {
        assertThat(detect(text).detectedPanelTypes()).contains(panelType);
    }

    private PanelDetectionResult detect(String text) {
        return detector.detect(normalizer.normalize(document(text)));
    }

    private PanelDetectionResult detectPages(String... pages) {
        return detector.detect(normalizer.normalize(documentPages(pages)));
    }

    private ExtractedDocument document(String text) {
        return new ExtractedDocument(text, List.of(new ExtractedPage(1, text)), ExtractionSource.NATIVE_PDF, null, null);
    }

    private ExtractedDocument documentPages(String... pages) {
        List<ExtractedPage> extractedPages = java.util.stream.IntStream.range(0, pages.length)
                .mapToObj(index -> new ExtractedPage(index + 1, pages[index]))
                .toList();
        return new ExtractedDocument(String.join("\n", pages), extractedPages, ExtractionSource.NATIVE_PDF, null, null);
    }
}
