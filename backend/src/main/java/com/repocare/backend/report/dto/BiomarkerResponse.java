package com.repocare.backend.report.dto;

public record BiomarkerResponse(
        String displayName,
        String code,
        Double value,
        String unit,
        Double referenceMin,
        Double referenceMax,
        String flag
) {
}
