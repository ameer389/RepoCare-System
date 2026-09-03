package com.repocare.backend.report.extraction;

public record ExtractedPage(
        int pageNumber,
        String text
) {
    public ExtractedPage {
        if (pageNumber < 1) {
            throw new IllegalArgumentException("Extracted page number must be one-based.");
        }
        text = text == null ? "" : text;
    }
}
