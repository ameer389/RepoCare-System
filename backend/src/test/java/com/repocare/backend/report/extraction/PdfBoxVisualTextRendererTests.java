package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PdfBoxVisualTextRendererTests {

    private final PdfBoxVisualTextRenderer renderer = new PdfBoxVisualTextRenderer();

    @Test
    void rendersReverseTableOrderAsVisualRow() {
        String rendered = renderer.render(List.of(
                fragment("39.00-49.80", 0.72, 0.90, 0.10, 0.13),
                fragment("44.00 %", 0.45, 0.60, 0.10, 0.13),
                fragment("Haematocrit", 0.10, 0.30, 0.10, 0.13)
        ), "fallback");

        assertThat(rendered).isEqualTo("Haematocrit 44.00 % 39.00-49.80");
    }

    @Test
    void rendersMultipleRowsSeparately() {
        String rendered = renderer.render(List.of(
                fragment("4.32-5.80", 0.72, 0.90, 0.10, 0.13),
                fragment("High", 0.62, 0.68, 0.10, 0.13),
                fragment("5.84 10*6/uL", 0.42, 0.58, 0.10, 0.13),
                fragment("RBC", 0.10, 0.18, 0.10, 0.13),
                fragment("26.10-32.20", 0.72, 0.90, 0.18, 0.21),
                fragment("Low", 0.62, 0.67, 0.18, 0.21),
                fragment("24.00 pg", 0.42, 0.56, 0.18, 0.21),
                fragment("MCH", 0.10, 0.18, 0.18, 0.21),
                fragment("30.40-35.10", 0.72, 0.90, 0.26, 0.29),
                fragment("31.90 g/dL", 0.42, 0.58, 0.26, 0.29),
                fragment("MCHC", 0.10, 0.20, 0.26, 0.29)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                RBC 5.84 10*6/uL High 4.32-5.80
                MCH 24.00 pg Low 26.10-32.20
                MCHC 31.90 g/dL 30.40-35.10""");
    }

    @Test
    void sameRowFragmentsSortLeftToRightRegardlessOfCollectionOrder() {
        String rendered = renderer.render(List.of(
                fragment("190.00 10*3/uL", 0.42, 0.62, 0.10, 0.13),
                fragment("171.00-357.00", 0.72, 0.92, 0.10, 0.13),
                fragment("Platelet Count", 0.10, 0.34, 0.10, 0.13)
        ), "fallback");

        assertThat(rendered).isEqualTo("Platelet Count 190.00 10*3/uL 171.00-357.00");
    }

    @Test
    void slightVerticalMisalignmentClustersIntoSameRow() {
        String rendered = renderer.render(List.of(
                fragment("WBC", 0.10, 0.18, 0.100, 0.130),
                fragment("5.20 10*3/uL", 0.42, 0.58, 0.105, 0.135),
                fragment("3.77-11.70", 0.72, 0.90, 0.095, 0.125)
        ), "fallback");

        assertThat(rendered).isEqualTo("WBC 5.20 10*3/uL 3.77-11.70");
    }

    @Test
    void closeButDistinctRowsDoNotMerge() {
        String rendered = renderer.render(List.of(
                fragment("MCH", 0.10, 0.18, 0.100, 0.125),
                fragment("24.00 pg", 0.42, 0.56, 0.100, 0.125),
                fragment("MCHC", 0.10, 0.20, 0.140, 0.165),
                fragment("31.90 g/dL", 0.42, 0.58, 0.140, 0.165)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                MCH 24.00 pg
                MCHC 31.90 g/dL""");
    }

    @Test
    void mixedArabicAndEnglishFragmentsKeepVisualColumnOrder() {
        String rendered = renderer.render(List.of(
                fragment("44.00 %", 0.42, 0.56, 0.10, 0.13),
                fragment("تحليل", 0.62, 0.70, 0.10, 0.13),
                fragment("Haematocrit", 0.10, 0.30, 0.10, 0.13),
                fragment("39.00-49.80", 0.75, 0.92, 0.10, 0.13)
        ), "fallback");

        assertThat(rendered).isEqualTo("Haematocrit 44.00 % تحليل 39.00-49.80");
    }

    @Test
    void wrappedSingleColumnContinuationMergesIntoPreviousTableRowConservatively() {
        String rendered = renderer.render(List.of(
                fragment("Alanine", 0.10, 0.24, 0.100, 0.130),
                fragment("15.00 U/L", 0.42, 0.56, 0.100, 0.130),
                fragment("0.00-55.00", 0.72, 0.90, 0.100, 0.130),
                fragment("Aminotransferase", 0.10, 0.30, 0.145, 0.175),
                fragment("Triglycerides", 0.10, 0.30, 0.240, 0.270),
                fragment("0.78 mmol/L", 0.42, 0.58, 0.240, 0.270)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Alanine Aminotransferase 15.00 U/L 0.00-55.00
                Triglycerides 0.78 mmol/L""");
    }

    @Test
    void reversedTableColumnsNormalizeByHeaderSemantics() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.28, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.92, 0.05, 0.08),
                fragment("39.00-49.80", 0.10, 0.28, 0.12, 0.15),
                fragment("44.00 %", 0.45, 0.58, 0.12, 0.15),
                fragment("Haematocrit", 0.72, 0.92, 0.12, 0.15)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                Haematocrit 44.00 % 39.00-49.80""");
    }

    @Test
    void fourColumnLabTableNormalizesInterpretationBeforeReference() {
        String rendered = renderer.render(List.of(
                fragment("Reference Range", 0.10, 0.30, 0.05, 0.08),
                fragment("Interpretation", 0.36, 0.50, 0.05, 0.08),
                fragment("Result", 0.55, 0.68, 0.05, 0.08),
                fragment("Test Name", 0.76, 0.94, 0.05, 0.08),
                fragment("4.32-5.80", 0.10, 0.30, 0.12, 0.15),
                fragment("High", 0.36, 0.50, 0.12, 0.15),
                fragment("5.84 10*6/uL", 0.55, 0.68, 0.12, 0.15),
                fragment("RBC", 0.76, 0.94, 0.12, 0.15)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Range Interpretation Result Test Name
                RBC 5.84 10*6/uL High 4.32-5.80""");
    }

    @Test
    void arbitraryColumnOrderStillUsesSemanticRoleOrder() {
        String rendered = renderer.render(List.of(
                fragment("Result", 0.10, 0.24, 0.05, 0.08),
                fragment("Test", 0.35, 0.50, 0.05, 0.08),
                fragment("Reference Range", 0.62, 0.88, 0.05, 0.08),
                fragment("76.00 U/L", 0.10, 0.24, 0.12, 0.15),
                fragment("Alkaline Phosphatase", 0.35, 0.50, 0.12, 0.15),
                fragment("40.00-150.00", 0.62, 0.88, 0.12, 0.15)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Result Test Reference Range
                Alkaline Phosphatase 76.00 U/L 40.00-150.00""");
    }

    @Test
    void leftToRightHeaderOrderAlsoNormalizesCorrectly() {
        String rendered = renderer.render(List.of(
                fragment("Test Name", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Reference", 0.70, 0.90, 0.05, 0.08),
                fragment("MCHC", 0.10, 0.30, 0.12, 0.15),
                fragment("31.90 g/dL", 0.45, 0.58, 0.12, 0.15),
                fragment("30.40-35.10", 0.70, 0.90, 0.12, 0.15)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Test Name Result Reference
                MCHC 31.90 g/dL 30.40-35.10""");
    }

    @Test
    void bilingualTestNameCellDoesNotInterleaveWithResultOrReferenceColumns() {
        String rendered = renderer.render(List.of(
                fragment("Reference Range", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("<1.55", 0.10, 0.30, 0.12, 0.15),
                fragment("1.36 mmol/L", 0.45, 0.58, 0.12, 0.15),
                fragment("كوليسترول", 0.72, 0.80, 0.12, 0.15),
                fragment("Cholesterol (HDL)", 0.82, 0.94, 0.12, 0.15)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Range Result Test Name
                Cholesterol (HDL) كوليسترول 1.36 mmol/L <1.55""");
    }

    @Test
    void wrappedTestNameContinuationMergesIntoTableRecord() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("0.00-55.00", 0.10, 0.30, 0.12, 0.15),
                fragment("15.00 U/L", 0.45, 0.58, 0.12, 0.15),
                fragment("Alanine", 0.72, 0.94, 0.12, 0.15),
                fragment("Aminotransferase", 0.72, 0.94, 0.165, 0.195),
                fragment("0.00-1.70", 0.10, 0.30, 0.26, 0.29),
                fragment("0.78 mmol/L", 0.45, 0.58, 0.26, 0.29),
                fragment("Triglycerides", 0.72, 0.94, 0.26, 0.29)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                Alanine Aminotransferase 15.00 U/L 0.00-55.00
                Triglycerides 0.78 mmol/L 0.00-1.70""");
    }

    @Test
    void explicitHeaderTableAttachesStructuredRowToLabelContinuationBelow() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("13.00-17.00", 0.10, 0.30, 0.12, 0.15),
                fragment("14.00 g/dL", 0.45, 0.58, 0.12, 0.15),
                fragment("هيموغلوبين", 0.72, 0.94, 0.12, 0.15),
                fragment("Haemoglobin", 0.72, 0.94, 0.21, 0.24)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                Haemoglobin هيموغلوبين 14.00 g/dL 13.00-17.00""");
    }

    @Test
    void explicitHeaderTableAttachesStructuredRowToLabelContinuationBelowWithSlightVerticalOverlap() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("13.00-17.00", 0.10, 0.30, 0.120, 0.150),
                fragment("14.00 g/dL", 0.45, 0.58, 0.120, 0.150),
                fragment("LocalLabel", 0.72, 0.94, 0.120, 0.150),
                fragment("Haemoglobin", 0.72, 0.94, 0.148, 0.178)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                LocalLabel Haemoglobin 14.00 g/dL 13.00-17.00""");
    }

    @Test
    void explicitHeaderTableAttachesLabelContinuationAboveStructuredRow() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("WBC", 0.72, 0.94, 0.12, 0.15),
                fragment("3.77-11.70", 0.10, 0.30, 0.21, 0.24),
                fragment("5.20 10*3/uL", 0.45, 0.58, 0.21, 0.24),
                fragment("كريات الدم البيضاء", 0.72, 0.94, 0.21, 0.24)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                WBC كريات الدم البيضاء 5.20 10*3/uL 3.77-11.70""");
    }

    @Test
    void explicitHeaderTableAttachesLabelContinuationAboveStructuredRowWithSlightVerticalOverlap() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("WBC", 0.72, 0.94, 0.120, 0.150),
                fragment("3.77-11.70", 0.10, 0.30, 0.148, 0.178),
                fragment("5.20 10*3/uL", 0.45, 0.58, 0.148, 0.178),
                fragment("LocalLabel", 0.72, 0.94, 0.148, 0.178)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                LocalLabel WBC 5.20 10*3/uL 3.77-11.70""");
    }

    @Test
    void explicitHeaderTableDoesNotAttachLabelContinuationWithExcessiveVerticalOverlap() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("13.00-17.00", 0.10, 0.30, 0.120, 0.150),
                fragment("14.00 g/dL", 0.45, 0.58, 0.120, 0.150),
                fragment("LocalLabel", 0.72, 0.94, 0.120, 0.150),
                fragment("Haemoglobin", 0.72, 0.94, 0.144, 0.174)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                LocalLabel 14.00 g/dL 13.00-17.00
                Haemoglobin""");
    }

    @Test
    void explicitHeaderTableAttachesMultipleEnglishLabelContinuationRows() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("0.00-55.00", 0.10, 0.30, 0.12, 0.15),
                fragment("15.00 U/L", 0.45, 0.58, 0.12, 0.15),
                fragment("Alanine", 0.72, 0.94, 0.12, 0.15),
                fragment("Amino", 0.72, 0.94, 0.21, 0.24),
                fragment("Transferase", 0.72, 0.94, 0.30, 0.33)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                Alanine Amino Transferase 15.00 U/L 0.00-55.00""");
    }

    @Test
    void explicitHeaderTableDoesNotGuessAmbiguousLabelBetweenTwoMeasurements() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("13.00-17.00", 0.10, 0.30, 0.12, 0.15),
                fragment("14.00 g/dL", 0.45, 0.58, 0.12, 0.15),
                fragment("Haemoglobin", 0.72, 0.94, 0.21, 0.24),
                fragment("3.77-11.70", 0.10, 0.30, 0.30, 0.33),
                fragment("5.20 10*3/uL", 0.45, 0.58, 0.30, 0.33)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                14.00 g/dL 13.00-17.00
                Haemoglobin
                5.20 10*3/uL 3.77-11.70""");
    }

    @Test
    void explicitHeaderTableDoesNotAttachFooterLikeTextNearTable() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("13.00-17.00", 0.10, 0.30, 0.12, 0.15),
                fragment("14.00 g/dL", 0.45, 0.58, 0.12, 0.15),
                fragment("Haemoglobin", 0.72, 0.94, 0.12, 0.15),
                fragment("Page1of5", 0.72, 0.94, 0.21, 0.24)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                Haemoglobin 14.00 g/dL 13.00-17.00
                Page1of5""");
    }

    @Test
    void repeatedHeadersInferColumnsForEachRegion() {
        String rendered = renderer.render(List.of(
                fragment("Reference", 0.10, 0.30, 0.05, 0.08),
                fragment("Result", 0.45, 0.58, 0.05, 0.08),
                fragment("Test Name", 0.72, 0.94, 0.05, 0.08),
                fragment("13.00-17.00", 0.10, 0.30, 0.12, 0.15),
                fragment("14.00 g/dL", 0.45, 0.58, 0.12, 0.15),
                fragment("Haemoglobin", 0.72, 0.94, 0.12, 0.15),
                fragment("Test Name", 0.10, 0.30, 0.35, 0.38),
                fragment("Result", 0.45, 0.58, 0.35, 0.38),
                fragment("Reference", 0.70, 0.90, 0.35, 0.38),
                fragment("MCH", 0.10, 0.30, 0.42, 0.45),
                fragment("24.00 pg", 0.45, 0.58, 0.42, 0.45),
                fragment("26.10-32.20", 0.70, 0.90, 0.42, 0.45)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Reference Result Test Name
                Haemoglobin 14.00 g/dL 13.00-17.00
                Test Name Result Reference
                MCH 24.00 pg 26.10-32.20""");
    }

    @Test
    void headerlessReversedTableInfersSemanticColumnRoles() {
        String rendered = renderer.render(List.of(
                fragment("39.00-49.80", 0.10, 0.28, 0.10, 0.13),
                fragment("44.00", 0.38, 0.48, 0.10, 0.13),
                fragment("%", 0.56, 0.60, 0.10, 0.13),
                fragment("Haematocrit", 0.72, 0.92, 0.10, 0.13),
                fragment("4.32-5.80", 0.10, 0.28, 0.18, 0.21),
                fragment("5.84", 0.38, 0.48, 0.18, 0.21),
                fragment("10*6/uL", 0.56, 0.66, 0.18, 0.21),
                fragment("RBC", 0.72, 0.80, 0.18, 0.21),
                fragment("171.00-357.00", 0.10, 0.28, 0.26, 0.29),
                fragment("190.00", 0.38, 0.50, 0.26, 0.29),
                fragment("10*3/uL", 0.56, 0.66, 0.26, 0.29),
                fragment("Platelet Count", 0.72, 0.94, 0.26, 0.29)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Haematocrit 44.00 % 39.00-49.80
                RBC 5.84 10*6/uL 4.32-5.80
                Platelet Count 190.00 10*3/uL 171.00-357.00""");
    }

    @Test
    void differentHeaderlessColumnPermutationStillInfersSemanticRoles() {
        String rendered = renderer.render(List.of(
                fragment("44.00", 0.10, 0.20, 0.10, 0.13),
                fragment("Haematocrit", 0.34, 0.54, 0.10, 0.13),
                fragment("39.00-49.80", 0.62, 0.80, 0.10, 0.13),
                fragment("%", 0.88, 0.92, 0.10, 0.13),
                fragment("5.84", 0.10, 0.20, 0.18, 0.21),
                fragment("RBC", 0.34, 0.42, 0.18, 0.21),
                fragment("4.32-5.80", 0.62, 0.80, 0.18, 0.21),
                fragment("10*6/uL", 0.88, 0.98, 0.18, 0.21),
                fragment("190.00", 0.10, 0.22, 0.26, 0.29),
                fragment("Platelet Count", 0.34, 0.56, 0.26, 0.29),
                fragment("171.00-357.00", 0.62, 0.82, 0.26, 0.29),
                fragment("10*3/uL", 0.88, 0.98, 0.26, 0.29)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Haematocrit 44.00 % 39.00-49.80
                RBC 5.84 10*6/uL 4.32-5.80
                Platelet Count 190.00 10*3/uL 171.00-357.00""");
    }

    @Test
    void isolatedHeaderlessLabLookingRowKeepsPhysicalOrder() {
        String rendered = renderer.render(List.of(
                fragment("39.00-49.80", 0.10, 0.28, 0.10, 0.13),
                fragment("44.00", 0.38, 0.48, 0.10, 0.13),
                fragment("%", 0.56, 0.60, 0.10, 0.13),
                fragment("Haematocrit", 0.72, 0.92, 0.10, 0.13)
        ), "fallback");

        assertThat(rendered).isEqualTo("39.00-49.80 44.00 % Haematocrit");
    }

    @Test
    void ordinaryPositionedProseKeepsPhysicalReadingOrder() {
        String rendered = renderer.render(List.of(
                fragment("Patient", 0.10, 0.20, 0.10, 0.13),
                fragment("visited", 0.24, 0.34, 0.10, 0.13),
                fragment("clinic", 0.38, 0.48, 0.10, 0.13),
                fragment("Sample", 0.10, 0.20, 0.18, 0.21),
                fragment("received", 0.24, 0.38, 0.18, 0.21),
                fragment("today", 0.42, 0.52, 0.18, 0.21),
                fragment("Report", 0.10, 0.20, 0.26, 0.29),
                fragment("reviewed", 0.24, 0.38, 0.26, 0.29),
                fragment("by lab", 0.42, 0.52, 0.26, 0.29)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Patient visited clinic
                Sample received today
                Report reviewed by lab""");
    }

    @Test
    void mixedArabicAndEnglishHeaderlessTableInfersRolesStructurally() {
        String rendered = renderer.render(List.of(
                fragment("13.00-17.00", 0.10, 0.28, 0.10, 0.13),
                fragment("14.00", 0.38, 0.48, 0.10, 0.13),
                fragment("g/dL", 0.56, 0.64, 0.10, 0.13),
                fragment("ط®ط¶ط§ط¨", 0.72, 0.80, 0.10, 0.13),
                fragment("Haemoglobin", 0.82, 0.98, 0.10, 0.13),
                fragment("0.00-55.00", 0.10, 0.28, 0.18, 0.21),
                fragment("15.00", 0.38, 0.48, 0.18, 0.21),
                fragment("U/L", 0.56, 0.62, 0.18, 0.21),
                fragment("ط§ظ†ط²ظٹظ…", 0.72, 0.80, 0.18, 0.21),
                fragment("Alanine Aminotransferase", 0.82, 1.00, 0.18, 0.21),
                fragment("0.00-1.70", 0.10, 0.28, 0.26, 0.29),
                fragment("0.78", 0.38, 0.48, 0.26, 0.29),
                fragment("mmol/L", 0.56, 0.66, 0.26, 0.29),
                fragment("ط¯ظ‡ظˆظ†", 0.72, 0.80, 0.26, 0.29),
                fragment("Triglycerides", 0.82, 0.98, 0.26, 0.29)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Haemoglobin ط®ط¶ط§ط¨ 14.00 g/dL 13.00-17.00
                Alanine Aminotransferase ط§ظ†ط²ظٹظ… 15.00 U/L 0.00-55.00
                Triglycerides ط¯ظ‡ظˆظ† 0.78 mmol/L 0.00-1.70""");
    }

    @Test
    void ambiguousHeaderlessLayoutKeepsPhysicalOrder() {
        String rendered = renderer.render(List.of(
                fragment("7.10", 0.10, 0.20, 0.10, 0.13),
                fragment("Alpha", 0.34, 0.48, 0.10, 0.13),
                fragment("8.20", 0.62, 0.72, 0.10, 0.13),
                fragment("9.30", 0.10, 0.20, 0.18, 0.21),
                fragment("Beta", 0.34, 0.48, 0.18, 0.21),
                fragment("10.40", 0.62, 0.72, 0.18, 0.21),
                fragment("11.50", 0.10, 0.20, 0.26, 0.29),
                fragment("Gamma", 0.34, 0.48, 0.26, 0.29),
                fragment("12.60", 0.62, 0.72, 0.26, 0.29)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                7.10 Alpha 8.20
                9.30 Beta 10.40
                11.50 Gamma 12.60""");
    }

    @Test
    void headerlessInferenceToleratesOptionalMissingCells() {
        String rendered = renderer.render(List.of(
                fragment("39.00-49.80", 0.10, 0.28, 0.10, 0.13),
                fragment("44.00", 0.38, 0.48, 0.10, 0.13),
                fragment("%", 0.56, 0.60, 0.10, 0.13),
                fragment("Haematocrit", 0.72, 0.92, 0.10, 0.13),
                fragment("5.84", 0.38, 0.48, 0.18, 0.21),
                fragment("10*6/uL", 0.56, 0.66, 0.18, 0.21),
                fragment("RBC", 0.72, 0.80, 0.18, 0.21),
                fragment("171.00-357.00", 0.10, 0.28, 0.26, 0.29),
                fragment("190.00", 0.38, 0.50, 0.26, 0.29),
                fragment("Platelet Count", 0.72, 0.94, 0.26, 0.29),
                fragment("13.00-17.00", 0.10, 0.28, 0.34, 0.37),
                fragment("14.00", 0.38, 0.48, 0.34, 0.37),
                fragment("g/dL", 0.56, 0.64, 0.34, 0.37),
                fragment("Haemoglobin", 0.72, 0.92, 0.34, 0.37)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Haematocrit 44.00 % 39.00-49.80
                RBC 5.84 10*6/uL
                Platelet Count 190.00 171.00-357.00
                Haemoglobin 14.00 g/dL 13.00-17.00""");
    }

    @Test
    void headerlessInferenceToleratesSmallXJitter() {
        String rendered = renderer.render(List.of(
                fragment("39.00-49.80", 0.10, 0.28, 0.10, 0.13),
                fragment("44.00", 0.38, 0.48, 0.10, 0.13),
                fragment("%", 0.56, 0.60, 0.10, 0.13),
                fragment("Haematocrit", 0.72, 0.92, 0.10, 0.13),
                fragment("4.32-5.80", 0.12, 0.30, 0.18, 0.21),
                fragment("5.84", 0.39, 0.49, 0.18, 0.21),
                fragment("10*6/uL", 0.57, 0.67, 0.18, 0.21),
                fragment("RBC", 0.74, 0.82, 0.18, 0.21),
                fragment("171.00-357.00", 0.09, 0.27, 0.26, 0.29),
                fragment("190.00", 0.36, 0.48, 0.26, 0.29),
                fragment("10*3/uL", 0.55, 0.65, 0.26, 0.29),
                fragment("Platelet Count", 0.71, 0.93, 0.26, 0.29)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Haematocrit 44.00 % 39.00-49.80
                RBC 5.84 10*6/uL 4.32-5.80
                Platelet Count 190.00 10*3/uL 171.00-357.00""");
    }

    @Test
    void headerlessInferenceMergesWrappedLabelContinuationRows() {
        String rendered = renderer.render(List.of(
                fragment("0.00-55.00", 0.10, 0.28, 0.10, 0.13),
                fragment("15.00", 0.38, 0.48, 0.10, 0.13),
                fragment("U/L", 0.56, 0.62, 0.10, 0.13),
                fragment("Alanine", 0.72, 0.92, 0.10, 0.13),
                fragment("Aminotransferase", 0.72, 0.94, 0.19, 0.22),
                fragment("0.00-1.70", 0.10, 0.28, 0.30, 0.33),
                fragment("0.78", 0.38, 0.48, 0.30, 0.33),
                fragment("mmol/L", 0.56, 0.66, 0.30, 0.33),
                fragment("Triglycerides", 0.72, 0.94, 0.30, 0.33),
                fragment("5.00-34.00", 0.10, 0.28, 0.40, 0.43),
                fragment("32.00", 0.38, 0.48, 0.40, 0.43),
                fragment("U/L", 0.56, 0.62, 0.40, 0.43),
                fragment("Aspartate", 0.72, 0.92, 0.40, 0.43),
                fragment("Aminotransferase", 0.72, 0.94, 0.49, 0.52)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Alanine Aminotransferase 15.00 U/L 0.00-55.00
                Triglycerides 0.78 mmol/L 0.00-1.70
                Aspartate Aminotransferase 32.00 U/L 5.00-34.00""");
    }

    @Test
    void headerlessInferenceAttachesStructuredRowToLabelContinuationBelow() {
        String rendered = renderer.render(List.of(
                fragment("13.00-17.00", 0.10, 0.28, 0.10, 0.13),
                fragment("14.00", 0.38, 0.48, 0.10, 0.13),
                fragment("g/dL", 0.56, 0.64, 0.10, 0.13),
                fragment("هيموغلوبين", 0.72, 0.94, 0.10, 0.13),
                fragment("Haemoglobin", 0.72, 0.94, 0.19, 0.22),
                fragment("3.77-11.70", 0.10, 0.28, 0.30, 0.33),
                fragment("5.20", 0.38, 0.48, 0.30, 0.33),
                fragment("10*3/uL", 0.56, 0.66, 0.30, 0.33),
                fragment("WBC", 0.72, 0.82, 0.30, 0.33),
                fragment("171.00-357.00", 0.10, 0.28, 0.40, 0.43),
                fragment("190.00", 0.38, 0.50, 0.40, 0.43),
                fragment("10*3/uL", 0.56, 0.66, 0.40, 0.43),
                fragment("Platelet Count", 0.72, 0.94, 0.40, 0.43)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Haemoglobin هيموغلوبين 14.00 g/dL 13.00-17.00
                WBC 5.20 10*3/uL 3.77-11.70
                Platelet Count 190.00 10*3/uL 171.00-357.00""");
    }

    @Test
    void headerlessInferenceAttachesLabelContinuationAboveStructuredRow() {
        String rendered = renderer.render(List.of(
                fragment("WBC", 0.72, 0.82, 0.10, 0.13),
                fragment("3.77-11.70", 0.10, 0.28, 0.19, 0.22),
                fragment("5.20", 0.38, 0.48, 0.19, 0.22),
                fragment("10*3/uL", 0.56, 0.66, 0.19, 0.22),
                fragment("كريات الدم البيضاء", 0.72, 0.94, 0.19, 0.22),
                fragment("13.00-17.00", 0.10, 0.28, 0.30, 0.33),
                fragment("14.00", 0.38, 0.48, 0.30, 0.33),
                fragment("g/dL", 0.56, 0.64, 0.30, 0.33),
                fragment("Haemoglobin", 0.72, 0.94, 0.30, 0.33),
                fragment("171.00-357.00", 0.10, 0.28, 0.40, 0.43),
                fragment("190.00", 0.38, 0.50, 0.40, 0.43),
                fragment("10*3/uL", 0.56, 0.66, 0.40, 0.43),
                fragment("Platelet Count", 0.72, 0.94, 0.40, 0.43)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                WBC كريات الدم البيضاء 5.20 10*3/uL 3.77-11.70
                Haemoglobin 14.00 g/dL 13.00-17.00
                Platelet Count 190.00 10*3/uL 171.00-357.00""");
    }

    @Test
    void headerlessInferenceDoesNotAttachLabelBetweenTwoPossibleMeasurements() {
        String rendered = renderer.render(List.of(
                fragment("13.00-17.00", 0.10, 0.28, 0.10, 0.13),
                fragment("14.00", 0.38, 0.48, 0.10, 0.13),
                fragment("g/dL", 0.56, 0.64, 0.10, 0.13),
                fragment("هيموغلوبين", 0.72, 0.94, 0.10, 0.13),
                fragment("Haemoglobin", 0.72, 0.94, 0.19, 0.22),
                fragment("3.77-11.70", 0.10, 0.28, 0.28, 0.31),
                fragment("5.20", 0.38, 0.48, 0.28, 0.31),
                fragment("10*3/uL", 0.56, 0.66, 0.28, 0.31),
                fragment("كريات الدم البيضاء", 0.72, 0.94, 0.28, 0.31),
                fragment("171.00-357.00", 0.10, 0.28, 0.38, 0.41),
                fragment("190.00", 0.38, 0.50, 0.38, 0.41),
                fragment("10*3/uL", 0.56, 0.66, 0.38, 0.41),
                fragment("Platelet Count", 0.72, 0.94, 0.38, 0.41)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                هيموغلوبين 14.00 g/dL 13.00-17.00
                Haemoglobin
                كريات الدم البيضاء 5.20 10*3/uL 3.77-11.70
                Platelet Count 190.00 10*3/uL 171.00-357.00""");
    }

    @Test
    void headerlessInferenceOnlyReordersLocalTableRegion() {
        String rendered = renderer.render(List.of(
                fragment("Patient summary", 0.10, 0.34, 0.02, 0.05),
                fragment("39.00-49.80", 0.10, 0.28, 0.10, 0.13),
                fragment("44.00", 0.38, 0.48, 0.10, 0.13),
                fragment("%", 0.56, 0.60, 0.10, 0.13),
                fragment("Haematocrit", 0.72, 0.92, 0.10, 0.13),
                fragment("4.32-5.80", 0.10, 0.28, 0.18, 0.21),
                fragment("5.84", 0.38, 0.48, 0.18, 0.21),
                fragment("10*6/uL", 0.56, 0.66, 0.18, 0.21),
                fragment("RBC", 0.72, 0.80, 0.18, 0.21),
                fragment("171.00-357.00", 0.10, 0.28, 0.26, 0.29),
                fragment("190.00", 0.38, 0.50, 0.26, 0.29),
                fragment("10*3/uL", 0.56, 0.66, 0.26, 0.29),
                fragment("Platelet Count", 0.72, 0.94, 0.26, 0.29),
                fragment("Reviewed by laboratory", 0.10, 0.40, 0.36, 0.39)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                Patient summary
                Haematocrit 44.00 % 39.00-49.80
                RBC 5.84 10*6/uL 4.32-5.80
                Platelet Count 190.00 10*3/uL 171.00-357.00
                Reviewed by laboratory""");
    }

    @Test
    void compactNumericUnitCellsRestoreGenericBoundaryWithoutOverSpacingText() {
        String rendered = renderer.render(List.of(
                fragment("76.00U/L", 0.10, 0.24, 0.10, 0.13),
                fragment("190.0010*3/uL", 0.10, 0.30, 0.18, 0.21),
                fragment("Page4of5", 0.10, 0.24, 0.26, 0.29),
                fragment("VitaminD", 0.10, 0.24, 0.34, 0.37)
        ), "fallback");

        assertThat(rendered).isEqualTo("""
                76.00 U/L
                190.00 10*3/uL
                Page4of5
                VitaminD""");
    }

    @Test
    void noMeaningfulGeometryFallsBackToPlainText() {
        String rendered = renderer.render(List.of(), "plain stripper text");

        assertThat(rendered).isEqualTo("plain stripper text");
    }

    private PdfBoxVisualTextRenderer.TextFragment fragment(String text, double minX, double maxX, double minY, double maxY) {
        return PdfBoxVisualTextRenderer.fragment(text, minX, maxX, minY, maxY);
    }
}
