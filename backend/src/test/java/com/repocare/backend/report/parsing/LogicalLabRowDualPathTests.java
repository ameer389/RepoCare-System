package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.extraction.BoundingBox;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.ExtractionSource;
import com.repocare.backend.report.extraction.LogicalLabRow;
import com.repocare.backend.report.extraction.PageLayout;
import com.repocare.backend.report.extraction.PositionedText;
import com.repocare.backend.report.extraction.TextGranularity;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LogicalLabRowDualPathTests {

    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final ReportRowExtractor extractor = new ReportRowExtractor(new BiomarkerCatalog());
    private final PanelDetector detector = new PanelDetector();

    @Test
    void cleanLegacyRowKeepsExistingCandidateWithoutGeometry() {
        List<ParsedRow> rows = extract(normalizer.normalize(document("Haemoglobin 14.00 g/dL 13-17")), DetectedReportType.CBC);

        assertCandidate(rows, "HGB", "14.00");
    }

    @Test
    void reliableBilingualHaemoglobinRowProducesStructuredCandidate() {
        NormalizedDocument document = normalized("هيموغلوبين Haemoglobin", reliable("hgb", 1, 1,
                "هيموغلوبين Haemoglobin", "14", "g/dL", "13-17"));

        assertCandidate(extract(document, DetectedReportType.CBC), "HGB", "14");
    }

    @Test
    void reliableWbcRowProducesStructuredCandidate() {
        assertCandidate(extract(normalized("WBC", reliable("wbc", 1, 1,
                "WBC", "5.2", "10*3/uL", "3.77-11.70")), DetectedReportType.CBC), "WBC", "5.2");
    }

    @Test
    void reliablePlateletRowProducesStructuredCandidate() {
        assertCandidate(extract(normalized("Platelet Count", reliable("plt", 1, 1,
                "Platelet Count", "190", "10*3/uL", "171-357")), DetectedReportType.CBC), "PLT", "190");
    }

    @Test
    void ambiguousLogicalRowIsNotAuthoritative() {
        LogicalLabRow ambiguous = new LogicalLabRow("hgb", 1, "region", 1, "Haemoglobin", "14", "g/dL", "", "13-17",
                Map.of(), LogicalLabRow.AssociationStatus.AMBIGUOUS, List.of("COMPETING_LABEL_OWNERSHIP"));

        assertThat(extract(normalized("Haemoglobin", ambiguous), DetectedReportType.CBC)).isEmpty();
    }

    @Test
    void duplicateStructuredAndLegacyMeasurementIsEmittedOnce() {
        NormalizedDocument document = normalized("Haemoglobin 14 g/dL 13-17",
                reliable("hgb", 1, 1, "Haemoglobin", "14.00", "g/dL", "13-17"));

        List<ParsedRow> rows = extract(document, DetectedReportType.CBC);

        assertCandidate(rows, "HGB", "14.00");
        assertThat(rows.get(0).source()).isEqualTo(ParsedRow.Source.STRUCTURED);
    }

    @Test
    void equivalentPatientMeasurementDoesNotConflictOnlyBecauseReferenceSyntaxDiffers() {
        NormalizedDocument document = normalized("HGB 12.2 g/dL (11.7 16.0)",
                reliable("hgb", 1, 1, "HGB", "12.2", "g/dL", "11.7-16.0"));

        List<ParsedRow> rows = extract(document, DetectedReportType.CBC);

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.source()).isEqualTo(ParsedRow.Source.STRUCTURED);
            assertThat(row.candidate().rawReferenceRangeText()).isEqualTo("11.7-16.0");
        });
    }

    @Test
    void reliableStructuredRowSuppressesSameOccurrenceLegacyArtifactWithUnsupportedUnit() {
        NormalizedDocument document = normalized("Triglycerides (AST) 0.78 mmol/L 0.00-1.70",
                reliable("ast", 1, 1, "Aspartate Aminotransferase (AST)", "32", "U/L", "5-34"));

        List<ParsedRow> rows = extract(document, DetectedReportType.LFT);

        assertCandidate(rows, "AST", "32");
        assertThat(rows.get(0).source()).isEqualTo(ParsedRow.Source.STRUCTURED);
    }

    @Test
    void conflictingStructuredMeasurementDoesNotOverrideLegacyCandidate() {
        NormalizedDocument document = normalized("Haemoglobin 15 g/dL 13-17",
                reliable("hgb", 1, 1, "Haemoglobin", "14", "g/dL", "13-17"));

        assertCandidate(extract(document, DetectedReportType.CBC), "HGB", "15");
    }

    @Test
    void independentPlausibleLegacyMeasurementsRemainAvailableForConflictHandling() {
        NormalizedDocument document = normalized(List.of(
                "Haemoglobin 15 g/dL 13-17",
                "Haemoglobin 16 g/dL 13-17"), List.of(
                reliable("hgb", 1, 1, "Haemoglobin", "14", "g/dL", "13-17")));

        assertThat(extract(document, DetectedReportType.CBC))
                .extracting(row -> row.candidate().rawValueText())
                .containsExactly("15", "16");
    }

    @Test
    void unsupportedCategoricalNeighborDoesNotContaminateHaemoglobin() {
        NormalizedDocument document = normalized(List.of("Haemoglobin", "Helicobacter pylori, stool"), List.of(
                reliable("hgb", 1, 1, "Haemoglobin", "14", "g/dL", "13-17"),
                reliable("hp", 1, 2, "Helicobacter pylori, stool", "Negative", "", "")));

        assertCandidate(extract(document, DetectedReportType.CBC), "HGB", "14");
        assertThat(extract(document, DetectedReportType.CBC)).noneMatch(row -> row.candidate().rawLabel().contains("Helicobacter"));
    }

    @Test
    void structuredUrineRowKeepsExistingSpecimenBlock() {
        List<ParsedRow> rows = extract(normalized("WBC urine", reliable("wbc", 1, 1,
                "WBC urine", "4", "10*3/uL", "")), DetectedReportType.CBC);

        assertThat(rows).singleElement().satisfies(row -> assertThat(row.blocked()).isTrue());
    }

    @Test
    void reliableRowsCrossTheUnchangedCbcClusterThresholdOnlyAtThreeCodes() {
        NormalizedDocument twoRows = normalized(List.of("Haemoglobin", "WBC"), List.of(
                reliable("hgb", 1, 1, "Haemoglobin", "14", "g/dL", "13-17"),
                reliable("wbc", 1, 2, "WBC", "5.2", "10*3/uL", "3.77-11.70")));
        NormalizedDocument threeRows = normalized(List.of("Haemoglobin", "WBC", "Platelet Count"), List.of(
                reliable("hgb", 1, 1, "Haemoglobin", "14", "g/dL", "13-17"),
                reliable("wbc", 1, 2, "WBC", "5.2", "10*3/uL", "3.77-11.70"),
                reliable("plt", 1, 3, "Platelet Count", "190", "10*3/uL", "171-357")));

        assertThat(detector.detect(twoRows).detectedPanelTypes()).doesNotContain(DetectedReportType.CBC);
        assertThat(detector.detect(threeRows).detectedPanelTypes()).contains(DetectedReportType.CBC);
    }

    @Test
    void structuredRowsDoNotCrossPageBoundaries() {
        NormalizedDocument document = normalizedLines(List.of(
                new NormalizedLine(1, 1, "Haemoglobin"), new NormalizedLine(1, 2, "WBC"),
                new NormalizedLine(2, 1, "Platelet Count")), List.of(
                reliable("hgb", 1, 1, "Haemoglobin", "14", "g/dL", "13-17"),
                reliable("wbc", 1, 2, "WBC", "5.2", "10*3/uL", "3.77-11.70"),
                reliable("plt", 2, 1, "Platelet Count", "190", "10*3/uL", "171-357")));

        assertThat(detector.detect(document).detectedPanelTypes()).doesNotContain(DetectedReportType.CBC);
    }

    @Test
    void structuredRowsDoNotCrossSectionBoundaries() {
        NormalizedDocument document = normalized(List.of("Haemoglobin", "WBC", "Liver Function Tests", "Platelet Count"), List.of(
                reliable("hgb", 1, 1, "Haemoglobin", "14", "g/dL", "13-17"),
                reliable("wbc", 1, 2, "WBC", "5.2", "10*3/uL", "3.77-11.70"),
                reliable("plt", 1, 3, "Platelet Count", "190", "10*3/uL", "171-357")));

        assertThat(detector.detect(document).detectedPanelTypes()).doesNotContain(DetectedReportType.CBC);
    }

    @Test
    void mixedDetectionCombinesStructuredCbcWithLegacyLft() {
        NormalizedDocument document = normalized(List.of(
                "Haemoglobin", "WBC", "Platelet Count", "Liver Function Tests", "ALT 31 U/L"), List.of(
                reliable("hgb", 1, 1, "Haemoglobin", "14", "g/dL", "13-17"),
                reliable("wbc", 1, 2, "WBC", "5.2", "10*3/uL", "3.77-11.70"),
                reliable("plt", 1, 3, "Platelet Count", "190", "10*3/uL", "171-357")));

        assertThat(detector.detect(document).detectedPanelTypes())
                .contains(DetectedReportType.CBC, DetectedReportType.LFT);
    }

    @Test
    void normalizerComputesSharedRowsOnceFromPageLayout() {
        List<PositionedText> elements = new ArrayList<>();
        elements.addAll(physicalRow(0.10, "Test Name", "Result", "Unit", "Reference"));
        elements.addAll(physicalRow(0.20, "Haemoglobin", "14", "g/dL", "13-17"));
        elements.addAll(physicalRow(0.26, "WBC", "5.2", "10*3/uL", "3.77-11.70"));
        elements.addAll(physicalRow(0.32, "Platelet Count", "190", "10*3/uL", "171-357"));
        ExtractedPage page = new ExtractedPage(1, "Haemoglobin\nWBC\nPlatelet Count", new PageLayout(elements));

        NormalizedDocument normalized = normalizer.normalize(new ExtractedDocument(page.text(), List.of(page),
                ExtractionSource.NATIVE_PDF, null, null));

        assertThat(normalized.logicalLabRows()).hasSize(3)
                .allMatch(row -> row.associationStatus() == LogicalLabRow.AssociationStatus.RELIABLE);
    }

    private List<ParsedRow> extract(NormalizedDocument document, DetectedReportType panelType) {
        return extractor.extract(document, panelType);
    }

    private NormalizedDocument normalized(String line, LogicalLabRow row) {
        return normalized(List.of(line), List.of(row));
    }

    private NormalizedDocument normalized(List<String> lines, List<LogicalLabRow> rows) {
        List<NormalizedLine> normalizedLines = java.util.stream.IntStream.range(0, lines.size())
                .mapToObj(index -> new NormalizedLine(1, index + 1, lines.get(index))).toList();
        return normalizedLines(normalizedLines, rows);
    }

    private NormalizedDocument normalizedLines(List<NormalizedLine> lines, List<LogicalLabRow> rows) {
        return new NormalizedDocument(List.of(), lines, rows);
    }

    private LogicalLabRow reliable(
            String id, int page, int order, String label, String result, String unit, String reference
    ) {
        return new LogicalLabRow(id, page, "region", order, label, result, unit, "", reference,
                Map.of(), LogicalLabRow.AssociationStatus.RELIABLE, List.of());
    }

    private List<PositionedText> physicalRow(double top, String label, String result, String unit, String reference) {
        return List.of(
                element(label + top, label, 0.10, top, 0.28),
                element(result + top, result, 0.42, top, 0.50),
                element(unit + top, unit, 0.58, top, 0.68),
                element(reference + top, reference, 0.77, top, 0.92));
    }

    private PositionedText element(String id, String text, double left, double top, double right) {
        return new PositionedText(id, text, new BoundingBox(left, top, right, top + 0.02),
                TextGranularity.FRAGMENT, null, null);
    }

    private ExtractedDocument document(String text) {
        return new ExtractedDocument(text, List.of(new ExtractedPage(1, text)), ExtractionSource.NATIVE_PDF, null, null);
    }

    private void assertCandidate(List<ParsedRow> rows, String code, String value) {
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.definition().code()).isEqualTo(code);
            assertThat(row.candidate().rawValueText()).isEqualTo(value);
        });
    }
}
