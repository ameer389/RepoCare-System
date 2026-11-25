package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.structured.StructuredBiomarker;
import com.repocare.backend.report.structured.StructuredReportPipeline;
import com.repocare.backend.report.structured.StructuredReportResult;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Review finding MR-1 (docs/FEATURE_REVIEW_2026-11.md): a dash next to a number must never become a negative stored
 * result. Runs the production normalizer, detector, parsers and structured pipeline.
 */
class NegativeValueRejectionTests {

    @Test
    void dashedHemoglobinStaysNullWithoutFlagWhileOtherResultsAreKept() {
        StructuredReportResult result = structure("""
                CBC
                Hemoglobin : -13.5 g/dL 13.0-17.0
                WBC 6.1 10^3/uL 4.0-11.0
                PLT 250 10^3/uL 150-400
                """);

        assertThat(result.detectedReportTypes()).containsExactly(DetectedReportType.CBC);
        StructuredBiomarker hemoglobin = biomarker(result, "HGB");
        assertThat(hemoglobin.value()).isNull();
        assertThat(hemoglobin.valueComparator()).isNull();
        assertThat(hemoglobin.flag()).isNull();
        assertThat(biomarker(result, "WBC").value()).isEqualByComparingTo("6.1");
        assertThat(biomarker(result, "PLT").value()).isEqualByComparingTo("250");
        assertThat(result.hasUsableSupportedEvidence()).isTrue();
    }

    @Test
    void negativeValuesAreRejectedInEveryPanel() {
        StructuredReportResult result = structure("""
                Liver Function Test
                ALT (SGPT) : -32 U/L 7-55
                AST (SGOT) 25 U/L 8-48
                Kidney Function Test
                Creatinine : -1.0 mg/dL 0.7-1.3
                Urea 30 mg/dL 15-45
                """);

        assertThat(result.biomarkers())
                .filteredOn(biomarker -> biomarker.value() != null)
                .allSatisfy(biomarker -> assertThat(biomarker.value()).isGreaterThanOrEqualTo(BigDecimal.ZERO));
        assertThat(result.biomarkers())
                .filteredOn(biomarker -> biomarker.code().equals("ALT") || biomarker.code().equals("CREATININE"))
                .allSatisfy(biomarker -> {
                    assertThat(biomarker.value()).isNull();
                    assertThat(biomarker.flag()).isNull();
                });
    }

    private StructuredReportResult structure(String text) {
        NormalizedDocument normalized = new MedicalReportTextNormalizer().normalize(new ExtractedDocument(
                text, List.of(new ExtractedPage(1, text)), ExtractionSource.NATIVE_PDF, null, null));
        PanelDetectionResult detection = new PanelDetector().detect(normalized);
        return new StructuredReportPipeline().structure(
                PanelParserRegistry.v1Default().parseDetectedPanels(normalized, detection),
                detection.detectedPanelTypes(),
                new DemographicContext(null, null));
    }

    private StructuredBiomarker biomarker(StructuredReportResult result, String code) {
        return result.biomarkers().stream()
                .filter(biomarker -> biomarker.code().equals(code))
                .findFirst()
                .orElseThrow();
    }
}
