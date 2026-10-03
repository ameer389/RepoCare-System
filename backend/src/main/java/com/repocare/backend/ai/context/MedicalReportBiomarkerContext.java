package com.repocare.backend.ai.context;

public record MedicalReportBiomarkerContext(
        String code,
        String displayName,
        Double value,
        String valueComparator,
        String unit,
        Double referenceMin,
        Double referenceMax,
        String flag
) {
    /** Older processed DTOs supply no comparator; absence must never imply EQ. */
    public MedicalReportBiomarkerContext(String code, String displayName, Double value, String unit,
            Double referenceMin, Double referenceMax, String flag) {
        this(code, displayName, value, null, unit, referenceMin, referenceMax, flag);
    }
}
