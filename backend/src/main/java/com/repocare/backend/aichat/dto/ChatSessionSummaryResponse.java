package com.repocare.backend.aichat.dto;

import java.time.Instant;

public record ChatSessionSummaryResponse(
        String sessionId,
        String title,
        String lastMessagePreview,
        Instant createdAt,
        Instant updatedAt
) {
}
