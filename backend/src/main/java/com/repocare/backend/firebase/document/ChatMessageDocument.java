package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.util.List;

/** scope is internal and optional (USER messages only, null for older messages); it is never returned to clients. */
public record ChatMessageDocument(
        String messageId,
        String role,
        String content,
        List<ContextReferenceDocument> contextReferences,
        Instant createdAt,
        ChatTurnScopeDocument scope
) {
    public ChatMessageDocument(String messageId, String role, String content,
            List<ContextReferenceDocument> contextReferences, Instant createdAt) {
        this(messageId, role, content, contextReferences, createdAt, null);
    }
}
