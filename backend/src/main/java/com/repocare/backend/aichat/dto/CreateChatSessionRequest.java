package com.repocare.backend.aichat.dto;

import jakarta.validation.constraints.Size;

public record CreateChatSessionRequest(
        @Size(max = 120)
        String title
) {
}
