package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.report.extraction.LogicalLabRow.AssociationStatus;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class LogicalLabRowStructuralGapTests {

    private static final double[] RIGHT_TO_LEFT_COLUMNS = {0.77, 0.32, 0.48, 0.10};
    private final LogicalLabRowReconstructor reconstructor = new LogicalLabRowReconstructor();

    @ParameterizedTest
    @CsvSource({"0.875, 0.925", "0.720, 0.940"})
    void labelNearOuterEdgeOfInferredBandSupportsDifferentWidths(double left, double right) {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.addAll(measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "", "14", "g/dL", "13-17", TextGranularity.FRAGMENT));
        evidence.add(element("label", "Test Alpha", left, 0.20, right, 0.22, TextGranularity.FRAGMENT));

        assertReliable(rows(evidence), "Test Alpha", "14");
    }

    @Test
    void labelCenterInsideColumnTerritorySurvivesEdgeMismatch() {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.addAll(measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "", "14", "g/dL", "13-17", TextGranularity.FRAGMENT));
        evidence.add(element("label", "Test Alpha", 0.79, 0.20, 0.85, 0.22, TextGranularity.FRAGMENT));

        assertReliable(rows(evidence), "Test Alpha", "14");
    }

    @Test
    void wrappedLabelWithModestVerticalBoxOverlapAttaches() {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.addAll(measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "", "14", "g/dL", "13-17", TextGranularity.FRAGMENT));
        evidence.add(element("wrapped", "Test Alpha", 0.79, 0.211, 0.92, 0.231, TextGranularity.FRAGMENT));

        assertReliable(rows(evidence), "Test Alpha", "14");
    }

    @ParameterizedTest
    @CsvSource({"0.010, 0.0055", "0.030, 0.0165"})
    void overlapToleranceScalesWithLocalFragmentHeight(double height, double centerOffset) {
        double anchorTop = 0.20;
        List<PositionedText> evidence = scaledHeader(RIGHT_TO_LEFT_COLUMNS, anchorTop - height * 3, height);
        evidence.addAll(scaledMeasurement(anchorTop, height));
        double continuationTop = anchorTop + centerOffset;
        evidence.add(element("wrapped", "Test Alpha", 0.79, continuationTop, 0.92,
                continuationTop + height, TextGranularity.FRAGMENT));

        assertReliable(rows(evidence), "Test Alpha", "14");
    }

    @Test
    void equivalentPatternAtDifferentPageScaleProducesSameRow() {
        List<PositionedText> original = overlappingPattern(1.0, 0.0);
        List<PositionedText> scaled = overlappingPattern(0.55, 0.12);

        assertThat(rowShape(rows(scaled))).isEqualTo(rowShape(rows(original)));
    }

    @Test
    void bilingualRtlAndEnglishFragmentsRemainOneLabel() {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.addAll(measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "اختبار تجريبي", "14", "g/dL", "13-17",
                TextGranularity.FRAGMENT));
        evidence.add(element("english", "Test Alpha", 0.79, 0.219, 0.92, 0.239, TextGranularity.FRAGMENT));

        assertReliable(rows(evidence), "اختبار تجريبي Test Alpha", "14");
    }

    @Test
    void anchorFragmentAndContinuationFragmentShareLogicalLabel() {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.addAll(measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "Test", "14", "g/dL", "13-17",
                TextGranularity.FRAGMENT));
        evidence.add(element("continuation", "Alpha", 0.80, 0.219, 0.88, 0.239, TextGranularity.FRAGMENT));

        assertReliable(rows(evidence), "Test Alpha", "14");
    }

    @Test
    void overlappingContinuationChainAttachesToMissingLabelAnchor() {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.add(element("line-1", "Test", 0.79, 0.180, 0.86, 0.200, TextGranularity.FRAGMENT));
        evidence.add(element("line-2", "Alpha", 0.80, 0.195, 0.90, 0.215, TextGranularity.FRAGMENT));
        evidence.addAll(measurement(0.207, RIGHT_TO_LEFT_COLUMNS, "", "14", "g/dL", "13-17",
                TextGranularity.FRAGMENT));

        assertReliable(rows(evidence), "Test Alpha", "14");
    }

    @Test
    void relaxedContinuationChainDoesNotExpandAnExistingAnchorLabel() {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.add(element("line-1", "Test", 0.79, 0.180, 0.86, 0.200, TextGranularity.FRAGMENT));
        evidence.add(element("line-2", "Alpha", 0.80, 0.195, 0.90, 0.215, TextGranularity.FRAGMENT));
        evidence.addAll(measurement(0.207, RIGHT_TO_LEFT_COLUMNS, "Existing", "14", "g/dL", "13-17",
                TextGranularity.FRAGMENT));

        assertReliable(rows(evidence), "Existing", "14");
    }

    @Test
    void categoricalNeighborStillOwnsItsResult() {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.addAll(measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "Test Alpha", "14", "g/dL", "13-17",
                TextGranularity.FRAGMENT));
        evidence.addAll(measurement(0.24, RIGHT_TO_LEFT_COLUMNS, "Test Beta", "Negative", "", "",
                TextGranularity.FRAGMENT));

        assertThat(rows(evidence)).extracting(LogicalLabRow::labelRegionText, LogicalLabRow::resultText)
                .containsExactly(tuple("Test Alpha", "14"), tuple("Test Beta", "Negative"));
    }

    @Test
    void adjacentNumericAnalytesRemainIndependent() {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.addAll(measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "Test Alpha", "14", "g/dL", "13-17",
                TextGranularity.FRAGMENT));
        evidence.addAll(measurement(0.24, RIGHT_TO_LEFT_COLUMNS, "Test Beta", "27", "g/dL", "20-30",
                TextGranularity.FRAGMENT));

        assertThat(rows(evidence)).extracting(LogicalLabRow::labelRegionText, LogicalLabRow::resultText)
                .containsExactly(tuple("Test Alpha", "14"), tuple("Test Beta", "27"));
    }

    @Test
    void labelBetweenTwoMeasurementsRemainsAmbiguous() {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.addAll(measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "", "14", "g/dL", "13-17", TextGranularity.FRAGMENT));
        evidence.add(element("uncertain", "Test Alpha", 0.79, 0.222, 0.92, 0.242, TextGranularity.FRAGMENT));
        evidence.addAll(measurement(0.24, RIGHT_TO_LEFT_COLUMNS, "", "27", "g/dL", "20-30", TextGranularity.FRAGMENT));

        assertThat(rows(evidence)).hasSize(2).allSatisfy(row -> {
            assertThat(row.associationStatus()).isEqualTo(AssociationStatus.AMBIGUOUS);
            assertThat(row.ambiguityReasons()).contains("COMPETING_LABEL_OWNERSHIP");
        });
    }

    @Test
    void pageFooterDoesNotAttachToOuterLabelColumn() {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.addAll(measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "Test Alpha", "14", "g/dL", "13-17",
                TextGranularity.FRAGMENT));
        evidence.add(element("footer", "Page 1 of 1", 0.82, 0.211, 0.94, 0.231, TextGranularity.FRAGMENT));

        assertReliable(rows(evidence), "Test Alpha", "14");
    }

    @Test
    void arbitraryColumnPermutationUsesTheSameOwnershipRule() {
        double[] permutation = {0.44, 0.08, 0.76, 0.25};
        List<PositionedText> evidence = header(permutation);
        evidence.addAll(measurement(0.20, permutation, "", "14", "g/dL", "13-17", TextGranularity.FRAGMENT));
        evidence.add(element("label", "Test Alpha", 0.50, 0.20, 0.58, 0.22, TextGranularity.FRAGMENT));

        assertReliable(rows(evidence), "Test Alpha", "14");
    }

    @ParameterizedTest
    @EnumSource(value = TextGranularity.class, names = {"TOKEN", "FRAGMENT"})
    void tokenAndFragmentEvidenceUseTheSameGenericRule(TextGranularity granularity) {
        List<PositionedText> evidence = header(RIGHT_TO_LEFT_COLUMNS);
        evidence.addAll(measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "", "14", "g/dL", "13-17", granularity));
        evidence.add(element("label", "Test Alpha", 0.875, 0.20, 0.925, 0.22, granularity));

        assertReliable(rows(evidence), "Test Alpha", "14");
    }

    private List<PositionedText> overlappingPattern(double scale, double offset) {
        List<PositionedText> evidence = new ArrayList<>();
        for (PositionedText element : header(RIGHT_TO_LEFT_COLUMNS)) {
            evidence.add(transform(element, scale, offset));
        }
        for (PositionedText element : measurement(0.20, RIGHT_TO_LEFT_COLUMNS, "", "14", "g/dL", "13-17",
                TextGranularity.FRAGMENT)) {
            evidence.add(transform(element, scale, offset));
        }
        evidence.add(transform(element("wrapped", "Test Alpha", 0.79, 0.211, 0.92, 0.231,
                TextGranularity.FRAGMENT), scale, offset));
        return evidence;
    }

    private PositionedText transform(PositionedText element, double scale, double offset) {
        BoundingBox box = element.boundingBox();
        return new PositionedText(element.id(), element.text(), new BoundingBox(
                box.left() * scale + offset, box.top() * scale + offset,
                box.right() * scale + offset, box.bottom() * scale + offset),
                element.granularity(), element.confidence(), element.sourceGroupId());
    }

    private List<PositionedText> scaledHeader(double[] columns, double top, double height) {
        return row(top, height, columns, "Test Name", "Result", "Unit", "Reference", TextGranularity.FRAGMENT);
    }

    private List<PositionedText> scaledMeasurement(double top, double height) {
        return row(top, height, RIGHT_TO_LEFT_COLUMNS, "", "14", "g/dL", "13-17", TextGranularity.FRAGMENT);
    }

    private List<PositionedText> header(double[] columns) {
        return row(0.10, 0.02, columns, "Test Name", "Result", "Unit", "Reference", TextGranularity.FRAGMENT);
    }

    private List<PositionedText> measurement(
            double top, double[] columns, String label, String result, String unit, String reference,
            TextGranularity granularity
    ) {
        return row(top, 0.02, columns, label, result, unit, reference, granularity);
    }

    private List<PositionedText> row(
            double top, double height, double[] columns, String label, String result, String unit, String reference,
            TextGranularity granularity
    ) {
        String[] texts = {label, result, unit, reference};
        List<PositionedText> elements = new ArrayList<>();
        for (int index = 0; index < texts.length; index++) {
            if (!texts[index].isBlank()) {
                elements.add(element(top + "-" + index, texts[index], columns[index], top,
                        columns[index] + 0.055, top + height, granularity));
            }
        }
        return elements;
    }

    private PositionedText element(
            String id, String text, double left, double top, double right, double bottom,
            TextGranularity granularity
    ) {
        return new PositionedText(id, text, new BoundingBox(left, top, right, bottom), granularity, null, null);
    }

    private List<LogicalLabRow> rows(List<PositionedText> evidence) {
        return reconstructor.reconstruct(new ExtractedPage(1, "legacy", new PageLayout(evidence)));
    }

    private List<String> rowShape(List<LogicalLabRow> rows) {
        return rows.stream().map(row -> row.labelRegionText() + "|" + row.resultText() + "|"
                + row.unitText() + "|" + row.referenceText() + "|" + row.associationStatus()).toList();
    }

    private void assertReliable(List<LogicalLabRow> rows, String label, String result) {
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.associationStatus()).isEqualTo(AssociationStatus.RELIABLE);
            assertThat(row.labelRegionText()).isEqualTo(label);
            assertThat(row.resultText()).isEqualTo(result);
            assertThat(row.unitText()).isEqualTo("g/dL");
            assertThat(row.referenceText()).isEqualTo("13-17");
        });
    }

    private org.assertj.core.groups.Tuple tuple(String first, String second) {
        return org.assertj.core.groups.Tuple.tuple(first, second);
    }
}
