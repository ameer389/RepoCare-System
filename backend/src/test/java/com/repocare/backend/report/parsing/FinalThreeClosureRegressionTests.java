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
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FinalThreeClosureRegressionTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final ReportRowExtractor extractor = new ReportRowExtractor(new BiomarkerCatalog());

    @Test
    void aliasOnlyLineMayOwnImmediatelyFollowingNumericLabTail() {
        List<ParsedRow> rows = extract("""
                Uric Acid
                : 6.5 mg/dl 3.5-6.5
                """, DetectedReportType.KFT);

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).definition().code()).isEqualTo("URIC_ACID");
        assertThat(rows.get(0).candidate().rawValueText()).isEqualTo("6.5");
        assertThat(rows.get(0).candidate().rawUnitText()).isEqualTo("mg/dl");
    }

    @Test
    void unrelatedLeadingWordsAndIonizedCalciumRemainRejected() {
        assertThat(extract(
                "guideline discussion HbA1c 4.50 % < 5.70",
                DetectedReportType.BLOOD_GLUCOSE)).isEmpty();

        assertThat(extract(
                "Ionized Calcium : 4.7 mg/dl 4.0-5.2",
                DetectedReportType.KFT)).isEmpty();
    }

    @Test
    void dimensionlessRatioKeepsPatientValueWhenTrailingInterpretationIsNotAUnit() {
        List<ParsedRow> rows = extract(
                "T.Cholesterol / HDL Cholesterol 4.75 3.7 1/2xAverage",
                DetectedReportType.LIPID_PROFILE);

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).definition().code()).isEqualTo("CHOL_HDL_RATIO");
        assertThat(rows.get(0).candidate().rawUnitText()).isBlank();

        var structured = new StructuredReportPipeline().structure(
                rows.stream().map(ParsedRow::candidate).toList(),
                Set.of(DetectedReportType.LIPID_PROFILE),
                new DemographicContext(null, null));

        StructuredBiomarker ratio = structured.biomarkers().stream()
                .filter(biomarker -> biomarker.code().equals("CHOL_HDL_RATIO"))
                .findFirst()
                .orElseThrow();

        assertThat(ratio.value()).isEqualByComparingTo("4.75");
        assertThat(ratio.unit()).isNull();
    }

    @Test
    void bareAmbiguousSecondNumberDoesNotBecomeAValidDimensionlessMeasurement() {
        List<ParsedRow> rows = extract(
                "T.Cholesterol / HDL Cholesterol 4.75 3.7",
                DetectedReportType.LIPID_PROFILE);

        var structured = new StructuredReportPipeline().structure(
                rows.stream().map(ParsedRow::candidate).toList(),
                Set.of(DetectedReportType.LIPID_PROFILE),
                new DemographicContext(null, null));

        StructuredBiomarker ratio = structured.biomarkers().stream()
                .filter(biomarker -> biomarker.code().equals("CHOL_HDL_RATIO"))
                .findFirst()
                .orElseThrow();

        assertThat(ratio.value()).isNull();
    }

    @Test
    void mixedStyleRenalRowsReachLockedKftClusterWithoutWeakeningDetector() {
        NormalizedDocument document = normalizer.normalize(document("""
                RENAL FUNCTION TEST(RFT) PARAMETER RESULT METHUNITS REFERENCE RANGE
                Blood Urea : 22 mg/dl 10-45
                Serum Creatinine : 0.9 mg/dl 0.5-1.5
                Uric Acid
                : 6.5 mg/dl 3.5-6.5
                """));

        assertThat(new PanelDetector().detect(document).detectedPanelTypes())
                .contains(DetectedReportType.KFT);
    }

    private List<ParsedRow> extract(String text, DetectedReportType panelType) {
        return extractor.extract(normalizer.normalize(document(text)), panelType);
    }

    private ExtractedDocument document(String text) {
        return new ExtractedDocument(
                text,
                List.of(new ExtractedPage(1, text)),
                ExtractionSource.OCR,
                "synthetic",
                null);
    }
}