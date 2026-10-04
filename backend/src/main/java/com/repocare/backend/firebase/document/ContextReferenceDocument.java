package com.repocare.backend.firebase.document;

public record ContextReferenceDocument(
        String contextType,
        String contextId,
        String label
) {
}
