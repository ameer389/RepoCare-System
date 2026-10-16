package com.repocare.backend.insight.knowledge;

import java.util.List;

/**
 * One knowledge-base entry. {@code low} and {@code high} are null when that direction has no specific text.
 */
public record BiomarkerInsightEntry(
        String code,
        LocalizedText about,
        LocalizedText low,
        LocalizedText high,
        List<String> sourcePages,
        InsightReviewStatus review
) {
    public BiomarkerInsightEntry {
        sourcePages = List.copyOf(sourcePages);
    }
}
