package com.repocare.backend.aichat.dto;

import java.time.Instant;
import java.util.List;

public record ChatMessageResponse(
        String messageId,
        String role,
        String content,
        List<ContextReferenceResponse> contextReferences,
        Instant createdAt
) {
}
