package com.repocare.backend.ai.embedding;

import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;

public final class MayoEmbeddingInputFormatter {

    public String formatDocument(MayoKnowledgeChunk chunk) {
        if (chunk == null) {
            throw new IllegalArgumentException("Mayo knowledge chunk is required.");
        }
        String testName = EmbeddingTextNormalizer.optionalText(chunk.testName());
        String section = EmbeddingTextNormalizer.optionalText(chunk.section());
        String text = EmbeddingTextNormalizer.requiredText(chunk.text(), "Mayo chunk text");

        return "title: " + testName + " - " + section + " | text: " + text;
    }
}
