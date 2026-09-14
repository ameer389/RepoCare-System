package com.repocare.backend.report.parsing;

import com.repocare.backend.report.extraction.LogicalLabRow;
import java.util.List;

public record NormalizedDocument(
        List<NormalizedPage> pages,
        List<NormalizedLine> lines,
        List<LogicalLabRow> logicalLabRows
) {
    public NormalizedDocument(List<NormalizedPage> pages, List<NormalizedLine> lines) {
        this(pages, lines, List.of());
    }

    public NormalizedDocument {
        pages = pages == null ? List.of() : List.copyOf(pages);
        lines = lines == null ? List.of() : List.copyOf(lines);
        logicalLabRows = logicalLabRows == null ? List.of() : List.copyOf(logicalLabRows);
    }
}
