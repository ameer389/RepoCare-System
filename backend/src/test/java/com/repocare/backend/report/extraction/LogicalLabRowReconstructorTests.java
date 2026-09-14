package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import com.repocare.backend.report.extraction.LogicalLabRow.AssociationStatus;
import com.repocare.backend.report.extraction.LogicalLabRow.Role;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class LogicalLabRowReconstructorTests {
    private final LogicalLabRowReconstructor reconstructor = new LogicalLabRowReconstructor();
    private static final double[] STANDARD = {0.10, 0.42, 0.58, 0.77};

    @Test void cleanOneLineRow() { assertRow(rows(record(0.2, STANDARD, "Test Alpha", "14", "g/dL", "13-17")), "Test Alpha", "14", "g/dL", "13-17"); }
    @Test void reversedColumns() { assertRow(rows(record(0.2, new double[] {0.77, 0.32, 0.48, 0.1}, "Test Alpha", "14", "g/dL", "13-17")), "Test Alpha", "14", "g/dL", "13-17"); }
    @Test void resultLabelReferenceUnitPermutation() { assertRow(rows(record(0.2, new double[] {0.32, 0.1, 0.77, 0.58}, "Test Alpha", "14", "g/dL", "13-17")), "Test Alpha", "14", "g/dL", "13-17"); }

    @Test void headerlessRepeatedTableInfersRoles() {
        List<PositionedText> data = new ArrayList<>();
        for (int i = 0; i < 3; i++) { data.addAll(record(0.2 + i * 0.06, new double[] {0.58, 0.77, 0.1, 0.32}, "Arbitrary " + (char) ('A' + i), "14", "fL", "13-17")); }
        assertThat(rows(data)).hasSize(3).allSatisfy(row -> {
            assertThat(row.associationStatus()).isEqualTo(AssociationStatus.RELIABLE);
            assertThat(row.resultText()).isEqualTo("14");
            assertThat(row.unitText()).isEqualTo("fL");
            assertThat(row.referenceText()).isEqualTo("13-17");
        });
    }

    @Test void genericHeadersAssistRolesWithOnlyOneMeasurement() {
        assertRow(rows(headed(record(0.2, STANDARD, "Arbitrary", "14", "g/dL", "13-17"))), "Arbitrary", "14", "g/dL", "13-17");
    }

    @Test void verticallyFragmentedChemistryRowsUseSplitHeaderColumnGeometry() {
        List<PositionedText> data = fragmentedChemistryTable();

        assertThat(rows(data)).filteredOn(row -> row.labelRegionText().equals("Blood Urea"))
                .singleElement().satisfies(row -> assertFragmentedRow(row, "22", "mg/dl", "10-45"));
        assertThat(rows(data)).filteredOn(row -> row.labelRegionText().equals("Serum Creatinine"))
                .singleElement().satisfies(row -> assertFragmentedRow(row, "0.9", "mg/dl", "0.5-1.5"));
        assertThat(rows(data)).filteredOn(row -> row.labelRegionText().equals("Uric Acid"))
                .singleElement().satisfies(row -> assertFragmentedRow(row, "6.5", "mg/dl", "3.5-6.5"));
        assertThat(rows(data)).filteredOn(row -> row.labelRegionText().equals("Direct Bilirubin"))
                .singleElement().satisfies(row -> assertFragmentedRow(row, "0.5", "mg/dl", "0-0.3"));
        assertThat(rows(data)).filteredOn(row -> row.labelRegionText().equals("Indirect Bilirubin"))
                .singleElement().satisfies(row -> assertFragmentedRow(row, "0.7", "mg/dl", "0-0.8"));
        assertThat(rows(data)).noneMatch(row -> row.labelRegionText().contains("Picrate")
                || row.labelRegionText().contains("Diazotized")
                || row.labelRegionText().contains("Caluclated"));
    }

    @Test void verticallySeparatedFragmentsAreNotBorrowedAcrossRows() {
        List<PositionedText> data = fragmentedHeader();
        data.add(fragment("label", "Blood Urea", .06, .14, .13));
        data.add(fragment("result", ": 22", .44, .147, .04));
        data.add(fragment("next-label", "Serum Creatinine", .06, .17, .16));
        data.add(fragment("next-result", ": 0.9", .44, .177, .04));
        data.add(fragment("unit-only", "mg/dl", .59, .199, .06));
        data.add(fragment("reference-only", "0.5-1.5", .72, .201, .08));

        assertThat(rows(data)).allSatisfy(row -> {
            assertThat(row.unitText()).isBlank();
            assertThat(row.referenceText()).isBlank();
        });
    }

    @Test void wrappedLabelBelow() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "Test", "14", "g/dL", "13-17"));
        data.add(e("below", "Alpha", 0.1, 0.23));
        assertRow(rows(data), "Test Alpha", "14", "g/dL", "13-17");
    }

    @Test void wrappedLabelAbove() {
        List<PositionedText> data = headed(record(0.23, STANDARD, "Alpha", "14", "g/dL", "13-17"));
        data.add(e("above", "Test", 0.1, 0.2));
        assertRow(rows(data), "Test Alpha", "14", "g/dL", "13-17");
    }

    @Test void multipleConsecutiveLabelLines() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "Test", "14", "g/dL", "13-17"));
        data.add(e("second", "Alpha", 0.1, 0.23));
        data.add(e("third", "Continuation", 0.1, 0.26));
        assertRow(rows(data), "Test Alpha Continuation", "14", "g/dL", "13-17");
    }

    @Test void bilingualStackedLabelPreservesBothLanguages() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "\u0627\u0644\u062f\u0645", "14", "g/dL", "13-17"));
        data.add(e("english", "Test Alpha", 0.1, 0.23));
        assertRow(rows(data), "\u0627\u0644\u062f\u0645 Test Alpha", "14", "g/dL", "13-17");
    }

    @Test void smallNegativeVerticalOverlapIsAllowed() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "Test", "14", "g/dL", "13-17"));
        data.add(e("below", "Alpha", 0.1, 0.219));
        assertRow(rows(data), "Test Alpha", "14", "g/dL", "13-17");
    }

    @Test void smallXAndYJitterDoesNotChangeAssociations() {
        List<PositionedText> data = headed(List.of(e("label", "Test Alpha", 0.103, 0.2),
                e("result", "14", 0.417, 0.203), e("unit", "g/dL", 0.582, 0.198), e("reference", "13-17", 0.769, 0.201)));
        assertRow(rows(data), "Test Alpha", "14", "g/dL", "13-17");
    }

    @Test void missingUnitIsValid() { assertRow(rows(headed(record(0.2, STANDARD, "Test Alpha", "14", "", "13-17"))), "Test Alpha", "14", "", "13-17"); }
    @Test void missingReferenceIsValid() { assertRow(rows(headed(record(0.2, STANDARD, "Test Alpha", "14", "g/dL", ""))), "Test Alpha", "14", "g/dL", ""); }

    @Test void optionalInterpretationIsSeparateFromResult() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "Test Alpha", "14", "g/dL", "13-17"));
        data.add(e("flag-header", "Flag", 0.68, 0.1));
        data.add(e("flag", "High", 0.68, 0.2));
        List<LogicalLabRow> rows = rows(data);
        assertRow(rows, "Test Alpha", "14", "g/dL", "13-17");
        assertThat(rows.get(0).interpretationText()).isEqualTo("High");
        assertThat(rows.get(0).sourceIdsByRole().get(Role.INTERPRETATION)).containsExactly("flag");
    }

    @Test void categoricalResultsAreStructuralRecords() {
        for (String categorical : List.of("Negative", "Positive", "Reactive", "Non-reactive", "Detected", "Not Detected")) {
            assertRow(rows(headed(record(0.2, STANDARD, "Example Test", categorical, "", ""))), "Example Test", categorical, "", "");
        }
    }

    @Test void categoricalNeighborCannotMergeIntoNumericRecord() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "Numeric Example", "14", "g/dL", "13-17"));
        data.addAll(record(0.23, STANDARD, "Independent Example", "Negative", "", ""));
        List<LogicalLabRow> rows = rows(data);
        assertThat(rows).hasSize(2);
        assertThat(rows).extracting(LogicalLabRow::labelRegionText).containsExactly("Numeric Example", "Independent Example");
        assertThat(rows).extracting(LogicalLabRow::resultText).containsExactly("14", "Negative");
    }

    @Test void consecutiveNumericRecordsKeepTheirOwnFields() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "Example A", "14", "g/dL", "13-17"));
        data.addAll(record(0.23, STANDARD, "Example B", "27", "mmol/L", "20-30"));
        List<LogicalLabRow> rows = rows(data);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).resultText()).isEqualTo("14");
        assertThat(rows.get(0).referenceText()).isEqualTo("13-17");
        assertThat(rows.get(1).resultText()).isEqualTo("27");
        assertThat(rows.get(1).referenceText()).isEqualTo("20-30");
    }

    @Test void ambiguousLabelBetweenMeasurementsDoesNotGuess() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "", "14", "g/dL", "13-17"));
        data.add(e("uncertain", "Example", 0.1, 0.23));
        data.addAll(record(0.26, STANDARD, "", "27", "g/dL", "20-30"));
        assertThat(rows(data)).hasSize(2).allSatisfy(row -> {
            assertThat(row.associationStatus()).isEqualTo(AssociationStatus.AMBIGUOUS);
            assertThat(row.labelRegionText()).isEmpty();
            assertThat(row.ambiguityReasons()).contains("COMPETING_LABEL_OWNERSHIP");
            assertThat(row.sourceIdsByRole().values().stream().flatMap(List::stream)).doesNotContain("uncertain");
        });
    }

    @Test void pageMetadataDoesNotAttach() {
        for (String metadata : List.of("Page1of5", "PrintedDate 2026-01-01", "Version 2", "Section Other")) {
            List<PositionedText> data = headed(record(0.2, STANDARD, "Test Alpha", "14", "g/dL", "13-17"));
            data.add(e("metadata", metadata, 0.1, 0.23));
            data.add(e("top", "Page 1", 0.1, 0.07));
            assertRow(rows(data), "Test Alpha", "14", "g/dL", "13-17");
        }
    }

    @Test void ordinaryProseIsUnassignedAndOriginalTextIsUntouched() {
        ExtractedPage page = new ExtractedPage(1, "Original heading\nOriginal prose", new PageLayout(List.of(
                e("prose", "The sample was discussed at the next visit.", 0.1, 0.2))));
        assertThat(reconstructor.reconstruct(page)).isEmpty();
        assertThat(page.text()).isEqualTo("Original heading\nOriginal prose");
    }

    @Test void separateTablesKeepDistinctRegionsAndPermutations() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "Example A", "14", "g/dL", "13-17"));
        double[] reverse = {0.77, 0.32, 0.48, 0.1};
        data.addAll(record(0.6, reverse, "Test Name", "Result", "Unit", "Reference"));
        data.addAll(record(0.7, reverse, "Example B", "27", "mmol/L", "20-30"));
        List<LogicalLabRow> rows = rows(data);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).regionId()).isNotEqualTo(rows.get(1).regionId());
        assertThat(rows.get(1).labelRegionText()).isEqualTo("Example B");
        assertThat(rows.get(1).resultText()).isEqualTo("27");
    }

    @Test void tokenAndLineEvidenceDoesNotDuplicateTextOrRows() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "", "14", "g/dL", "13-17"));
        data.add(new PositionedText("line", "Test Alpha", new BoundingBox(0.1, 0.2, 0.25, 0.22), TextGranularity.LINE, null, null));
        data.add(new PositionedText("token1", "Test", new BoundingBox(0.1, 0.2, 0.14, 0.22), TextGranularity.TOKEN, null, "line"));
        data.add(new PositionedText("token2", "Alpha", new BoundingBox(0.15, 0.2, 0.2, 0.22), TextGranularity.TOKEN, null, "line"));
        List<LogicalLabRow> rows = rows(data);
        assertRow(rows, "Test Alpha", "14", "g/dL", "13-17");
        assertThat(rows.get(0).sourceIdsByRole().get(Role.LABEL)).containsExactly("token1", "token2");
    }

    @Test void fragmentOnlyGlyphEvidenceWorks() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "", "14", "g/dL", "13-17"));
        addGlyphs(data, "Alpha", 0.1, 0.2);
        assertRow(rows(data), "Alpha", "14", "g/dL", "13-17");
    }

    @Test void partialTokenCoverageUsesOriginalLineWithoutFabricatingBoxes() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "", "14", "g/dL", "13-17"));
        data.add(new PositionedText("line", "Test Alpha", new BoundingBox(0.1, 0.2, 0.25, 0.22), TextGranularity.LINE, null, null));
        data.add(new PositionedText("partial", "Test", new BoundingBox(0.1, 0.2, 0.14, 0.22), TextGranularity.TOKEN, null, "line"));
        List<LogicalLabRow> rows = rows(data);
        assertRow(rows, "Test Alpha", "14", "g/dL", "13-17");
        assertThat(rows.get(0).sourceIdsByRole().get(Role.LABEL)).containsExactly("line");
    }

    @Test void uniformScalingAndTranslationProduceEquivalentRows() {
        List<PositionedText> original = headed(record(0.2, STANDARD, "Test Alpha", "14", "g/dL", "13-17"));
        List<PositionedText> scaled = original.stream().map(e -> {
            BoundingBox b = e.boundingBox();
            return new PositionedText(e.id(), e.text(), new BoundingBox(b.left() * 0.5 + 0.05, b.top() * 0.5 + 0.05,
                    b.right() * 0.5 + 0.05, b.bottom() * 0.5 + 0.05), e.granularity(), e.confidence(), e.sourceGroupId());
        }).toList();
        assertThat(rows(scaled)).isEqualTo(rows(original));
    }

    @Test void tightIdentifiersAreNotSplitIntoWords() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "", "14", "g/dL", "13-17"));
        addGlyphs(data, "ABC123xyz", 0.1, 0.2);
        assertRow(rows(data), "ABC123xyz", "14", "g/dL", "13-17");
    }

    @Test void rtlGlyphReadingAndDecodedEnglishArePreservedWithoutLatinPreference() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "", "14", "g/dL", "13-17"));
        String logical = "\u0627\u0644\u062f\u0645";
        for (int i = 0; i < logical.length(); i++) {
            double x = 0.1 + (logical.length() - 1 - i) * 0.007;
            data.add(new PositionedText("rtl-" + i, logical.substring(i, i + 1), new BoundingBox(x, 0.2, x + 0.006, 0.22), TextGranularity.FRAGMENT, null, null));
        }
        data.add(e("english", "English", 0.14, 0.2));
        assertRow(rows(data), logical + " English", "14", "g/dL", "13-17");
    }

    @Test void evidenceAndIdsAreDeterministicAcrossInputOrderAndPages() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "Test Alpha", "14", "g/dL", "13-17"));
        List<LogicalLabRow> expected = rows(data);
        Collections.reverse(data);
        assertThat(rows(data)).isEqualTo(expected);
        assertThat(reconstructor.reconstruct(new ExtractedPage(2, "", new PageLayout(data))))
                .allSatisfy(row -> { assertThat(row.pageNumber()).isEqualTo(2); assertThat(row.rowId()).startsWith("page-2-"); });
    }

    @Test void missingLayoutIsSafe() {
        assertThat(reconstructor.reconstruct(new ExtractedPage(1, "unchanged"))).isEmpty();
        assertThat(reconstructor.reconstruct(new ExtractedPage(1, "unchanged", new PageLayout(List.of())))).isEmpty();
    }

    @Test void wideSectionBannerCannotBecomeALabelContinuation() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "Example A", "14", "g/dL", "13-17"));
        data.add(new PositionedText("banner", "UNRELATED INFORMATION", new BoundingBox(0.1, 0.23, 0.9, 0.25), TextGranularity.LINE, null, null));
        assertRow(rows(data), "Example A", "14", "g/dL", "13-17");
    }

    @Test void ungroupedOverlappingTokenAndLineEvidenceStillDeduplicates() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "", "14", "g/dL", "13-17"));
        BoundingBox box = new BoundingBox(0.1, 0.2, 0.25, 0.22);
        data.add(new PositionedText("line", "Example", box, TextGranularity.LINE, null, null));
        data.add(new PositionedText("token", "Example", box, TextGranularity.TOKEN, null, null));
        List<LogicalLabRow> rows = rows(data);
        assertRow(rows, "Example", "14", "g/dL", "13-17");
        assertThat(rows.get(0).sourceIdsByRole().get(Role.LABEL)).containsExactly("token");
    }

    @Test void categoricalResultOnNextLineOwnsItsLabelWhenUnambiguous() {
        List<PositionedText> data = headed(record(0.2, STANDARD, "Numeric Example", "14", "g/dL", "13-17"));
        data.add(e("independent-label", "Independent Example", 0.1, 0.28));
        data.add(e("independent-result", "Negative", 0.42, 0.31));
        List<LogicalLabRow> rows = rows(data);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).labelRegionText()).isEqualTo("Numeric Example");
        assertThat(rows.get(1).labelRegionText()).isEqualTo("Independent Example");
        assertThat(rows.get(1).resultText()).isEqualTo("Negative");
        assertThat(rows.get(1).associationStatus()).isEqualTo(AssociationStatus.RELIABLE);
    }

    @Test void coarsePartialMultiColumnLineIsNotSplitIntoInventedCells() {
        List<PositionedText> data = headed(List.of());
        data.add(new PositionedText("line", "Example 14 g/dL 13-17", new BoundingBox(0.1, 0.2, 0.9, 0.22), TextGranularity.LINE, null, null));
        data.add(new PositionedText("token", "14", new BoundingBox(0.42, 0.2, 0.45, 0.22), TextGranularity.TOKEN, null, "line"));
        assertThat(rows(data)).isEmpty();
    }

    @Test void headerlessRepeatedParenthesizedReferencesEstablishAColumnFamily() {
        List<LogicalLabRow> actual = rows(parenthesizedTable(1, true, false));
        assertThat(actual).hasSize(4).allSatisfy(row -> assertThat(row.associationStatus()).isEqualTo(AssociationStatus.RELIABLE));
        assertThat(actual.get(0)).satisfies(row -> {
            assertThat(row.labelRegionText()).isEqualTo("Test Alpha");
            assertThat(row.resultText()).isEqualTo("12.2");
            assertThat(row.unitText()).isEqualTo("g/dL");
            assertThat(row.referenceText()).isEqualTo("11.7-16.0");
        });
        assertThat(actual.get(2).unitText()).isEqualTo("x10^6/uL");
        assertThat(actual.get(3).unitText()).isEqualTo("x10^3/uL");
    }

    @Test void distantChartTicksAndParenthesizedProseAreNotOwnedByTheMeasurement() {
        List<LogicalLabRow> actual = rows(parenthesizedTable(1, true, true));
        assertThat(actual).hasSize(4);
        assertThat(actual).allSatisfy(row -> {
            assertThat(row.labelRegionText()).doesNotContain("Chart");
            assertThat(row.unitText()).doesNotContain("FL");
            assertThat(row.referenceText()).doesNotContain("100");
            assertThat(row.sourceIdsByRole().values().stream().flatMap(List::stream))
                    .noneMatch(id -> id.startsWith("chart") || id.startsWith("prose"));
        });
    }

    @Test void unknownMarkerBeforeAStableResultDoesNotDestroyHeaderlessOwnership() {
        List<PositionedText> evidence = parenthesizedTable(1, true, false);
        evidence.add(p("unknown", "?", .235, .20, .01, 1));
        assertThat(rows(evidence).get(0)).satisfies(row -> {
            assertThat(row.resultText()).isEqualTo("12.2");
            assertThat(row.interpretationText()).isEmpty();
        });
    }

    @Test void oneParenthesizedMeasurementDoesNotEstablishAHeaderlessTable() {
        assertThat(rows(parenthesizedTable(1, false, false))).isEmpty();
    }

    @Test void competingResultGeometryDoesNotBecomeAReliableHeaderlessRecord() {
        List<PositionedText> evidence=parenthesizedTable(1,true,false);
        evidence.add(p("competing-result","99",.23,.20,.025,1));
        assertThat(rows(evidence)).extracting(LogicalLabRow::labelRegionText)
                .doesNotContain("Test Alpha");
    }

    @Test void scaledHeaderlessParenthesizedGeometryProducesEquivalentRows() {
        assertThat(rows(parenthesizedTable(.63, true, false))).extracting(LogicalLabRow::referenceText)
                .containsExactly("11.7-16.0", "35.0-47.0", "3.8-5.2", "3.6-10.7");
    }

    @Test void establishedHeaderlessSchemaReconstructsALaterCompleteRowAcrossChartNoise() {
        List<PositionedText> evidence = parenthesizedTable(1, true, false).stream()
                .filter(element -> !element.id().endsWith("3")).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        evidence.add(p("chart-gap", "200", .84, .32, .035, 1));
        evidence.add(p("chart-unit-gap", "FL", .90, .32, .02, 1));
        addParenthesizedRow(evidence, "later", "WBC-like Test", "6.2", "x10^3/uL", "3.6", "10.7", .36);

        assertThat(rows(evidence)).extracting(LogicalLabRow::labelRegionText)
                .containsExactly("Test Alpha", "Test Beta", "Test Gamma", "WBC-like Test");
    }

    @Test void establishedSchemaCanPassAStructurallyCompleteUnsupportedRow() {
        List<PositionedText> evidence = parenthesizedTable(1, true, false).stream()
                .filter(element -> !element.id().endsWith("3")).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        addParenthesizedRow(evidence, "unsupported", "Unsupported Metric", "79", "x10^3/uL", "18", "65", .34);
        evidence.add(p("gap", "300", .84, .37, .035, 1));
        addParenthesizedRow(evidence, "later", "Later Test", "6.2", "x10^3/uL", "3.6", "10.7", .40);

        assertThat(rows(evidence)).extracting(LogicalLabRow::labelRegionText)
                .contains("Unsupported Metric", "Later Test");
    }

    @Test void recognizedMarkerIsRetainedButSectionBoundaryStopsSchemaReuse() {
        List<PositionedText> evidence = parenthesizedTable(1, true, false).stream()
                .filter(element -> !element.id().endsWith("3")).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        evidence.add(p("high", "H", .24, .20, .01, 1));
        evidence.add(p("section", "Another Section", .05, .34, .15, 1));
        addParenthesizedRow(evidence, "after-section", "Later Test", "6.2", "x10^3/uL", "3.6", "10.7", .38);

        List<LogicalLabRow> actual = rows(evidence);
        assertThat(actual).filteredOn(row -> row.labelRegionText().equals("Test Alpha"))
                .singleElement().satisfies(row -> assertThat(row.interpretationText()).isEqualTo("H"));
        assertThat(actual).extracting(LogicalLabRow::labelRegionText).doesNotContain("Later Test");
    }

    @Test void combinedFlaggedResultKeepsEstablishedSchemaOpenForFollowingRows() {
        List<PositionedText> evidence = parenthesizedTable(1, true, false).stream()
                .filter(element -> !element.id().endsWith("3")).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        addParenthesizedRow(evidence, "flagged", "Flagged Test", "L 72.9", "fL", "79.0", "98.0", .36);
        addParenthesizedRow(evidence, "following", "Following Test", "23.9", "pg", "26.0", "34.0", .40);

        assertThat(rows(evidence)).filteredOn(row -> row.labelRegionText().equals("Flagged Test"))
                .singleElement().satisfies(row -> {
                    assertThat(row.resultText()).isEqualTo("72.9");
                    assertThat(row.interpretationText()).isEqualTo("L");
                    assertThat(row.unitText()).isEqualTo("fL");
                    assertThat(row.referenceText()).isEqualTo("79.0-98.0");
                });
        assertThat(rows(evidence)).extracting(LogicalLabRow::labelRegionText).contains("Following Test");
    }

    @Test void farRightChartRowsDoNotBreakThreeRowSchemaEstablishment() {
        List<PositionedText> evidence = new ArrayList<>();
        addParenthesizedRow(evidence, "first", "Test Alpha", "L 72.9", "fL", "79.0", "98.0", .20);
        evidence.add(p("chart-one", "100", .82, .22, .035, 1));
        evidence.add(p("chart-one-unit", "FL", .90, .22, .02, 1));
        addParenthesizedRow(evidence, "second", "Test Beta", "L 23.9", "pg", "26.0", "34.0", .24);
        evidence.add(p("chart-two", "200", .84, .26, .035, 1));
        addParenthesizedRow(evidence, "third", "Test Gamma", "32.8", "g/dL", "32.0", "36.0", .28);

        assertThat(rows(evidence)).extracting(LogicalLabRow::labelRegionText)
                .containsExactly("Test Alpha", "Test Beta", "Test Gamma");
    }

    @Test void establishedSchemaUsesColumnEdgesForDifferentWidthUnits() {
        List<PositionedText> evidence = parenthesizedTable(1, true, false).stream()
                .filter(element -> !element.id().endsWith("3"))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        addParenthesizedRow(evidence, "wide-unit", "Count Test", "364", "x10^3/uL", "150", "450", .36);

        assertThat(rows(evidence)).filteredOn(row -> row.labelRegionText().equals("Count Test"))
                .singleElement().satisfies(row -> {
                    assertThat(row.resultText()).isEqualTo("364");
                    assertThat(row.unitText()).isEqualTo("x10^3/uL");
                    assertThat(row.referenceText()).isEqualTo("150-450");
                });
    }

    @Test void leftSideInterveningTextStillPreventsSchemaEstablishment() {
        List<PositionedText> evidence = new ArrayList<>();
        addParenthesizedRow(evidence, "first", "Test Alpha", "12.2", "g/dL", "11.7", "16.0", .20);
        evidence.add(p("section", "New Section", .05, .22, .13, 1));
        addParenthesizedRow(evidence, "second", "Test Beta", "37.2", "%", "35.0", "47.0", .24);
        addParenthesizedRow(evidence, "third", "Test Gamma", "5.1", "x10^6/uL", "3.8", "5.2", .28);

        assertThat(rows(evidence)).isEmpty();
    }

    private List<PositionedText> parenthesizedTable(double scale, boolean repeated, boolean chartNoise) {
        List<PositionedText> evidence = new ArrayList<>();
        String[][] rows = {
                {"Test Alpha", "12.2", "g/dL", "11.7", "16.0"},
                {"Test Beta", "37.2", "%", "35.0", "47.0"},
                {"Test Gamma", "5.1", "x10^6/uL", "3.8", "5.2"},
                {"Test Delta", "6.2", "x10^3/uL", "3.6", "10.7"}
        };
        int count = repeated ? rows.length : 1;
        for (int index = 0; index < count; index++) {
            double y = .20 + index * .04;
            evidence.add(p("label" + index, rows[index][0], .05, y, .13, scale));
            evidence.add(p("colon" + index, ":", .21, y, .008, scale));
            evidence.add(p("result" + index, rows[index][1], .27, y, .035, scale));
            evidence.add(p("unit" + index, rows[index][2], .34, y, .09, scale));
            evidence.add(p("open" + index, "(" + rows[index][3], .47, y, .055, scale));
            evidence.add(p("maximum" + index, rows[index][4], .59, y, .045, scale));
            evidence.add(p("close" + index, ")", .67, y, .01, scale));
            if (chartNoise) {
                evidence.add(p("chart" + index, "100", .82, y, .035, scale));
                evidence.add(p("chart-unit" + index, "FL", .90, y, .02, scale));
            }
        }
        if (chartNoise) evidence.add(p("prose", "(arbitrary chart note)", .78, .38, .18, scale));
        return evidence;
    }

    private void addParenthesizedRow(List<PositionedText> evidence, String id, String label, String result,
            String unit, String minimum, String maximum, double y) {
        evidence.add(p(id + "-label", label, .05, y, .13, 1));
        evidence.add(p(id + "-colon", ":", .21, y, .008, 1));
        evidence.add(p(id + "-result", result, .27, y, .035, 1));
        evidence.add(p(id + "-unit", unit, .34, y, .09, 1));
        evidence.add(p(id + "-open", "(" + minimum, .47, y, .055, 1));
        evidence.add(p(id + "-maximum", maximum, .59, y, .045, 1));
        evidence.add(p(id + "-close", ")", .67, y, .01, 1));
    }

    private PositionedText p(String id, String text, double x, double y, double width, double scale) {
        return new PositionedText(id, text, new BoundingBox(x * scale, y * scale,
                (x + width) * scale, (y + .012) * scale), TextGranularity.TOKEN, null, null);
    }

    private void addGlyphs(List<PositionedText> data, String text, double x, double y) {
        for (int i = 0; i < text.length(); i++) {
            data.add(new PositionedText("glyph-" + i, text.substring(i, i + 1), new BoundingBox(x + i * 0.007, y, x + i * 0.007 + 0.006, y + 0.02), TextGranularity.FRAGMENT, null, null));
        }
    }
    private List<LogicalLabRow> rows(List<PositionedText> elements) { return reconstructor.reconstruct(new ExtractedPage(1, "legacy text", new PageLayout(elements))); }
    private List<PositionedText> headed(List<PositionedText> body) {
        List<PositionedText> result = new ArrayList<>(record(0.1, STANDARD, "Test Name", "Result", "Unit", "Reference"));
        result.addAll(body);
        return result;
    }
    private List<PositionedText> record(double y, double[] x, String label, String value, String unit, String reference) {
        List<PositionedText> result = new ArrayList<>();
        String[] text = {label, value, unit, reference};
        for (int i = 0; i < text.length; i++) { if (!text[i].isEmpty()) { result.add(e(y + "-" + i, text[i], x[i], y)); } }
        return result;
    }
    private PositionedText e(String id, String text, double x, double y) {
        return new PositionedText(id, text, new BoundingBox(x, y, x + 0.055, y + 0.02), TextGranularity.FRAGMENT, null, null);
    }
    private void assertRow(List<LogicalLabRow> rows, String label, String value, String unit, String reference) {
        assertThat(rows).hasSize(1);
        LogicalLabRow row = rows.get(0);
        assertThat(row.associationStatus()).isEqualTo(AssociationStatus.RELIABLE);
        assertThat(row.labelRegionText()).isEqualTo(label);
        assertThat(row.resultText()).isEqualTo(value);
        assertThat(row.unitText()).isEqualTo(unit);
        assertThat(row.referenceText()).isEqualTo(reference);
    }

    private void assertFragmentedRow(LogicalLabRow row, String value, String unit, String reference) {
        assertThat(row.associationStatus()).isEqualTo(AssociationStatus.RELIABLE);
        assertThat(row.resultText()).isEqualTo(value);
        assertThat(row.unitText()).isEqualTo(unit);
        assertThat(row.referenceText()).isEqualTo(reference);
    }

    private List<PositionedText> fragmentedChemistryTable() {
        List<PositionedText> data = fragmentedHeader();
        addFragmentedMeasurement(data, "urea", "Blood Urea", "22", null, "10-45", .14);
        addFragmentedMeasurement(data, "creatinine", "Serum Creatinine", "0.9", "Alkaline Picrate", "0.5-1.5", .17);
        addFragmentedMeasurement(data, "urate", "Uric Acid", "6.5", null, "3.5-6.5", .20);
        addFragmentedMeasurement(data, "direct", "Direct Bilirubin", "0.5", "Diazotized Sulphanilic Acid", "0-0.3", .23);
        addFragmentedMeasurement(data, "indirect", "Indirect Bilirubin", "0.7", "Caluclated", "0-0.8", .26);
        return data;
    }

    private List<PositionedText> fragmentedHeader() {
        return new ArrayList<>(List.of(
                fragment("parameter-header", "PARAMETER", .06, .10, .11),
                fragment("result-header", "RESULT", .44, .105, .07),
                fragment("method-unit-header", "METHUNITS", .56, .107, .11),
                fragment("reference-header", "REFERENCE RANGE", .72, .109, .17)));
    }

    private void addFragmentedMeasurement(List<PositionedText> data, String id, String label,
            String value, String method, String reference, double y) {
        data.add(fragment(id + "-label", label, .06, y, .18));
        data.add(fragment(id + "-result", ": " + value, .44, y + .007, .05));
        data.add(fragment(id + "-unit", "mg/dl", .59, y + .009, .06));
        if (method != null) {
            data.add(fragment(id + "-method", method, .06, y + .011, .20));
        }
        data.add(fragment(id + "-reference", reference, .72, y + .011, .09));
    }

    private PositionedText fragment(String id, String text, double x, double y, double width) {
        return new PositionedText(id, text, new BoundingBox(x, y, x + width, y + .01),
                TextGranularity.TOKEN, null, null);
    }
}
