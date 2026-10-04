package com.repocare.backend.aichat.dto;

import java.time.Instant;

public record ChatSessionUpdateResponse(String sessionId, String title, Instant updatedAt) {
}
