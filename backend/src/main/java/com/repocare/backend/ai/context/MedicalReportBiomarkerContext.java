package com.repocare.backend.ai.context;

public record MedicalReportBiomarkerContext(
        String code,
        String displayName,
        Double value,
        String unit,
        Double referenceMin,
        Double referenceMax,
        String flag
) {
}
