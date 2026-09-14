package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class PanelDetectorCrossPageContinuationTests {

    private static final String TABLE_HEADER = "Test Name Result Unit Reference Range";
    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final PanelDetector detector = new PanelDetector();

    @ParameterizedTest
    @EnumSource(value = DetectedReportType.class, names = {"CBC", "LFT", "KFT", "LIPID_PROFILE"})
    void repeatedTableAcrossAdjacentPagesCanSatisfyExistingPanelThreshold(DetectedReportType panel) {
        String[] rows = rowsFor(panel);

        PanelDetectionResult result = detectPages(
                TABLE_HEADER + "\n" + rows[0],
                TABLE_HEADER + "\n" + rows[1] + "\n" + rows[2]);

        assertThat(result.detectedPanelTypes()).contains(panel);
    }

    @Test
    void endAndBeginningCandidatesContinueOnlyWithRepeatedTableEvidence() {
        PanelDetectionResult continued = detectPages(
                TABLE_HEADER + "\nALP 76 U/L 40-150",
                TABLE_HEADER + "\nALT 15 U/L 0-55\nAST 32 U/L 5-34");
        PanelDetectionResult isolated = detectPages(
                "ALP 76 U/L 40-150",
                "ALT 15 U/L 0-55\nAST 32 U/L 5-34");

        assertThat(continued.detectedPanelTypes()).contains(DetectedReportType.LFT);
        assertThat(isolated.detectedPanelTypes()).doesNotContain(DetectedReportType.LFT);
    }

    @Test
    void explicitNewSectionHeadingBlocksPageContinuation() {
        PanelDetectionResult result = detectPages(
                TABLE_HEADER + "\nALP 76 U/L 40-150",
                TABLE_HEADER + "\nKidney Function Tests\nALT 15 U/L 0-55\nAST 32 U/L 5-34");

        assertThat(result.detectedPanelTypes()).doesNotContain(DetectedReportType.LFT);
    }

    @Test
    void differentPanelsAcrossPageBreakRemainIndependent() {
        PanelDetectionResult result = detectPages(
                TABLE_HEADER + "\nHGB 14 g/dL 13-17\nWBC 5.2 10^3/uL 4-11",
                TABLE_HEADER + "\nALT 15 U/L 0-55\nAST 32 U/L 5-34\nALP 76 U/L 40-150");

        assertThat(result.detectedPanelTypes()).contains(DetectedReportType.LFT)
                .doesNotContain(DetectedReportType.CBC);
    }

    @Test
    void nonAdjacentPagesDoNotContinue() {
        NormalizedDocument document = normalizedPages(List.of(
                new ExtractedPage(1, TABLE_HEADER + "\nALP 76 U/L 40-150"),
                new ExtractedPage(3, TABLE_HEADER + "\nALT 15 U/L 0-55\nAST 32 U/L 5-34")));

        assertThat(detector.detect(document).detectedPanelTypes()).doesNotContain(DetectedReportType.LFT);
    }

    @Test
    void repeatedPageHeaderAndFooterDoNotCreateContinuation() {
        PanelDetectionResult result = detectPages(
                "Laboratory Report\nALT 15 U/L 0-55\nPage 1 of 2",
                "Laboratory Report\nAST 32 U/L 5-34\nALP 76 U/L 40-150\nPage 2 of 2");

        assertThat(result.detectedPanelTypes()).doesNotContain(DetectedReportType.LFT);
    }

    @Test
    void mixedReportKeepsContinuedAndIndependentSections() {
        PanelDetectionResult result = detectPages(
                TABLE_HEADER + "\nALP 76 U/L 40-150",
                TABLE_HEADER + "\nALT 15 U/L 0-55\nAST 32 U/L 5-34\nLipid Profile\nHDL 51 mg/dL\nLDL 99 mg/dL");

        assertThat(result.detectedPanelTypes())
                .contains(DetectedReportType.LFT, DetectedReportType.LIPID_PROFILE);
    }

    private String[] rowsFor(DetectedReportType panel) {
        return switch (panel) {
            case CBC -> new String[]{"HGB 14 g/dL 13-17", "WBC 5.2 10^3/uL 4-11", "PLT 190 10^3/uL 150-400"};
            case LFT -> new String[]{"ALP 76 U/L 40-150", "ALT 15 U/L 0-55", "AST 32 U/L 5-34"};
            case KFT -> new String[]{"Creatinine 0.9 mg/dL 0.6-1.2", "Urea 26 mg/dL 15-40", "Uric Acid 5.2 mg/dL 3-7"};
            case LIPID_PROFILE -> new String[]{"Total Cholesterol 182 mg/dL", "HDL 51 mg/dL", "LDL 99 mg/dL"};
            case BLOOD_GLUCOSE -> throw new IllegalArgumentException("Single-row strong evidence does not need clustering.");
        };
    }

    private PanelDetectionResult detectPages(String... pageText) {
        List<ExtractedPage> pages = java.util.stream.IntStream.range(0, pageText.length)
                .mapToObj(index -> new ExtractedPage(index + 1, pageText[index]))
                .toList();
        return detector.detect(normalizedPages(pages));
    }

    private NormalizedDocument normalizedPages(List<ExtractedPage> pages) {
        return normalizer.normalize(new ExtractedDocument(
                pages.stream().map(ExtractedPage::text).collect(java.util.stream.Collectors.joining("\n")),
                pages, ExtractionSource.NATIVE_PDF, null, null));
    }
}
