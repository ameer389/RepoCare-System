package com.repocare.backend.ai.knowledge.mayo.persistence;

import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;

public record MayoKnowledgeSearchResult(
        String chunkId,
        String source,
        MayoSourceDocument sourceDocument,
        String sourceVersion,
        String testId,
        String testName,
        String section,
        int chunkPart,
        int pageStart,
        int pageEnd,
        String biomarkerCode,
        String panel,
        String text,
        String contentHash,
        Double vectorDistance
) {

    public MayoKnowledgeSearchResult {
        requireNonBlank(chunkId, "Mayo knowledge chunk ID is required.");
        requireNonBlank(source, "Mayo knowledge source is required.");
        if (sourceDocument == null) {
            throw new IllegalArgumentException("Mayo source document is required.");
        }
        requireNonBlank(sourceVersion, "Mayo source version is required.");
        requireNonBlank(testName, "Mayo test name is required.");
        requireNonBlank(section, "Mayo section is required.");
        requirePositive(chunkPart, "Mayo chunk part must be positive.");
        requirePositive(pageStart, "Mayo page start must be positive.");
        requirePositive(pageEnd, "Mayo page end must be positive.");
        if (pageEnd < pageStart) {
            throw new IllegalArgumentException("Mayo page end must be greater than or equal to page start.");
        }
        requireNonBlank(text, "Mayo knowledge text is required.");
        requireNonBlank(contentHash, "Mayo content hash is required.");
        if (vectorDistance != null && !Double.isFinite(vectorDistance)) {
            throw new IllegalArgumentException("Vector distance must be finite.");
        }
    }

    private static void requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
    }

    private static void requirePositive(int value, String message) {
        if (value < 1) {
            throw new IllegalArgumentException(message);
        }
    }
}
