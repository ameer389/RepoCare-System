package com.repocare.backend.report.extraction;

import java.util.Objects;

/**
 * Provider-decoded text, preserved verbatim, with an ID stable within its page.
 * Confidence is nullable when unavailable; native PDF extraction must not invent it.
 * The optional sourceGroupId can retain provider line/token grouping.
 */
public record PositionedText(
        String id,
        String text,
        BoundingBox boundingBox,
        TextGranularity granularity,
        Double confidence,
        String sourceGroupId
) {
    public PositionedText {
        Objects.requireNonNull(id, "Positioned text ID is required.");
        Objects.requireNonNull(text, "Positioned text content is required.");
        Objects.requireNonNull(boundingBox, "Positioned text bounding box is required.");
        Objects.requireNonNull(granularity, "Positioned text granularity is required.");
    }
}
