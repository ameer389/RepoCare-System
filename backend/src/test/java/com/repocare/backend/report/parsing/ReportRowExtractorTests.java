package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReportRowExtractorTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final ReportRowExtractor extractor = new ReportRowExtractor(new BiomarkerCatalog());

    @Test
    void cleanExistingRowsStillMatchAliasThenValue() {
        List<ParsedRow> rows = extractCbc("Haemoglobin 14.00 g/dL 13.00-17.00");

        assertParsed(rows, "HGB", "Haemoglobin", "14.00", "g/dl", "13.00-17.00");
    }

    @Test
    void bilingualSameCellHaemoglobinRowMatchesAliasInsideLabelRegion() {
        List<ParsedRow> rows = extractCbc("Haemoglobin هيموغلوبين 14.00 g/dL 13.00-17.00");

        assertParsed(rows, "HGB", "Haemoglobin", "14.00", "g/dl", "13.00-17.00");
    }

    @Test
    void bilingualSameCellWbcRowMatchesAliasInsideLabelRegion() {
        List<ParsedRow> rows = extractCbc("WBC كريات الدم البيضاء 5.20 10*3/uL 3.77-11.70");

        assertParsed(rows, "WBC", "WBC", "5.20", "10*3/ul", "3.77-11.70");
    }

    @Test
    void descriptiveSameCellLabelTextMatchesWhenRowTailIsLaboratoryShaped() {
        List<ParsedRow> rows = extractCbc("Haemoglobin whole blood 14.00 g/dL 13.00-17.00");

        assertParsed(rows, "HGB", "Haemoglobin", "14.00", "g/dl", "13.00-17.00");
    }

    @Test
    void proseWithAliasAndLaterValueDoesNotBecomeMeasurementRow() {
        assertThat(extractCbc("Haemoglobin was discussed with patient 14.00 g/dL")).isEmpty();
        assertThat(extractCbc("WBC note pending 5.20 10*3/uL")).isEmpty();
        assertThat(extractCbc("The patient's Haemoglobin result was reviewed at visit 14")).isEmpty();
        assertThat(extractCbc("Haemoglobin recommendation 14.00")).isEmpty();
    }

    @Test
    void negativeSpecimenRowsRemainBlocked() {
        List<ParsedRow> rows = extractCbc("WBC urine 4 10*3/uL");

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).blocked()).isTrue();
    }

    @Test
    void parenthesizedCountIdentifiersAndAttachedRawCountUnitsRemainParseable() {
        assertParsed(extractCbc("Erythrocyte (RBC) Count 4.20 mil./cmm 4.5-6.5"),
                "RBC", "RBC", "4.20", "mil./cmm", "4.5-6.5");
        assertParsed(extractCbc("Total Leucocytes (WBC) Count 11300 /uL 4000-10000"),
                "WBC", "WBC", "11300", "/ul", "4000-10000");
        assertParsed(extractCbc("Platelet Count 258000 /cmm. 150000-450000"),
                "PLT", "Platelet Count", "258000", "/cmm.", "150000-450000");
    }

    @Test
    void absoluteDifferentialWrapperUsesExistingUnitAwareCodeResolution() {
        assertParsed(extractCbc("Absolute Neutrophils Count 6102 /c.mm 2000-7000"),
                "NEUT_ABS", "Absolute Neutrophil Count", "6102", "/c.mm", "2000-7000");
        assertParsed(extractCbc("Absolute Lymphocyte Count 3842 /c.mm 1000-3000"),
                "LYMPH_ABS", "Absolute Lymphocyte Count", "3842", "/c.mm", "1000-3000");
        assertParsed(extractCbc("Absolute Monocyte Count 678 /cmm 200-1000"),
                "MONO_ABS", "Absolute Monocyte Count", "678", "/cmm", "200-1000");
        assertParsed(extractCbc("Absolute Eosinophil Count 565 /cmm. 20-500"),
                "EOS_ABS", "Absolute Eosinophil Count", "565", "/cmm.", "20-500");
    }

    @Test
    void exactStarredCriticalMarkerIsSeparatedFromTheUnit() {
        List<ParsedRow> hgb = extractCbc("Hemoglobin (HB/Hgb)) 6.5 L** g/dL 14.0-18.0");
        assertParsed(hgb, "HGB", "Hemoglobin", "6.5", "g/dl", "14.0-18.0");
        assertThat(hgb.get(0).candidate().rawLabFlag()).isEqualTo("L");

        List<ParsedRow> hct = extractCbc("Hematocrit (HCT) 19.5 L** % 42-52");
        assertParsed(hct, "HCT", "HCT", "19.5", "%", "42-52");
        assertThat(hct.get(0).candidate().rawLabFlag()).isEqualTo("L");
    }

    @Test
    void boundedDescriptiveRdwLabelResolvesToRdwCv() {
        assertParsed(extractCbc("Red Cell Dist Width (RDW) 16.0 H % 11.5-14.5"),
                "RDW_CV", "RDW-CV", "16.0", "%", "11.5-14.5");
    }

    @Test
    void boundedDescriptiveRdwLabelRequiresPercentAndDoesNotImplyRdwSd() {
        assertThat(extractCbc("Red Cell Dist Width (RDW) 46 fL 40-55")).isEmpty();

        assertParsed(extractCbc("RDW-SD 46 fL 40-55"),
                "RDW_SD", "RDW-SD", "46", "fl", "40-55");
    }

    @Test
    void flattenedPlateletcritProseDoesNotInventMissingUnit() {
        List<ParsedRow> rows = extractCbc("PCT (Plateletcrit) PERIPHERAL SMEAR EXAMINATION text 0.23 0.10-0.50");

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).candidate().rawUnitText()).isBlank();
    }

    @Test
    void parenthesizedBilirubinAliasesAndUpperBoundReferenceRemainDistinct() {
        assertParsed(extractLft("Bilirubin (Total) 0.75 mg/dL 0.2-1.1"),
                "BILIRUBIN_TOTAL", "Bilirubin (Total)", "0.75", "mg/dl", "0.2-1.1");
        assertParsed(extractLft("Bilirubin (Direct) 0.12 mg/dL Up To 0.25"),
                "BILIRUBIN_DIRECT", "Bilirubin (Direct)", "0.12", "mg/dl", "up to 0.25");
    }

    @Test
    void exactSerumLftAliasesPreserveExplicitValuesAndReportReferences() {
        assertParsed(extractLft("SERUM BILIRUBIN (TOTAL) 0.8 mg/dL 0.1-1.1"),
                "BILIRUBIN_TOTAL", "SERUM BILIRUBIN (TOTAL)", "0.8", "mg/dl", "0.1-1.1");
        assertParsed(extractLft("SERUM BILIRUBIN (DIRECT) 0.2 mg/dL 0-0.3"),
                "BILIRUBIN_DIRECT", "SERUM BILIRUBIN (DIRECT)", "0.2", "mg/dl", "0-0.3");
        assertParsed(extractLft("SERUM BILIRUBIN (INDIRECT) 0.6 mg/dL 0.2-1"),
                "BILIRUBIN_INDIRECT", "SERUM BILIRUBIN (INDIRECT)", "0.6", "mg/dl", "0.2-1");
        assertParsed(extractLft("SERUM PROTEIN 7.1 g/dL 6.4-8.3"),
                "TOTAL_PROTEIN", "SERUM PROTEIN", "7.1", "g/dl", "6.4-8.3");
    }

    @Test
    void serumEnzymeAliasesDoNotChangeLiteralUnsupportedUnits() {
        assertParsed(extractLft("SERUM ALKALINE PHOSPHATASE 12 U/I"),
                "ALP", "SERUM ALKALINE PHOSPHATASE", "12", "u/i", "");
        assertParsed(extractLft("SGPT (ALT) 35 U/I 12-41"),
                "ALT", "ALT", "35", "u/i", "12-41");
        assertParsed(extractLft("SGOT (AST) 31 U/I 0-38"),
                "AST", "AST", "31", "u/i", "0-38");
    }

    @Test
    void numericReferenceMayPrecedeAnExactTerminalLftUnit() {
        assertParsed(extractLft("SGPT/ALT 21 0-45 U/L UV WITHOUT P5P"),
                "ALT", "SGPT", "21", "u/l", "0-45");
        assertParsed(extractLft("SGOT/AST 22 0-42 IU/L UV WITHOUT P5P"),
                "AST", "SGOT", "22", "iu/l", "0-42");
        assertParsed(extractLft("Total Protein 6.1 6.4-8.4 gm/dl BIURET"),
                "TOTAL_PROTEIN", "Total Protein", "6.1", "gm/dl", "6.4-8.4");
    }

    @Test
    void malformedNumericReferenceBeforeUnitIsPreservedWithoutDecimalRepair() {
        assertParsed(extractLft("Alkaline Phosphatase 141 35130 U/L PNPP AMP BUFFER"),
                "ALP", "Alkaline Phosphatase", "141", "u/l", "35130");
        assertParsed(extractLft("Total Protein 6.1 6.48.4 gm/dl BIURET"),
                "TOTAL_PROTEIN", "Total Protein", "6.1", "gm/dl", "6.48.4");
    }

    @Test
    void exactLeadingUnitIsSeparatedFromMalformedNumericReferenceWithoutRepair() {
        assertParsed(extractLft("Bilirubin Total 2.10 \u0397 mg/dL 0 20-1.10"),
                "BILIRUBIN_TOTAL", "Bilirubin Total", "2.10", "mg/dl", "0 20-1.10");
    }

    @Test
    void isolatedGreekEtaIsNormalizedOnlyAsAnInterpretationMarker() {
        List<ParsedRow> rows = extractLft("SGOT 77 \u0397 IU/L 0-42");

        assertParsed(rows, "AST", "SGOT", "77", "iu/l", "0-42");
        assertThat(rows.get(0).candidate().rawLabFlag()).isEqualTo("H");
        assertThat(extractLft("GAMMA-GT \u0397 IU/L 11-50")).isEmpty();
    }

    @Test
    void unrelatedChemistryRowsRemainOutsideLftCandidates() {
        assertThat(extractLft("CRP 4.2 0-5 mg/L\nCalcium 9.1 8.5-10.5 mg/dL\nProcalcitonin 0.1 <0.5 ng/mL"))
                .isEmpty();
    }

    @Test
    void exactUnitPrefixStopsBeforeInterpretationAndParenthesizedReferenceText() {
        assertParsed(extractLipid("Total Cholesterol 165 mg/dL Normal: < 200"),
                "TOTAL_CHOLESTEROL", "Total Cholesterol", "165", "mg/dl", "normal < 200");
        assertParsed(extractLipid("LDL Cholesterol 151 H mg/dL (0-140)"),
                "LDL_C", "LDL Cholesterol", "151", "mg/dl", "0-140");
        assertParsed(extractBloodGlucose("Fasting Blood Glucose 76 mg/dL Normal: 60-100"),
                "GLUCOSE_FASTING", "Fasting Blood Glucose", "76", "mg/dl", "normal 60-100");
    }

    @Test
    void boundedFinalPanelAliasesResolveWithoutFuzzyMatching() {
        assertParsed(extractKft("PHOSPHOROUS ELECTROLYTES 4.1 mg/dL 3.0-4.7"),
                "PHOSPHORUS", "Phosphorous", "4.1", "mg/dl", "3.0-4.7");
        assertParsed(extractLipid("Serum Cholesterol 152 mg/dL"),
                "TOTAL_CHOLESTEROL", "Serum Cholesterol", "152", "mg/dl", "");
        assertParsed(extractLipid("Serum Triglycerides 81 mg/dL"),
                "TRIGLYCERIDES", "Serum Triglycerides", "81", "mg/dl", "");
        assertParsed(extractLipid("V.LDL-Cholestrol 30 mg/dL 10-50"),
                "VLDL_C", "V.LDL-Cholestrol", "30", "mg/dl", "10-50");
        assertParsed(extractLipid("T.Cholesterol / HDL Cholesterol 4.75"),
                "CHOL_HDL_RATIO", "T.Cholesterol / HDL Cholesterol", "4.75", "", "");
        assertParsed(extractBloodGlucose("Fasting Plasma glucose 111 mg/dL 70-100"),
                "GLUCOSE_FASTING", "Fasting Plasma glucose", "111", "mg/dl", "70-100");
    }

    @Test
    void explicitRatioMarkerIsTreatedAsDimensionlessDisplayText() {
        assertParsed(extractKft("BUN / CREATININE 13.64 10.0-20.0 RATIO"),
                "BUN_CREATININE_RATIO", "BUN / CREATININE", "13.64", "", "10.0-20.0");
        assertParsed(extractKft("UREA / CREATININE 36.36 RATIO"),
                "UREA_CREATININE_RATIO", "UREA / CREATININE", "36.36", "", "");
    }

    @Test
    void exactUnitBeforeMalformedReferenceKeepsValueWithoutRepairingReference() {
        assertParsed(extractLft("Total Bilirubin method text 1.2 mg/dL 0.21.1"),
                "BILIRUBIN_TOTAL", "Total Bilirubin", "1.2", "mg/dl", "0.21.1");
    }

    @Test
    void isolatedUnknownMarkerImmediatelyBeforeExactUnitDoesNotContaminateUnit() {
        assertParsed(extractKft("Blood Urea 48 ? mg/dL 10-40"),
                "UREA", "Blood Urea", "48", "mg/dl", "10-40");
        assertParsed(extractKft("Serum Creatinine 1.6 \u2191 mg/dL 0.5-1.5"),
                "CREATININE", "Serum Creatinine", "1.6", "mg/dl", "0.5-1.5");
        assertParsed(extractKft("Serum Potassium 5.6 \uFFFD mmol/L 3.5-5.5"),
                "POTASSIUM", "Serum Potassium", "5.6", "mmol/l", "3.5-5.5");
        assertThat(extractKft("Blood Urea 48 uncertain mg/dL 10-40")).singleElement()
                .satisfies(row -> assertThat(row.candidate().rawUnitText()).isEqualTo("uncertain mg/dl"));
    }

    @Test
    void repeatedDefinitionAliasesBoundMethodQualifiedHba1cRow() {
        assertParsed(extractBloodGlucose("Glycosylated Hemoglobin, HPLC certified HbA1c 4.50 Normal % <5.70"),
                "HBA1C", "Glycosylated Hemoglobin", "4.50", "%", "< 5.70");
        assertThat(extractBloodGlucose("guideline discussion HbA1c 4.50 % <5.70")).isEmpty();
    }

    private List<ParsedRow> extractCbc(String text) {
        return extractor.extract(normalizer.normalize(document(text)), DetectedReportType.CBC);
    }

    private List<ParsedRow> extractLft(String text) {
        return extractor.extract(normalizer.normalize(document(text)), DetectedReportType.LFT);
    }

    private List<ParsedRow> extractKft(String text) {
        return extractor.extract(normalizer.normalize(document(text)), DetectedReportType.KFT);
    }

    private List<ParsedRow> extractLipid(String text) {
        return extractor.extract(normalizer.normalize(document(text)), DetectedReportType.LIPID_PROFILE);
    }

    private List<ParsedRow> extractBloodGlucose(String text) {
        return extractor.extract(normalizer.normalize(document(text)), DetectedReportType.BLOOD_GLUCOSE);
    }

    private ExtractedDocument document(String text) {
        return new ExtractedDocument(text, List.of(new ExtractedPage(1, text)), ExtractionSource.NATIVE_PDF, null, null);
    }

    private void assertParsed(List<ParsedRow> rows, String code, String label, String value, String unit, String reference) {
        assertThat(rows).hasSize(1);
        RawBiomarkerCandidate candidate = rows.get(0).candidate();
        assertThat(rows.get(0).definition().code()).isEqualTo(code);
        assertThat(candidate.rawLabel()).isEqualTo(label);
        assertThat(candidate.rawValueText()).isEqualTo(value);
        assertThat(candidate.rawUnitText()).isEqualTo(unit);
        assertThat(candidate.rawReferenceRangeText()).isEqualTo(reference);
    }
}
