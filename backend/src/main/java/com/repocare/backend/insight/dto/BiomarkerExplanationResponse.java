package com.repocare.backend.insight.dto;

public record BiomarkerExplanationResponse(
        String code,
        String displayName,
        String flag,
        String about,
        String meaning
) {
}
