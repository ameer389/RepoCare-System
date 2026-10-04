package com.repocare.backend.aichat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SendChatMessageRequest(
        @NotBlank(message = "Message content is required.")
        @Size(max = 4000, message = "Message content must be at most 4000 characters.")
        String content,
        String contextType,
        String contextId
) {
}
