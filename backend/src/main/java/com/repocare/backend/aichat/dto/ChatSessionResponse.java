package com.repocare.backend.aichat.dto;

import java.time.Instant;
import java.util.List;

public record ChatSessionResponse(
        String sessionId,
        String title,
        List<ChatMessageResponse> messages,
        List<ContextReferenceResponse> contextReferences,
        Instant createdAt,
        Instant updatedAt
) {
}
