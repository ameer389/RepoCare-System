package com.repocare.backend.aichat.dto;

public record SendChatMessageResponse(
        ChatMessageResponse userMessage,
        ChatMessageResponse assistantMessage,
        ChatSessionUpdateResponse session
) {
}
