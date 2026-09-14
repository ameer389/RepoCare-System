package com.repocare.backend.report.extraction;

import java.util.List;

/** A present layout, which may contain no elements. */
public record PageLayout(List<PositionedText> elements) {
    public PageLayout {
        elements = List.copyOf(elements);
    }
}
