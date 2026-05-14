package com.repocare.backend.ai.models;

public class ProcessedHealthContext {
    private final String userId;

    public ProcessedHealthContext(String userId) {
        this.userId = userId;
    }

    public String getUserId() {
        return userId;
    }
}
