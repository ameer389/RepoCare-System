package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PdfBoxNativeSelectionRegressionTests {

    @Test
    void cleanFallbackWinsWhenVisualInjectsNarrativeMarkerIntoMeasurementRow() {
        String fallback = "Hb A1c (TURB) 3.8 % 2.9 - 4.2";
        String visual = "Hb Note: A1c (TURB) 3.8 % 2.9 - 4.2";

        assertThat(PdfBoxNativePdfTextExtractor.selectText(fallback, visual))
                .isEqualTo(fallback);
    }

    @Test
    void ordinaryNarrativeLineOutsideMeasurementDoesNotRejectVisualText() {
        String fallback = "Hb A1c (TURB) 3.8 % 2.9 - 4.2";
        String visual = """
                Hb A1c (TURB) 3.8 % 2.9 - 4.2
                Note: method information only
                """;

        assertThat(PdfBoxNativePdfTextExtractor.selectText(fallback, visual))
                .isEqualTo(visual);
    }
}