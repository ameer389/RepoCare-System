package com.repocare.backend.ai.retrieval;

import com.repocare.backend.security.AuthenticatedFirebasePrincipal;

public record RetrievalRequest(
        AuthenticatedFirebasePrincipal principal,
        String question,
        String contextType,
        String contextId
) {

    public RetrievalRequest {
        if (principal == null || principal.uid() == null || principal.uid().isBlank()) {
            throw new IllegalArgumentException("Authenticated principal with a UID is required.");
        }
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("Question is required.");
        }
        contextType = blankToNull(contextType);
        contextId = blankToNull(contextId);
        if (contextType == null && contextId != null) {
            throw new IllegalArgumentException("contextType is required when contextId is supplied.");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
