package com.repocare.backend.firebase.document;

public record BiomarkerDocument(
        String code,
        String displayName,
        DetectedReportType panelType,
        Double value,
        ValueComparator valueComparator,
        String unit,
        Double referenceMin,
        Double referenceMax,
        ReferenceRule referenceRule,
        ReferenceSource referenceSource,
        String referenceRangeRaw,
        String flag,
        Integer order
) {
}
