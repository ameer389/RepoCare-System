package com.repocare.backend.firebase.document;

public record AbnormalFindingDocument(
        String biomarkerCode,
        String displayName,
        String flag,
        String message
) {
}
