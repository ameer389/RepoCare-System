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
    void detectsAndParsesControlledOcrCbcAfterAdapterRowReconstruction() {
        NormalizedDocument document = normalizer.normalize(document("""
                COMPLETE BLOOD COUNT (CBC)
                HEMOGLOBIN 15 g/dl 13-17
                TOTAL LEUKOCYTE COUNT 5,100 cumm 4,800 - 10,800
                NEUTROPHILS 79 % 40-80
                LYMPHOCYTE L 18 % 20-40
                EOSINOPHILS 1 % 1-6
                MONOCYTES L 1 % 2-10
                BASOPHILS 1 % < 2
                PLATELET COUNT 3.5 lakhs/cumm 1.5-4.1
                TOTAL RBC COUNT 5 million/cumm 4.5-5.5
                HEMATOCRIT VALUE, HCT 42 % 40-50
                MEAN CORPUSCULAR VOLUME, MCV 84.0 fL 83-101
                MEAN CELL HAEMOGLOBIN, MCH 30.0 Pg 27-32
                MEAN CELL HAEMOGLOBIN CON, MCHC Η 35.7 % 31.5-34.5
                """));

        PanelDetectionResult result = detector.detect(document);
        List<RawBiomarkerCandidate> candidates = PanelParserRegistry.v1Default().parseDetectedPanels(document, result);

        assertThat(result.detectedPanelTypes()).containsExactly(DetectedReportType.CBC);
        assertThat(candidates).extracting(RawBiomarkerCandidate::rawLabel)
                .contains("HEMOGLOBIN", "TOTAL LEUKOCYTE COUNT", "LYMPHOCYTE", "PLATELET COUNT", "HCT", "MCV", "MCH");
        assertThat(candidates).anySatisfy(candidate -> {
            assertThat(candidate.rawLabel()).isEqualTo("LYMPHOCYTE");
            assertThat(candidate.rawValueText()).isEqualTo("18");
            assertThat(candidate.rawLabFlag()).isEqualTo("L");
        });
    }

    @Test
    void completeBloodCountHeadingWithParentheticalCbcAloneDoesNotDetectCbc() {
        assertThat(detect("COMPLETE BLOOD COUNT (CBC)").detectedPanelTypes()).isEmpty();
    }

    @Test
    void detectsSaudiStyleNativePdfRowsAfterVisualReconstructionWithoutCreatinineOnlyKft() {
        PanelDetectionResult result = detect("""
                Haematocrit 44.00 % 39.00-49.80
                RBC 5.84 10*6/uL 4.32-5.80
                MCH 24.00 pg 26.10-32.20
                MCHC 31.90 g/dL 30.40-35.10
                MCV 75.30 fL 76.49-97.90
                WBC 5.20 10*3/uL 3.77-11.70
                Platelet Count 190.00 10*3/uL 171.00-357.00
                Haemoglobin 14.00 g/dL 13.00-17.00
                Alkaline Phosphatase 76.00 U/L 40.00-150.00
                Creatinine 68.40 umol/L 63.60-110.50
                Cholesterol - Total 4.07 mmol/L 0.00-5.20
                Cholesterol (HDL) 1.36 mmol/L <1.55
                Alanine Aminotransferase 15.00 U/L 0.00-55.00
                Triglycerides 0.78 mmol/L 0.00-1.70
                Aspartate Aminotransferase 32.00 U/L 5.00-34.00
                Cholesterol (LDL) 2.42 mmol/L 0.00-2.60
                """);

        assertThat(result.detectedPanelTypes())
                .containsExactlyInAnyOrder(DetectedReportType.CBC, DetectedReportType.LFT, DetectedReportType.LIPID_PROFILE);
        assertThat(result.detectedPanelTypes()).doesNotContain(DetectedReportType.KFT);
    }

    @Test
    void detectsCbcFromBilingualSameCellNativePdfRowsWithoutThresholdChanges() {
        NormalizedDocument document = normalizer.normalize(document("""
                CBCWAutoDifferential
                Haemoglobin هيموغلوبين 14.00 g/dL 13.00-17.00
                WBC كريات الدم البيضاء 5.20 10*3/uL 3.77-11.70
                Platelet Count الصفائح الدموية 190.00 10*3/uL 171.00-357.00
                Haematocrit مكداس الدم 44.00 % 39.00-49.80
                """));

        PanelDetectionResult result = detector.detect(document);
        List<RawBiomarkerCandidate> candidates = PanelParserRegistry.v1Default().parseDetectedPanels(document, result);

        assertThat(result.detectedPanelTypes()).containsExactly(DetectedReportType.CBC);
        assertThat(candidates).extracting(RawBiomarkerCandidate::rawLabel)
                .contains("Haemoglobin", "WBC", "Platelet Count", "Haematocrit");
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
