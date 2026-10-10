package com.repocare.backend.firebase.document;

import java.time.LocalDate;

public record BiomarkerHighlightDocument(
        String code,
        String displayName,
        Double value,
        ValueComparator valueComparator,
        String unit,
        String flag,
        String sourceReportId,
        LocalDate reportDate
) {
}
