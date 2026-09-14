package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.structured.StructuredBiomarker;
import com.repocare.backend.report.structured.StructuredReportPipeline;
import com.repocare.backend.report.structured.StructuredReportResult;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FinalPanelsCompatibilityRegressionTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final ReportRowExtractor extractor = new ReportRowExtractor(new BiomarkerCatalog());

    @Test
    void kidneyPanelSupportsBoundedPhosphorousAndExplicitPrintedRatios() {
        StructuredReportResult result = structure(DetectedReportType.KFT, """
                KIDNEY FUNCTION TEST
                UREA SERUM 40 10-50 mg/dL
                CREATININE SERUM 1.1 0.40-1.20 mg/dL
                BUN 15 7-25 mg/dL
                BUN / CREATININE 13.64 10.0-20.0 RATIO
                UREA / CREATININE 36.36 RATIO
                URIC ACID 5 2.5-6.8 mg/dL
                CALCIUM 9.6 8.5-10.6 mg/dL
                PHOSPHOROUS ELECTROLYTES 4.1 3.0-4.7 mg/dL
                SODIUM 180 135-150 mmol/L
                POTASSIUM 4 3.5-5.0 mmol/L
                CHLORIDE 105 90-110 mmol/L
                """);

        assertThat(nonNull(result)).isEqualTo(11);
        assertValue(result, "PHOSPHORUS", "4.1", "mg/dL");
        assertValue(result, "BUN_CREATININE_RATIO", "13.64", null);
        assertValue(result, "UREA_CREATININE_RATIO", "36.36", null);
        assertThat(biomarker(result, "UREA_CREATININE_RATIO").referenceSource()).isEqualTo(ReferenceSource.NONE);
        assertThat(biomarker(result, "EGFR").value()).isNull();
    }

    @Test
    void lipidUnitsStopBeforeQualifiersAndOpeningReferenceParenthesis() {
        StructuredReportResult result = structure(DetectedReportType.LIPID_PROFILE, """
                LIPID PROFILE
                Total Cholesterol 165 mg/dL Normal: <200
                Triglycerides 150 mg/dL Normal: <150
                HDL Cholesterol 42 mg/dL Optimal: >40
                LDL Cholesterol 93 mg/dL (0-100)
                V.LDL-Cholestrol 30 mg/dL 10-50
                Risk I 6.29
                Risk II 4.31
                """);

        assertThat(nonNull(result)).isEqualTo(5);
        assertValue(result, "TOTAL_CHOLESTEROL", "165", "mg/dL");
        assertValue(result, "VLDL_C", "30", "mg/dL");
        assertThat(result.biomarkers()).noneMatch(value -> value.code().equals("RISK_I") || value.code().equals("RISK_II"));
    }

    @Test
    void serumLipidNamesAndPrintedTotalCholesterolRatioRemainBounded() {
        StructuredReportResult result = structure(DetectedReportType.LIPID_PROFILE, """
                LIPID PROFILE
                Serum Cholesterol 152 mg/dL
                Serum Triglycerides 81 mg/dL
                HDL Cholesterol 32 mg/dL
                LDL Cholesterol 103.8 mg/dL
                VLDL Cholesterol 16.2 mg/dL
                T.Cholesterol / HDL Cholesterol 4.75
                """);

        assertThat(nonNull(result)).isEqualTo(6);
        assertValue(result, "TOTAL_CHOLESTEROL", "152", "mg/dL");
        assertValue(result, "TRIGLYCERIDES", "81", "mg/dL");
        assertValue(result, "CHOL_HDL_RATIO", "4.75", null);
    }

    @Test
    void glucoseTimingAliasesRemainExplicitAndGenericAfterHoursStayExcluded() {
        NormalizedDocument document = normalized("""
                BLOOD GLUCOSE
                Fasting Plasma Glucose 111 mg/dL 70-100
                Glucose After 1 Hour 125 mg/dL
                Glucose After 2 Hours 59 mg/dL
                """);
        List<ParsedRow> rows = extractor.extract(document, DetectedReportType.BLOOD_GLUCOSE);
        StructuredReportResult result = new StructuredReportPipeline().structure(
                rows.stream().map(ParsedRow::candidate).toList(),
                Set.of(DetectedReportType.BLOOD_GLUCOSE), new DemographicContext(null, null));

        assertThat(nonNull(result)).isEqualTo(1);
        assertValue(result, "GLUCOSE_FASTING", "111", "mg/dL");
        assertThat(biomarker(result, "GLUCOSE_POSTPRANDIAL_2H").value()).isNull();
    }

    @Test
    void methodQualifiedHba1cUsesRepeatedSameDefinitionAliasesOnly() {
        StructuredReportResult result = structure(DetectedReportType.BLOOD_GLUCOSE,
                "GLYCOSYLATED HEMOGLOBIN, HPLC, NGSP certified HbA1c 4.50 Normal % <5.70");

        assertThat(nonNull(result)).isEqualTo(1);
        assertValue(result, "HBA1C", "4.50", "%");
        assertThat(structure(DetectedReportType.BLOOD_GLUCOSE,
                "Interpretation guideline HbA1c 4.50 % <5.70").hasUsableSupportedEvidence()).isFalse();
    }

    @Test
    void malformedReferenceDoesNotDestroySafeMixedPanelValuesOrBecomeReportEvidence() {
        StructuredReportResult lft = structure(DetectedReportType.LFT, """
                Total Bilirubin 1.2 mg/dL 0.21.1
                Direct Bilirubin 0.5 mg/dL 0.31.2UPTO35
                Indirect Bilirubin 0.7 mg/dL 0.2-0.8
                SGOT 38 IU/L 0-40
                SGPT 21 IU/L 0.31.2UPTO35
                Alkaline Phosphatase 76 U/L age dependent text
                """);

        assertThat(nonNull(lft)).isEqualTo(6);
        assertThat(biomarker(lft, "BILIRUBIN_TOTAL").referenceSource()).isNotEqualTo(ReferenceSource.REPORT);
        assertThat(biomarker(lft, "BILIRUBIN_DIRECT").referenceSource()).isNotEqualTo(ReferenceSource.REPORT);
        assertValue(lft, "ALT", "21", "U/L");
    }

    @Test
    void boundedMethodTextBetweenAliasAndColonKeepsExplicitBilirubinValues() {
        StructuredReportResult result = structure(DetectedReportType.LFT, """
                Total Bilirubin Colorimetric Method : 1.2 mg/dL 0.21.1
                Direct Bilirubin Colorimetric Method : 0.5 mg/dL 0-0.3
                Indirect Bilirubin Calculated : 0.7 mg/dL 0.2-0.8
                """);

        assertThat(nonNull(result)).isEqualTo(3);
        assertValue(result, "BILIRUBIN_TOTAL", "1.2", "mg/dL");
        assertValue(result, "BILIRUBIN_DIRECT", "0.5", "mg/dL");
        assertValue(result, "BILIRUBIN_INDIRECT", "0.7", "mg/dL");
        assertThat(structure(DetectedReportType.LFT,
                "Total Bilirubin was discussed : 1.2 mg/dL 0.2-1.2").hasUsableSupportedEvidence()).isFalse();
    }

    @Test
    void parenthesizedRenalHeadingActivatesOnlyWithACompatibleMeasurement() {
        NormalizedDocument supported = normalized("""
                RENAL FUNCTION TEST (RFT)
                Blood Urea 22 mg/dL 10-45
                """);
        NormalizedDocument headingOnly = normalized("RENAL FUNCTION TEST (RFT)");

        assertThat(new PanelDetector().detect(supported).detectedPanelTypes()).contains(DetectedReportType.KFT);
        assertThat(new PanelDetector().detect(headingOnly).detectedPanelTypes()).doesNotContain(DetectedReportType.KFT);
    }

    @Test
    void cleanRenalHeadingDocumentProducesSixSafeKidneyValues() {
        StructuredReportResult result = structureDetected("""
                Renal Function Test with Electrolytes
                Urea 48 mg/dL 10-40
                Creatinine 1.6 mg/dL 0.5-1.5
                Uric Acid 6.2 mg/dL 2.6-7.0
                Sodium 138 mmol/L 135-155
                Potassium 5.6 mmol/L 3.5-5.5
                Chloride 101 mmol/L 96-108
                """);

        assertThat(result.detectedReportTypes()).containsExactly(DetectedReportType.KFT);
        assertThat(nonNull(result)).isEqualTo(6);
    }

    @Test
    void repeatedConvertibleLipidsAndExplicitGlucoseEvidenceRemainIndependentPanels() {
        StructuredReportResult result = structureDetected("""
                BLOOD GLUCOSE
                Glucose fasting (PHO) 83 mg/dL 70-99
                Glycosylated Hemoglobin, HPLC certified HbA1c 3.8 Normal % 2.9-4.2
                LIPID PROFILE
                Total Cholesterol 221 mg/dL
                Triglycerides 1315 mg/dL
                HDL Cholesterol 22.5 mg/dL
                LDL Cholesterol 36 mg/dL
                Total Cholesterol 5.7 mmol/L
                Triglycerides 14.8 mmol/L
                HDL Cholesterol 0.6 mmol/L
                LDL Cholesterol 0.9 mmol/L
                Albumin 4.2 g/dL
                Creatinine 0.7 mg/dL
                """);

        assertThat(result.detectedReportTypes()).containsExactly(
                DetectedReportType.LIPID_PROFILE, DetectedReportType.BLOOD_GLUCOSE);
        assertThat(nonNull(result)).isEqualTo(6);
        assertValue(result, "HBA1C", "3.8", "%");
        assertValue(result, "TOTAL_CHOLESTEROL", "221", "mg/dL");
    }

    @Test
    void mixedRenalAndGlucoseReportIncludesExplicitFastingPlasmaValue() {
        StructuredReportResult result = structureDetected("""
                BLOOD GLUCOSE
                Fasting Plasma glucose 111 mg/dL 70-100
                Plasma Glucose 2hrs PP 103 mg/dL 70-140
                HbA1c 5.8 % 4.5-5.7
                RENAL FUNCTION TEST
                Serum Urea 31 mg/dL 17-43
                Serum Creatinine 0.90 mg/dL 0.63-1.16
                Serum Uric Acid 7.0 mg/dL 2.6-6
                """);

        assertThat(result.detectedReportTypes()).containsExactly(
                DetectedReportType.KFT, DetectedReportType.BLOOD_GLUCOSE);
        assertThat(nonNull(result)).isEqualTo(6);
    }

    @Test
    void spacedBilirubinAndKidneyRowsRemainSeparateFromIonizedCalcium() {
        StructuredReportResult result = structureDetected("""
                RENAL FUNCTION TEST
                Serum Urea 29 mg/dL 17-43
                Serum Creatinine 0.73 mg/dL 0.56-1.04
                Serum Uric Acid 4.1 mg/dL 2.6-6
                LIVER FUNCTION TEST
                ALT (SGPT) 23 U/L 0-35
                AST (SGOT) 16 U/L 0-35
                Bilirubin ( Total ) 0.25 mg/dL 0.3-1.2
                Bilirubin ( Direct ) 0.05 mg/dL 0-0.2
                Total Protein, Serum 7.6 g/dL 6.6-8.3
                Albumin, Serum 3.5 g/dL 3.5-5.2
                Gamma GT 43 U/L 0-38
                Alkaline Phosphatase 102 U/L 30-120
                A/G Ratio 0.85 1-2
                Ionized Calcium 4.7 mg/dL 4.6-5.3
                """);

        assertThat(result.detectedReportTypes()).containsExactly(DetectedReportType.LFT, DetectedReportType.KFT);
        assertThat(nonNull(result)).isEqualTo(12);
        assertThat(biomarker(result, "CALCIUM").value()).isNull();
    }

    @Test
    void malformedReferencesDoNotBlockExplicitMixedRenalLiverAndGlucoseValues() {
        StructuredReportResult result = structureDetected("""
                RENAL FUNCTION TEST (RFT)
                Blood Urea 22 mg/dL 10-45
                Serum Creatinine 0.9 mg/dL 0.5-1.5
                Uric Acid 6.5 mg/dL 3.5-7.2
                LIVER FUNCTION TEST
                Total Bilirubin Colorimetric Method : 1.2 mg/dL 0.21.1
                Direct Bilirubin Colorimetric Method : 0.5 mg/dL 0.31.2UPTO35
                Indirect Bilirubin Calculated : 0.7 mg/dL 0.2-0.8
                AST (SGOT) IFCC : 38 IU/L UP TO 41
                ALT (SGPT) IFCC : 21 IU/L 0.31.2UPTO35
                ALP (Alkaline Phosphatase) IFCC : 76 IU/L age-dependent text
                RANDOM BLOOD SUGAR 92 mg/dL 60-160
                """);

        assertThat(result.detectedReportTypes()).containsExactly(
                DetectedReportType.LFT, DetectedReportType.KFT, DetectedReportType.BLOOD_GLUCOSE);
        assertThat(nonNull(result)).isEqualTo(10);
        assertThat(biomarker(result, "BILIRUBIN_TOTAL").referenceSource()).isNotEqualTo(ReferenceSource.REPORT);
        assertThat(biomarker(result, "BILIRUBIN_DIRECT").referenceSource()).isNotEqualTo(ReferenceSource.REPORT);
    }

    @Test
    void spacedParenthesesResolveExistingBilirubinAliases() {
        StructuredReportResult result = structure(DetectedReportType.LFT, """
                Bilirubin ( Total ) 0.25 mg/dL 0.2-1.2
                Bilirubin ( Direct ) 0.05 mg/dL 0-0.3
                SGOT 16 U/L 0-40
                SGPT 23 U/L 0-45
                """);

        assertValue(result, "BILIRUBIN_TOTAL", "0.25", "mg/dL");
        assertValue(result, "BILIRUBIN_DIRECT", "0.05", "mg/dL");
    }

    @Test
    void urineAnalysisRemainsUnsupportedAcrossAllPanels() {
        NormalizedDocument document = normalized("""
                URINE ANALYSIS
                Albumin Trace
                Glucose Nil
                Pus Cells 2-3 /HPF
                """);

        assertThat(new PanelDetector().detect(document).detectedPanelTypes()).isEmpty();
        for (DetectedReportType panel : DetectedReportType.values()) {
            assertThat(extractor.extract(document, panel)).isEmpty();
        }
    }

    private StructuredReportResult structure(DetectedReportType panel, String text) {
        List<ParsedRow> rows = extractor.extract(normalized(text), panel);
        return new StructuredReportPipeline().structure(rows.stream().map(ParsedRow::candidate).toList(),
                Set.of(panel), new DemographicContext(null, null));
    }

    private StructuredReportResult structureDetected(String text) {
        NormalizedDocument document = normalized(text);
        PanelDetectionResult detection = new PanelDetector().detect(document);
        return new StructuredReportPipeline().structure(
                PanelParserRegistry.v1Default().parseDetectedPanels(document, detection),
                detection.detectedPanelTypes(), new DemographicContext(null, null));
    }

    private NormalizedDocument normalized(String text) {
        return normalizer.normalize(new ExtractedDocument(text,
                List.of(new ExtractedPage(1, text)), ExtractionSource.NATIVE_PDF, null, null));
    }

    private long nonNull(StructuredReportResult result) {
        return result.biomarkers().stream().filter(value -> value.value() != null).count();
    }

    private StructuredBiomarker biomarker(StructuredReportResult result, String code) {
        return result.biomarkers().stream().filter(value -> value.code().equals(code)).findFirst().orElseThrow();
    }

    private void assertValue(StructuredReportResult result, String code, String value, String unit) {
        StructuredBiomarker biomarker = biomarker(result, code);
        assertThat(biomarker.value()).isEqualByComparingTo(value);
        assertThat(biomarker.unit()).isEqualTo(unit);
    }
}
