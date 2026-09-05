package com.repocare.backend.ai.embedding;

public final class QueryEmbeddingInputFormatter {

    public String format(String question) {
        String normalizedQuestion = EmbeddingTextNormalizer.requiredText(question, "Question");
        return "task: question answering | query: " + normalizedQuestion;
    }
}
