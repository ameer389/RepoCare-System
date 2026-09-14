package com.repocare.backend.report.extraction;

/** Page text with optional layout; null layout means geometry is unavailable. */
public record ExtractedPage(
        int pageNumber,
        String text,
        PageLayout layout
) {
    public ExtractedPage(int pageNumber, String text) {
        this(pageNumber, text, null);
    }

    public ExtractedPage {
        if (pageNumber < 1) {
            throw new IllegalArgumentException("Extracted page number must be one-based.");
        }
        text = text == null ? "" : text;
    }
}
