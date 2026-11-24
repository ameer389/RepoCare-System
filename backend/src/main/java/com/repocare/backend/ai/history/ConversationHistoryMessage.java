package com.repocare.backend.ai.history;

/**
 * Prior conversation text for continuity, not a source of medical truth.
 *
 * @param reportName true when this USER message was the name of one of the user's reports (Q7b). Routing may still read
 *                   the text, but it is never forwarded to an AI provider: conversationContext replaces it.
 */
public record ConversationHistoryMessage(String role, String content, boolean reportName) {

    public ConversationHistoryMessage(String role, String content) {
        this(role, content, false);
    }

    public ConversationHistoryMessage asReportName() {
        return new ConversationHistoryMessage(role, content, true);
    }
}
