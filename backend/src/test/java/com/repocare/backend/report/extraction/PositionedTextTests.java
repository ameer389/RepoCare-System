package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PositionedTextTests {
    @Test
    void nativeFragmentPreservesDecodedTextWithoutInventingConfidence() {
        String decoded = "  Haemoglobin\t\u0647\u064a\u0645\u0648\u063a\u0644\u0648\u0628\u064a\u0646\n";
        BoundingBox box = new BoundingBox(0.1, 0.2, 0.8, 0.3);
        PositionedText fragment = new PositionedText("fragment-1", decoded, box, TextGranularity.FRAGMENT, null, null);

        assertThat(fragment.id()).isEqualTo("fragment-1");
        assertThat(fragment.text()).isEqualTo(decoded);
        assertThat(fragment.boundingBox()).isEqualTo(box);
        assertThat(fragment.granularity()).isEqualTo(TextGranularity.FRAGMENT);
        assertThat(fragment.confidence()).isNull();
        assertThat(fragment.sourceGroupId()).isNull();
    }

    @Test
    void ocrTokensAndLinesCanRetainConfidenceAndGrouping() {
        for (TextGranularity granularity : new TextGranularity[] {TextGranularity.TOKEN, TextGranularity.LINE}) {
            PositionedText text = new PositionedText("element-1", "Negative", new BoundingBox(0, 0, 1, 1),
                    granularity, 0.97, "line-1");

            assertThat(text.text()).isEqualTo("Negative");
            assertThat(text.granularity()).isEqualTo(granularity);
            assertThat(text.confidence()).isEqualTo(0.97);
            assertThat(text.sourceGroupId()).isEqualTo("line-1");
        }
    }
}
