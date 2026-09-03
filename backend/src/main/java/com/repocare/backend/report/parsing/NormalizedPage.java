package com.repocare.backend.report.parsing;

import java.util.List;

public record NormalizedPage(
        int pageNumber,
        List<NormalizedLine> lines
) {
    public NormalizedPage {
        if (pageNumber < 1) {
            throw new IllegalArgumentException("Page number must be one-based.");
        }
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
