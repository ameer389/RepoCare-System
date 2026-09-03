package com.repocare.backend.report.parsing;

public record NormalizedLine(
        int pageNumber,
        int lineNumber,
        String text
) {
    public NormalizedLine {
        if (pageNumber < 1) {
            throw new IllegalArgumentException("Page number must be one-based.");
        }
        if (lineNumber < 1) {
            throw new IllegalArgumentException("Line number must be one-based.");
        }
        text = text == null ? "" : text;
    }
}
