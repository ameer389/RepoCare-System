package com.repocare.backend.ai.knowledge.mayo;

public class MayoKnowledgeIngestionException extends RuntimeException {

    public MayoKnowledgeIngestionException(String message) {
        super(message);
    }

    public MayoKnowledgeIngestionException(String message, Throwable cause) {
        super(message, cause);
    }
}
