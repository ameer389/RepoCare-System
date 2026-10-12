package com.repocare.backend.ai.context;

public record MedicalReportBiomarkerContext(
        String code,
        String displayName,
        String panelType,
        Double value,
        String valueComparator,
        String unit,
        Double referenceMin,
        Double referenceMax,
        String referenceRule,
        String flag
) {
    /** Callers without panel or reference rule; both stay null. */
    public MedicalReportBiomarkerContext(String code, String displayName, Double value, String valueComparator,
            String unit, Double referenceMin, Double referenceMax, String flag) {
        this(code, displayName, null, value, valueComparator, unit, referenceMin, referenceMax, null, flag);
    }

    /** Older processed DTOs supply no comparator; absence must never imply EQ. */
    public MedicalReportBiomarkerContext(String code, String displayName, Double value, String unit,
            Double referenceMin, Double referenceMax, String flag) {
        this(code, displayName, value, null, unit, referenceMin, referenceMax, flag);
    }
}
