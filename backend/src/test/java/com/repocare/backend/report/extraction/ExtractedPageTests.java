package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class ExtractedPageTests {
    @Test
    void twoArgumentConstructorPreservesPageTextAndEqualityWithMissingLayout() {
        String text = "  Haemoglobin 15 g/dL 13-17\n";
        ExtractedPage page = new ExtractedPage(2, text);

        assertThat(page.pageNumber()).isEqualTo(2);
        assertThat(page.text()).isEqualTo(text);
        assertThat(page.layout()).isNull();
        assertThat(page).isEqualTo(new ExtractedPage(2, text));
        assertThat(page).isEqualTo(new ExtractedPage(2, text, null));
        assertThat(page.hashCode()).isEqualTo(new ExtractedPage(2, text, null).hashCode());
    }

    @Test
    void retainsNullTextNormalizationAndOneBasedPageValidation() {
        assertThat(new ExtractedPage(1, null).text()).isEmpty();
        assertThat(new ExtractedPage(1, null, new PageLayout(List.of())).text()).isEmpty();
        assertThatThrownBy(() -> new ExtractedPage(0, "text")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExtractedPage(-1, "text", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void optionalLayoutDoesNotChangePageOrDocumentText() {
        PageLayout layout = new PageLayout(List.of(new PositionedText("1", "different geometry text",
                new BoundingBox(0, 0, 1, 1), TextGranularity.LINE, null, null)));
        ExtractedPage page = new ExtractedPage(1, "original page text", layout);
        ExtractedDocument document = new ExtractedDocument("original document text", List.of(page),
                ExtractionSource.NATIVE_PDF, "PDFBox", "3.0.8");

        assertThat(page.pageNumber()).isEqualTo(1);
        assertThat(page.text()).isEqualTo("original page text");
        assertThat(page.layout()).isSameAs(layout);
        assertThat(document.text()).isEqualTo("original document text");
        assertThat(document.pages()).containsExactly(page);
    }

    @Test
    void missingLayoutIsDistinctFromPresentEmptyLayout() {
        ExtractedPage missing = new ExtractedPage(1, "text");
        ExtractedPage empty = new ExtractedPage(1, "text", new PageLayout(List.of()));

        assertThat(missing.layout()).isNull();
        assertThat(empty.layout()).isNotNull();
        assertThat(empty.layout().elements()).isEmpty();
        assertThat(empty).isNotEqualTo(missing);
    }
}
