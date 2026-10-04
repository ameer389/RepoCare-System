package com.repocare.backend.ai.embedding;

public interface EmbeddingProvider {

    EmbeddingResult embed(String preparedText);
}
