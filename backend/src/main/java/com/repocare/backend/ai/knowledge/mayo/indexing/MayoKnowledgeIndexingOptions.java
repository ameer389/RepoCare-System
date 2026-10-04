package com.repocare.backend.ai.knowledge.mayo.indexing;

public record MayoKnowledgeIndexingOptions(
        int limit,
        boolean dryRun
) {

    public static final int MAX_LIMIT = 500;

    public MayoKnowledgeIndexingOptions {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("Mayo knowledge indexing limit must be between 1 and 500.");
        }
    }
}
