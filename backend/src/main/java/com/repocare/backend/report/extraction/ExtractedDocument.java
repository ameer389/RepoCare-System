package com.repocare.backend.report.extraction;

import java.util.List;

public record ExtractedDocument(
        String text,
        List<ExtractedPage> pages,
        ExtractionSource source,
        String providerName,
        String providerVersion
) {
    public ExtractedDocument {
        text = text == null ? "" : text;
        pages = pages == null ? List.of() : List.copyOf(pages);
        if (source == null) {
            throw new IllegalArgumentException("Extraction source is required.");
        }
    }
}
