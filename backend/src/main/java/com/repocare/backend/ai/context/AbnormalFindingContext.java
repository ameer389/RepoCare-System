package com.repocare.backend.ai.context;

public record AbnormalFindingContext(
        String biomarkerCode,
        String displayName,
        String flag,
        String message
) {
}
