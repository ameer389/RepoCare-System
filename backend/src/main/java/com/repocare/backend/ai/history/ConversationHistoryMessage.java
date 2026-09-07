package com.repocare.backend.ai.history;

/** Prior conversation text for continuity, not a source of medical truth. */
public record ConversationHistoryMessage(String role, String content) {
}
