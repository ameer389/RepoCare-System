package com.repocare.backend.ai.knowledge.mayo;

public record MayoKnowledgeChunk(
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
        String contentHash
) {
}
