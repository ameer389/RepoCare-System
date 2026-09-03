package com.repocare.backend.report.dto;

public record BiomarkerResponse(
        String code,
        String displayName,
        String panelType,
        Double value,
        String valueComparator,
        String unit,
        Double referenceMin,
        Double referenceMax,
        String referenceRule,
        String flag,
        Integer order
) {
}
