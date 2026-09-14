package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PageLayoutTests {
    @Test
    void defensivelyCopiesElementsAndExposesAnImmutableList() {
        PositionedText text = new PositionedText("1", "text", new BoundingBox(0, 0, 1, 1),
                TextGranularity.FRAGMENT, null, null);
        List<PositionedText> elements = new ArrayList<>(List.of(text));
        PageLayout layout = new PageLayout(elements);

        elements.clear();

        assertThat(layout.elements()).containsExactly(text);
        assertThatThrownBy(() -> layout.elements().add(text)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void permitsAnEmptyLayout() {
        assertThat(new PageLayout(List.of()).elements()).isEmpty();
    }
}
