package com.repocare.backend.ai.models;

public class AIContext {
    private final String userId;

    public AIContext(String userId) {
        this.userId = userId;
    }

    public String getUserId() {
        return userId;
    }
}
