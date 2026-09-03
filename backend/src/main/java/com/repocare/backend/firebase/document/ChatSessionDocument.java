package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.util.List;

public record ChatSessionDocument(
        String firestoreDocumentId,
        String uid,
        String sessionId,
        String title,
        Instant createdAt,
        Instant updatedAt,
        List<ChatMessageDocument> messages,
        List<ContextReferenceDocument> contextReferences
) {
}
