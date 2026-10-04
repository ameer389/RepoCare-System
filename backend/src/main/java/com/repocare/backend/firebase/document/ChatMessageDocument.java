package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.util.List;

public record ChatMessageDocument(
        String messageId,
        String role,
        String content,
        List<ContextReferenceDocument> contextReferences,
        Instant createdAt
) {
}
