package com.repocare.backend.insight.dto;

public record AbnormalFindingResponse(
        String biomarkerCode,
        String displayName,
        String flag,
        String message
) {
}
