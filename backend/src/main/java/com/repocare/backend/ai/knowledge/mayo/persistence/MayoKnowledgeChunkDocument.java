package com.repocare.backend.ai.knowledge.mayo.persistence;

import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import java.time.Instant;

public record MayoKnowledgeChunkDocument(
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
        String embeddingInputHash,
        String embeddingModel,
        int embeddingDimensions,
        double[] embedding,
        Instant createdAt,
        Instant updatedAt
) {

    public MayoKnowledgeChunkDocument {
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
        requireNonBlank(embeddingInputHash, "Embedding input hash is required.");
        requireNonBlank(embeddingModel, "Embedding model is required.");
        requirePositive(embeddingDimensions, "Embedding dimensions must be positive.");
        if (embedding != null) {
            if (embedding.length != embeddingDimensions) {
                throw new IllegalArgumentException("Embedding value count must match embedding dimensions.");
            }
            for (double value : embedding) {
                if (!Double.isFinite(value)) {
                    throw new IllegalArgumentException("Embedding values must be finite.");
                }
            }
            embedding = embedding.clone();
        }
    }

    public boolean hasCompleteEmbedding() {
        return embedding != null && embedding.length == embeddingDimensions;
    }

    public MayoKnowledgeChunkDocument withTimestamps(Instant createdAt, Instant updatedAt) {
        return new MayoKnowledgeChunkDocument(
                chunkId,
                source,
                sourceDocument,
                sourceVersion,
                testId,
                testName,
                section,
                chunkPart,
                pageStart,
                pageEnd,
                biomarkerCode,
                panel,
                text,
                contentHash,
                embeddingInputHash,
                embeddingModel,
                embeddingDimensions,
                embedding,
                createdAt,
                updatedAt);
    }

    @Override
    public double[] embedding() {
        return embedding == null ? null : embedding.clone();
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
