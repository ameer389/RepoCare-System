package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceRule;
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

class LftCompatibilityRegressionTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final ReportRowExtractor extractor = new ReportRowExtractor(new BiomarkerCatalog());

    @Test
    void parenthesizedBilirubinRowsStructureWithReportReferences() {
        StructuredReportResult result = structure("""
                SGPT/ALT 21 U/L 0-45
                SGOT/AST 22 U/L 0-42
                Alkaline Phosphatase 81 U/L 35-130
                Bilirubin (Total) 0.75 mg/dL 0.2-1.1
                Bilirubin (Direct) 0.12 mg/dL Up To 0.25
                Total Protein 7.1 g/dL 6.4-8.4
                Albumin 4.1 g/dL 3.4-5.1
                """);

        assertBiomarker(result, "BILIRUBIN_TOTAL", "0.75", "mg/dL", "0.2", "1.1", ReferenceRule.RANGE, "NORMAL");
        assertBiomarker(result, "BILIRUBIN_DIRECT", "0.12", "mg/dL", null, "0.25", ReferenceRule.LTE, "NORMAL");
        assertThat(biomarker(result, "BILIRUBIN_INDIRECT").value()).isNull();
        assertThat(nonNullCount(result)).isEqualTo(7);
    }

    @Test
    void referenceThenUnitRowsKeepValuesWithoutRepairingMalformedReferences() {
        StructuredReportResult result = structure("""
                SGPT/ALT 21 0-45 U/L UV WITHOUT P5P
                SGOT/AST 22 0-42 U/L UV WITHOUT P5P
                Alkaline Phosphatase 141 35130 U/L PNPP AMP BUFFER
                Total Protein 6.1 6.48.4 gm/dl BIURET
                Albumin 3.9 3.65.3 g/dl BROMOCRESOL GREEN
                Globulin 2.2 2.13.6 gm/dl Calculation
                A:G Ratio 1.40
                CRP 4.2 0-5 mg/L
                Calcium 9.1 8.5-10.5 mg/dL
                Magnesium 2.0 1.7-2.4 mg/dL
                Procalcitonin 0.1 <0.5 ng/mL
                """);

        assertBiomarker(result, "ALT", "21", "U/L", "0", "45", ReferenceRule.RANGE, "NORMAL");
        assertBiomarker(result, "AST", "22", "U/L", "0", "42", ReferenceRule.RANGE, "NORMAL");
        assertThat(biomarker(result, "ALP").value()).isEqualByComparingTo("141");
        assertThat(biomarker(result, "TOTAL_PROTEIN").value()).isEqualByComparingTo("6.1");
        assertThat(biomarker(result, "ALBUMIN").value()).isEqualByComparingTo("3.9");
        assertThat(biomarker(result, "GLOBULIN").value()).isEqualByComparingTo("2.2");
        assertThat(biomarker(result, "GLOBULIN").referenceSource()).isEqualTo(ReferenceSource.NONE);
        assertThat(biomarker(result, "AG_RATIO").value()).isEqualByComparingTo("1.40");
        assertThat(result.biomarkers()).allMatch(candidate -> candidate.panelType() == DetectedReportType.LFT);
        assertThat(nonNullCount(result)).isEqualTo(7);
    }

    @Test
    void malformedNumericReferenceAfterExactUnitDoesNotInvalidateValueOrInventRange() {
        StructuredReportResult result = structure("Bilirubin Total 2.10 \u0397 mg/dL 0 20-1.10");

        StructuredBiomarker total = biomarker(result, "BILIRUBIN_TOTAL");
        assertThat(total.value()).isEqualByComparingTo("2.10");
        assertThat(total.unit()).isEqualTo("mg/dL");
        assertThat(total.referenceSource()).isNotEqualTo(ReferenceSource.REPORT);
        assertThat(total.referenceRangeRaw()).isNull();
    }

    @Test
    void unsupportedJuPerLiterIsNotRepairedIntoIuPerLiter() {
        StructuredReportResult result = structure("SGOT 77 \u0397 JU/L 0-42");

        assertThat(biomarker(result, "AST").value()).isNull();
    }

    @Test
    void exactSerumLabelsPopulateOnlyExplicitSupportedUnitMeasurements() {
        StructuredReportResult result = structure("""
                SERUM BILIRUBIN (TOTAL) 0.8 mg/dL 0.1-1.1
                SERUM BILIRUBIN (DIRECT) 0.2 mg/dL 0-0.3
                SERUM BILIRUBIN (INDIRECT) 0.6 mg/dL 0.2-1
                SGPT (ALT) 35 U/I 12-41
                SGOT (AST) 31 U/I 0-38
                SERUM ALKALINE PHOSPHATASE 12 U/I
                SERUM PROTEIN 7.1 g/dL 6.4-8.3
                SERUM ALBUMIN 4.6 g/dL 3.5-5.2
                GLOBULIN 2.5 g/dL 1.8-3.6
                A/G RATIO 1.84 1.1-2.1
                """);

        assertBiomarker(result, "BILIRUBIN_TOTAL", "0.8", "mg/dL", "0.1", "1.1", ReferenceRule.RANGE, "NORMAL");
        assertBiomarker(result, "BILIRUBIN_DIRECT", "0.2", "mg/dL", "0", "0.3", ReferenceRule.RANGE, "NORMAL");
        assertBiomarker(result, "BILIRUBIN_INDIRECT", "0.6", "mg/dL", "0.2", "1", ReferenceRule.RANGE, "NORMAL");
        assertBiomarker(result, "TOTAL_PROTEIN", "7.1", "g/dL", "6.4", "8.3", ReferenceRule.RANGE, "NORMAL");
        assertBiomarker(result, "ALBUMIN", "4.6", "g/dL", "3.5", "5.2", ReferenceRule.RANGE, "NORMAL");
        assertBiomarker(result, "GLOBULIN", "2.5", "g/dL", "1.8", "3.6", ReferenceRule.RANGE, "NORMAL");
        assertBiomarker(result, "AG_RATIO", "1.84", null, "1.1", "2.1", ReferenceRule.RANGE, "NORMAL");
        assertThat(biomarker(result, "ALT").value()).isNull();
        assertThat(biomarker(result, "AST").value()).isNull();
        assertThat(biomarker(result, "ALP").value()).isNull();
        assertThat(biomarker(result, "GGT").value()).isNull();
        assertThat(biomarker(result, "AST_ALT_RATIO").value()).isNull();
        assertThat(nonNullCount(result)).isEqualTo(7);
    }

    @Test
    void isolatedGreekEtaFlagsDoNotPolluteUnitsOrCreateMissingMeasurements() {
        StructuredReportResult result = structure("""
                Bilirubin Total 2.10 \u0397 mg/dL 0.20-1.10
                Conjugated (D. Bilirubin) 1.40 \u0397 mg/dL 0.00-0.25
                Unconjugated (I.D. Bilirubin) mg/dL 0.00-0.90
                SGOT 77 \u0397 IU/L 0-42
                SGPT 66 \u0397 IU/L 0-45
                Alkaline Phosphatase 222 \u0397 U/L 35-130
                GAMMA-GT \u0397 IU/L 11-50
                Total Protein 6.0 L gm/dl 6.4-8.4
                Albumin 3.0 L gm/dl 3.4-5.1
                Globulin 3.0 gm/dl 2.0-3.5
                A:G Ratio 1.50 1.0-2.0
                """);

        assertBiomarker(result, "BILIRUBIN_TOTAL", "2.10", "mg/dL", "0.20", "1.10", ReferenceRule.RANGE, "HIGH");
        assertBiomarker(result, "BILIRUBIN_DIRECT", "1.40", "mg/dL", "0.00", "0.25", ReferenceRule.RANGE, "HIGH");
        assertBiomarker(result, "AST", "77", "U/L", "0", "42", ReferenceRule.RANGE, "HIGH");
        assertBiomarker(result, "ALT", "66", "U/L", "0", "45", ReferenceRule.RANGE, "HIGH");
        assertBiomarker(result, "ALP", "222", "U/L", "35", "130", ReferenceRule.RANGE, "HIGH");
        assertThat(biomarker(result, "BILIRUBIN_INDIRECT").value()).isNull();
        assertThat(biomarker(result, "GGT").value()).isNull();
        assertThat(nonNullCount(result)).isEqualTo(9);
    }

    private StructuredReportResult structure(String text) {
        ExtractedDocument extracted = new ExtractedDocument(text, List.of(new ExtractedPage(1, text)),
                ExtractionSource.OCR, "synthetic", null);
        NormalizedDocument document = normalizer.normalize(extracted);
        List<ParsedRow> rows = extractor.extract(document, DetectedReportType.LFT);
        return new StructuredReportPipeline().structure(rows.stream().map(ParsedRow::candidate).toList(),
                Set.of(DetectedReportType.LFT), new DemographicContext(null, null));
    }

    private void assertBiomarker(StructuredReportResult result, String code, String value, String unit,
                                 String minimum, String maximum, ReferenceRule rule, String flag) {
        StructuredBiomarker biomarker = biomarker(result, code);
        assertThat(biomarker.value()).isEqualByComparingTo(value);
        assertThat(biomarker.unit()).isEqualTo(unit);
        if (minimum == null) {
            assertThat(biomarker.referenceMin()).isNull();
        } else {
            assertThat(biomarker.referenceMin()).isEqualByComparingTo(minimum);
        }
        if (maximum == null) {
            assertThat(biomarker.referenceMax()).isNull();
        } else {
            assertThat(biomarker.referenceMax()).isEqualByComparingTo(maximum);
        }
        assertThat(biomarker.referenceRule()).isEqualTo(rule);
        assertThat(biomarker.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(biomarker.flag()).isEqualTo(flag);
        assertThat(biomarker.usable()).isTrue();
    }

    private StructuredBiomarker biomarker(StructuredReportResult result, String code) {
        return result.biomarkers().stream().filter(candidate -> candidate.code().equals(code)).findFirst().orElseThrow();
    }

    private long nonNullCount(StructuredReportResult result) {
        return result.biomarkers().stream().filter(candidate -> candidate.value() != null).count();
    }
}
