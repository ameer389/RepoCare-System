package com.repocare.backend.aichat.dto;

import java.util.List;

public record GetChatSessionsResponse(
        List<ChatSessionSummaryResponse> sessions
) {
}
