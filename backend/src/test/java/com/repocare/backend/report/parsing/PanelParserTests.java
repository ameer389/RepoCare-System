package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PanelParserTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();

    @Test
    void cbcParserPreservesRawRowsAndDistinctions() {
        List<RawBiomarkerCandidate> candidates = new CbcReportParser().parse(normalize("""
                CBC
                NEUT 55 % 40-70
                NEUT# 3.1 10^3/uL 1.5-6.5
                RDW-CV 13.2 %
                RDW-SD 42 fL
                PCT 0.22 % L 0.1-0.3
                RBC morphology normal
                """), detected(DetectedReportType.CBC));

        assertThat(candidates).hasSize(5);
        assertThat(candidates).extracting(RawBiomarkerCandidate::rawLabel)
                .contains("NEUT", "NEUT#", "RDW-CV", "RDW-SD", "PCT");
        assertThat(candidates).anySatisfy(candidate -> {
            assertThat(candidate.rawLabel()).isEqualTo("PCT");
            assertThat(candidate.rawLabFlag()).isEqualTo("L");
            assertThat(candidate.rawReferenceRangeText()).isEqualTo("0.1-0.3");
        });
    }

    @Test
    void cbcParserRejectsUrineWbcRbcRows() {
        List<RawBiomarkerCandidate> candidates = new CbcReportParser().parse(normalize("""
                Urinalysis
                urine WBC 4 /HPF
                urine RBC 2 /HPF
                """), detected(DetectedReportType.CBC));

        assertThat(candidates).isEmpty();
    }

    @Test
    void cbcParserCapturesRealSmokeRowsWithThousandsPreValueFlagsAndCombinedLabels() {
        List<RawBiomarkerCandidate> candidates = new CbcReportParser().parse(normalize("""
                CBC
                TOTAL LEUKOCYTE COUNT 5,100 cumm 4,800 - 10,800
                LYMPHOCYTE L 18 % 20 - 40
                MONOCYTES L 1 % 2 - 10
                HEMATOCRIT VALUE, HCT 42 % 40 - 50
                MEAN CORPUSCULAR VOLUME, MCV 84.0 fL 83 - 101
                MEAN CELL HAEMOGLOBIN, MCH 30.0 Pg 27 - 32
                MEAN CELL HAEMOGLOBIN CON, MCHC H 35.7 % 31.5 - 34.5
                """), detected(DetectedReportType.CBC));

        assertCandidate(candidates, "TOTAL LEUKOCYTE COUNT", "5,100", "cumm", "4,800-10,800", "");
        assertCandidate(candidates, "LYMPHOCYTE", "18", "%", "20-40", "L");
        assertCandidate(candidates, "MONOCYTES", "1", "%", "2-10", "L");
        assertCandidate(candidates, "HCT", "42", "%", "40-50", "");
        assertCandidate(candidates, "MCV", "84.0", "fl", "83-101", "");
        assertCandidate(candidates, "MCH", "30.0", "pg", "27-32", "");
        assertCandidate(candidates, "MCHC", "35.7", "%", "31.5-34.5", "H");
    }

    @Test
    void lftParserPreservesReportedRowsAndRatioDirection() {
        List<RawBiomarkerCandidate> candidates = new LftReportParser().parse(normalize("""
                Liver Function Tests
                ALT: 31 U/L <55
                AST/ALT Ratio 0.9
                ALT/AST Ratio 1.1
                Globulin 2.8 g/dL
                """), detected(DetectedReportType.LFT));

        assertThat(candidates).extracting(RawBiomarkerCandidate::rawLabel)
                .containsExactly("ALT", "AST/ALT Ratio", "Globulin");
        assertThat(candidates).noneMatch(candidate -> candidate.rawLabel().equals("ALT/AST Ratio"));
    }

    @Test
    void lftParserCapturesParenthesizedAliasBundlesAndSeparatesDemographicReferencesFromUnit() {
        List<RawBiomarkerCandidate> candidates = new LftReportParser().parse(normalize("""
                Liver Function Tests
                Alanine Aminotransferase (ALT / SGPT) 32 U/L Male: <45, Female: <35
                Aspartate Aminotransferase (AST / SGOT) 29 U/L Male: <40, Female: <35
                Alkaline Phosphatase (ALP) 94 U/L 40 - 129
                Gamma-Glutamyl Transferase (GGT) 28 U/L Male: <55, Female: <38
                """), detected(DetectedReportType.LFT));

        assertCandidate(candidates, "ALT", "32", "u/l", "male:< 45, female:< 35", "");
        assertCandidate(candidates, "AST", "29", "u/l", "male:< 40, female:< 35", "");
        assertCandidate(candidates, "ALP", "94", "u/l", "40-129", "");
        assertCandidate(candidates, "GGT", "28", "u/l", "male:< 55, female:< 38", "");
    }

    @Test
    void kftParserPreservesUreaBunAndEgfrComparatorWithoutUrineRows() {
        List<RawBiomarkerCandidate> candidates = new KftReportParser().parse(normalize("""
                Kidney Function Tests
                Creatinine 0.91 mg/dL
                Urea 26 mg/dL
                BUN 13 mg/dL
                eGFR >60 mL/min/1.73m2
                Urine Creatinine 55 mg/dL
                """), detected(DetectedReportType.KFT));

        assertThat(candidates).extracting(RawBiomarkerCandidate::rawLabel)
                .contains("Urea", "BUN", "eGFR");
        assertThat(candidates).noneMatch(candidate -> candidate.localRowText().contains("Urine Creatinine"));
        assertThat(candidates).anySatisfy(candidate -> {
            if (candidate.rawLabel().equals("eGFR")) {
                assertThat(candidate.valueComparator()).isEqualTo(ValueComparator.GT);
                assertThat(candidate.rawValueText()).isEqualTo(">60");
            }
        });
    }

    @Test
    void kftParserCapturesRealSmokeRowsWithParenthesizedQualifiersAndReferenceAnnotations() {
        List<RawBiomarkerCandidate> candidates = new KftReportParser().parse(normalize("""
                Kidney Function Tests
                Serum Bicarbonate (CO₂ Total) 25 mmol/L 22–29
                Serum Phosphorus (Inorganic Phosphate) 3.7 mg/dL 2.5–4.5
                Estimated Glomerular Filtration Rate (eGFR) 102 mL/min/1.73m² ≥ 90 (Normal)
                """), detected(DetectedReportType.KFT));

        assertCandidate(candidates, "CO2 Total", "25", "mmol/l", "22-29", "");
        assertCandidate(candidates, "Inorganic Phosphate", "3.7", "mg/dl", "2.5-4.5", "");
        assertCandidate(candidates, "eGFR", "102", "ml/min/1.73m2", ">= 90 (normal)", "");
    }

    @Test
    void lipidParserPreservesCholesterolTypesAndRatioDirectionOnlyWhenPanelDetected() {
        List<RawBiomarkerCandidate> candidates = new LipidProfileParser().parse(normalize("""
                Lipid Profile
                Cholesterol 182 mg/dL
                HDL-C 51 mg/dL
                LDL-C 99 mg/dL
                VLDL 20 mg/dL
                Non HDL 131 mg/dL
                TC/HDL 3.5
                LDL/HDL Ratio 1.9
                ApoB 90 mg/dL
                """), detected(DetectedReportType.LIPID_PROFILE));

        assertThat(candidates).extracting(RawBiomarkerCandidate::rawLabel)
                .containsExactly("Cholesterol", "HDL-C", "LDL-C", "VLDL", "Non HDL", "TC/HDL", "LDL/HDL Ratio");
        assertThat(candidates).noneMatch(candidate -> candidate.rawLabel().equals("ApoB"));
    }

    @Test
    void lipidParserCapturesRealSmokeBareCanonicalRatiosWithoutAcceptingTgHdl() {
        List<RawBiomarkerCandidate> candidates = new LipidProfileParser().parse(normalize("""
                Lipid Profile
                LDL / HDL 1.65 1.5 - 3.5
                TOTAL CHOLESTEROL / HDL L 3.27 3.5 - 5
                TG / HDL 3.13
                NON-HDL CHOLESTEROL 125.00
                """), detected(DetectedReportType.LIPID_PROFILE));

        assertCandidate(candidates, "LDL / HDL", "1.65", "", "1.5-3.5", "");
        assertCandidate(candidates, "TOTAL CHOLESTEROL / HDL", "3.27", "", "3.5-5", "L");
        assertCandidate(candidates, "NON-HDL CHOLESTEROL", "125.00", "", "", "");
        assertThat(candidates).noneMatch(candidate -> candidate.rawLabel().equals("TG/HDL"));
    }

    @Test
    void bloodGlucoseParserPreservesTimingContextAndRejectsUrineOgttAndUnqualifiedPostMeal() {
        List<RawBiomarkerCandidate> candidates = new BloodGlucoseParser().parse(normalize("""
                Blood Chemistry
                Glucose 91 mg/dL
                FBS 88 mg/dL
                RBS 122 mg/dL
                HbA1c 5.4 %
                2-Hour Postprandial Glucose 130 mg/dL
                PPBS 130 mg/dL
                Postprandial Blood Sugar 150 mg/dL
                OGTT 2 hour glucose 155 mg/dL
                Urine Glucose 10 mg/dL
                """), detected(DetectedReportType.BLOOD_GLUCOSE));

        assertThat(candidates).extracting(RawBiomarkerCandidate::rawLabel)
                .containsExactly("Glucose", "FBS", "RBS", "HbA1c", "2-Hour Postprandial Glucose", "PPBS");
        assertThat(candidates).anySatisfy(candidate -> {
            assertThat(candidate.rawLabel()).isEqualTo("PPBS");
            assertThat(candidate.rawValueText()).isEqualTo("130");
            assertThat(candidate.rawUnitText()).isEqualTo("mg/dl");
        });
        assertThat(candidates).noneMatch(candidate -> candidate.localRowText().contains("Urine Glucose"));
        assertThat(candidates).noneMatch(candidate -> candidate.localRowText().contains("OGTT"));
        assertThat(candidates).noneMatch(candidate -> candidate.rawLabel().equals("Postprandial Blood Sugar"));
    }

    @Test
    void bloodGlucoseParserCapturesRealPdfBoxValueBeforeLabelRowsWithLocalTimingContext() {
        List<RawBiomarkerCandidate> candidates = new BloodGlucoseParser().parse(normalize("""
                REPORT ON BLOOD SUGAR ESTIMATION
                FASTING SUGAR
                90Blood Sugar 70 - 110 mg / dl 70 - 110 mg %
                Present (+)Urine Sugar
                Present ++Urine Acetone
                2 HRS AFTER LUNCH
                120Blood Sugar 70 - 140 mg / dl < 140 mg %
                AbsentUrine Sugar
                AbsentUrine Acetone
                """), detected(DetectedReportType.BLOOD_GLUCOSE));

        assertCandidate(candidates, "Fasting Blood Sugar", "90", "mg/dl", "70-110", "");
        assertCandidate(candidates, "2-Hour Postprandial Glucose", "120", "mg/dl", "70-140", "");
        assertThat(candidates).noneMatch(candidate -> candidate.rawLabel().equals("Blood Sugar"));
        assertThat(candidates).noneMatch(candidate -> candidate.localRowText().contains("Urine Sugar"));
        assertThat(candidates).noneMatch(candidate -> candidate.localRowText().contains("Urine Acetone"));
    }

    @Test
    void bloodGlucoseParserCapturesRealPdfBoxRandomMgPercentValueBeforeLabelRow() {
        List<RawBiomarkerCandidate> candidates = new BloodGlucoseParser().parse(normalize("""
                BLOOD
                85Random Blood Sugar  mg % 70 - 140 mg %
                AbsentUrine Sugar
                No sampleUrine Acetone
                """), detected(DetectedReportType.BLOOD_GLUCOSE));

        assertCandidate(candidates, "Random Blood Sugar", "85", "mg %", "70-140", "");
        assertThat(candidates).noneMatch(candidate -> candidate.localRowText().contains("Urine Sugar"));
        assertThat(candidates).noneMatch(candidate -> candidate.localRowText().contains("Urine Acetone"));
    }

    @Test
    void bloodGlucoseParserCapturesCompactMgPercentValueBeforeLabelRow() {
        List<RawBiomarkerCandidate> candidates = new BloodGlucoseParser().parse(normalize("""
                BLOOD
                85Random Blood Sugar mg% 70 - 140 mg%
                """), detected(DetectedReportType.BLOOD_GLUCOSE));

        assertCandidate(candidates, "Random Blood Sugar", "85", "mg%", "70-140", "");
    }

    @Test
    void bloodGlucoseValueBeforeLabelSupportStaysBoundedAndPreservesSameOrderRows() {
        List<RawBiomarkerCandidate> candidates = new BloodGlucoseParser().parse(normalize("""
                2026Blood Sugar history discussed
                FASTING SUGAR
                Unrelated note
                Another unrelated note
                90Blood Sugar 70 - 110 mg / dl 70 - 110 mg %
                FASTING SUGAR
                2 HRS AFTER LUNCH
                120Blood Sugar 70 - 140 mg / dl < 140 mg %
                Random Blood Sugar 85 mg/dL 70 - 140
                Present (+)Urine Sugar
                """), detected(DetectedReportType.BLOOD_GLUCOSE));

        assertThat(candidates).noneMatch(candidate -> candidate.localRowText().startsWith("2026Blood Sugar"));
        assertThat(candidates).noneMatch(candidate -> candidate.rawLabel().equals("Fasting Blood Sugar") && candidate.rawValueText().equals("90"));
        assertCandidate(candidates, "Blood Sugar", "90", "mg/dl", "70-110", "");
        assertCandidate(candidates, "2-Hour Postprandial Glucose", "120", "mg/dl", "70-140", "");
        assertCandidate(candidates, "Random Blood Sugar", "85", "mg/dl", "70-140", "");
        assertThat(candidates).noneMatch(candidate -> candidate.localRowText().contains("Urine Sugar"));
    }

    @Test
    void bloodGlucoseParserDoesNotDuplicateOrAcceptBlockedPpbsRows() {
        List<RawBiomarkerCandidate> candidates = new BloodGlucoseParser().parse(normalize("""
                PPBS 130 mg/dL
                Urine PPBS 140 mg/dL
                """), detected(DetectedReportType.BLOOD_GLUCOSE));

        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).rawLabel()).isEqualTo("PPBS");
    }

    @Test
    void parsersPreserveMultiPageDocumentOrder() {
        NormalizedDocument document = normalizePages("CBC\nHGB 14.1 g/dL", "WBC 6.8 10^3/uL");

        List<RawBiomarkerCandidate> candidates = new CbcReportParser().parse(document, detected(DetectedReportType.CBC));

        assertThat(candidates).extracting(RawBiomarkerCandidate::pageNumber).containsExactly(1, 2);
        assertThat(candidates).extracting(RawBiomarkerCandidate::lineNumber).containsExactly(2, 1);
    }

    private PanelDetectionResult detected(DetectedReportType panelType) {
        return new PanelDetectionResult(Set.of(panelType), Map.of());
    }

    private NormalizedDocument normalize(String text) {
        return normalizer.normalize(new ExtractedDocument(text, List.of(new ExtractedPage(1, text)), ExtractionSource.NATIVE_PDF, null, null));
    }

    private NormalizedDocument normalizePages(String... pages) {
        List<ExtractedPage> extractedPages = java.util.stream.IntStream.range(0, pages.length)
                .mapToObj(index -> new ExtractedPage(index + 1, pages[index]))
                .toList();
        return normalizer.normalize(new ExtractedDocument(String.join("\n", pages), extractedPages, ExtractionSource.NATIVE_PDF, null, null));
    }

    private void assertCandidate(
            List<RawBiomarkerCandidate> candidates,
            String label,
            String value,
            String unit,
            String reference,
            String labFlag
    ) {
        RawBiomarkerCandidate candidate = candidates.stream()
                .filter(valueCandidate -> valueCandidate.rawLabel().equals(label))
                .findFirst()
                .orElseThrow();
        assertThat(candidate.rawValueText()).isEqualTo(value);
        assertThat(candidate.rawUnitText()).isEqualTo(unit);
        assertThat(candidate.rawReferenceRangeText()).isEqualTo(reference);
        assertThat(candidate.rawLabFlag()).isEqualTo(labFlag);
    }
}
