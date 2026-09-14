package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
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

class CbcPluralWrapperRegressionTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final ReportRowExtractor extractor = new ReportRowExtractor(new BiomarkerCatalog());

    @Test
    void exactShortRowsRemainStronglyMeasurementShaped() {
        StructuredReportResult result = structure("""
                COMPLETE BLOOD COUNT
                RBCs And Indices: Reference Rang
                ■ MCV : 92 fL 80-100
                ■ MCH : 30 pg 27-32
                ■ MCHC : 33 g/dL 30-34.5
                ■ RDWcv : 12.3 % 11-16
                Platelets And Indices:
                • PCT : 0.2 % 0.108-0.282
                • PDW : 9.5 % 9.4-18.1
                """);

        assertBiomarker(result, "MCV", "92", "fL", "80", "100", "NORMAL");
        assertBiomarker(result, "MCH", "30", "pg", "27", "32", "NORMAL");
        assertBiomarker(result, "MCHC", "33", "g/dL", "30", "34.5", "NORMAL");
        assertBiomarker(result, "RDW_CV", "12.3", "%", "11", "16", "NORMAL");
        assertBiomarker(result, "PCT", "0.2", "%", "0.108", "0.282", "NORMAL");
        assertBiomarker(result, "PDW_CV", "9.5", "%", "9.4", "18.1", "NORMAL");
    }

    @Test
    void leadingListMarkersWithAndWithoutSpacesDoNotHideMeasurements() {
        StructuredReportResult result = structure("""
                ■Hematocrit (HCT) : 33 L % 40-50
                ■Platelets (PLTs) : 320 x 10^3 u/L 150-410
                • PCT : 0.2 % 0.108-0.282
                """);

        assertBiomarker(result, "HCT", "33", "%", "40", "50", "LOW");
        assertBiomarker(result, "PLT", "320", "10^3/µL", "150", "410", "NORMAL");
        assertBiomarker(result, "PCT", "0.2", "%", "0.108", "0.282", "NORMAL");
    }

    @Test
    void recognizedPluralAcronymWrappersAndExplicitMultipliersAreCanonical() {
        StructuredReportResult result = structure("""
                Red Blood Cells (RBCs) : 3.6 L X 10^6 u/L 4.5-5.5
                Platelets (PLTs) : 320 x 10^3 u/L 150-410
                White Blood Cells (WBCs) : 9.6 x 10^3 u/L 4-10
                """);

        assertBiomarker(result, "RBC", "3.6", "10^6/µL", "4.5", "5.5", "LOW");
        assertBiomarker(result, "PLT", "320", "10^3/µL", "150", "410", "NORMAL");
        assertBiomarker(result, "WBC", "9.6", "10^3/µL", "4", "10", "NORMAL");
    }

    @Test
    void pluralParenthesesDoNotCreateArbitraryCatalogMatches() {
        assertThat(parsed("Unrelated prose (WBCs) discussed 9.6 x 10^3 u/L 4-10")).isEmpty();
        assertThat(parsed("Narrative (RBCs) note 3.6 X 10^6 u/L 4.5-5.5")).isEmpty();
    }

    @Test
    void incompatibleRdwSdPercentAndAbsentMpvStayMissing() {
        StructuredReportResult result = structure("RDWsd : 36.2 % 35-55");

        assertThat(find(result, "RDW_SD").value()).isNull();
        assertThat(find(result, "RDW_SD").usable()).isFalse();
        assertThat(find(result, "MPV").value()).isNull();
    }

    @Test
    void flattenedDualResultRowsAreNotGuessedWithoutColumnOwnership() {
        StructuredReportResult result = structure("""
                Differential Count : Relative % R.Range Absolute K/u R.Range
                Neutrophil : 45 35-80 4.3 2-7
                Segmented : 40 3.8
                Band : 5 0.5
                Lymphocytes : 50 H 18-44 4.8 H 1-3
                """);

        assertThat(find(result, "NEUT_PCT").value()).isNull();
        assertThat(find(result, "NEUT_ABS").value()).isNull();
        assertThat(find(result, "LYMPH_PCT").value()).isNull();
        assertThat(find(result, "LYMPH_ABS").value()).isNull();
        assertThat(result.biomarkers()).noneMatch(b -> b.code().equals("SEGMENTED") || b.code().equals("BAND"));
    }

    private StructuredReportResult structure(String text) {
        return new StructuredReportPipeline().structure(parsed(text).stream().map(ParsedRow::candidate).toList(),
                Set.of(DetectedReportType.CBC), new DemographicContext(null, null));
    }

    private List<ParsedRow> parsed(String text) {
        var extracted = new ExtractedDocument(text, List.of(new ExtractedPage(1, text)),
                ExtractionSource.OCR, "synthetic", null);
        return extractor.extract(normalizer.normalize(extracted), DetectedReportType.CBC);
    }

    private void assertBiomarker(StructuredReportResult result, String code, String value, String unit,
                                 String min, String max, String flag) {
        StructuredBiomarker biomarker = find(result, code);
        assertThat(biomarker.value()).isEqualByComparingTo(value);
        assertThat(biomarker.unit()).isEqualTo(unit);
        assertThat(biomarker.referenceMin()).isEqualByComparingTo(min);
        assertThat(biomarker.referenceMax()).isEqualByComparingTo(max);
        assertThat(biomarker.flag()).isEqualTo(flag);
        assertThat(biomarker.usable()).isTrue();
    }

    private StructuredBiomarker find(StructuredReportResult result, String code) {
        return result.biomarkers().stream().filter(b -> b.code().equals(code)).findFirst().orElseThrow();
    }
}
