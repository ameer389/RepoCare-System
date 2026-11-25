package com.repocare.backend.ai.history;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class ConversationHistoryService {

    // Provisional v1 engineering defaults; Phase 8 evaluation may tune them.
    private static final int MAX_MESSAGES = 8;
    private static final int MAX_CONTENT_CHARACTERS = 8000;

    private final ChatSessionRepository repository;

    public ConversationHistoryService(ChatSessionRepository repository) {
        this.repository = repository;
    }

    /**
     * Loads prior stored conversation only. The caller must load before persisting
     * the current question; this service does not identify or remove that question.
     */
    public List<ConversationHistoryMessage> load(AuthenticatedFirebasePrincipal principal, String sessionId) {
        if (principal == null || principal.uid() == null || principal.uid().isBlank()) {
            throw new IllegalArgumentException("Authenticated principal with a UID is required.");
        }
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("Chat session ID is required.");
        }

        var session = repository.findByUidAndSessionId(principal.uid(), sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Chat session not found."));
        return fromMessages(session.messages());
    }

    /**
     * The same bounded history as {@link #load}, built from the stored messages of a session the caller has already
     * read and ownership-verified, so the chat path reads the session once per message. No repository read.
     */
    public List<ConversationHistoryMessage> fromMessages(List<ChatMessageDocument> messages) {
        if (messages == null) {
            return List.of();
        }

        List<ConversationHistoryMessage> validMessages = messages.stream()
                .filter(Objects::nonNull)
                .filter(message -> "USER".equals(message.role()) || "ASSISTANT".equals(message.role()))
                .filter(message -> message.content() != null && !message.content().isBlank())
                .map(this::toHistoryMessage)
                .toList();

        int end = validMessages.size();
        // The only exception to suffix selection: discard oversized newest messages,
        // then select a contiguous window immediately before that excluded suffix.
        while (end > 0 && validMessages.get(end - 1).content().length() > MAX_CONTENT_CHARACTERS) {
            end--;
        }
        int start = Math.max(0, end - MAX_MESSAGES);
        long characters = 0;
        for (int index = start; index < end; index++) {
            characters += validMessages.get(index).content().length();
        }
        // Never skip an interior message and backfill with older conversation.
        while (characters > MAX_CONTENT_CHARACTERS) {
            characters -= validMessages.get(start++).content().length();
        }
        return List.copyOf(validMessages.subList(start, end));
    }

    private ConversationHistoryMessage toHistoryMessage(ChatMessageDocument message) {
        return new ConversationHistoryMessage(message.role(), message.content().strip(),
                "USER".equals(message.role()) && message.scope() != null && message.scope().reportNameTurn());
    }
}
