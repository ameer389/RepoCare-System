package com.repocare.backend.report.parsing;

import java.util.List;

public record NormalizedDocument(
        List<NormalizedPage> pages,
        List<NormalizedLine> lines
) {
    public NormalizedDocument {
        pages = pages == null ? List.of() : List.copyOf(pages);
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
