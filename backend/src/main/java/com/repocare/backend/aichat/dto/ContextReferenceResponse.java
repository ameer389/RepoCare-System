package com.repocare.backend.aichat.dto;

public record ContextReferenceResponse(
        String contextType,
        String contextId,
        String label
) {
}
