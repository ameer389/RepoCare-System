package com.repocare.backend.ai.knowledge.mayo.indexing;

public record MayoKnowledgeIndexingResult(
        int inputChunks,
        int considered,
        int alreadyIndexed,
        int wouldEmbed,
        int embedded,
        int persisted
) {

    public MayoKnowledgeIndexingResult {
        requireNonNegative(inputChunks, "inputChunks");
        requireNonNegative(considered, "considered");
        requireNonNegative(alreadyIndexed, "alreadyIndexed");
        requireNonNegative(wouldEmbed, "wouldEmbed");
        requireNonNegative(embedded, "embedded");
        requireNonNegative(persisted, "persisted");
        if (considered > inputChunks) {
            throw new IllegalArgumentException("considered cannot exceed inputChunks.");
        }
    }

    private static void requireNonNegative(int value, String field) {
        if (value < 0) {
            throw new IllegalArgumentException(field + " must be non-negative.");
        }
    }
}
