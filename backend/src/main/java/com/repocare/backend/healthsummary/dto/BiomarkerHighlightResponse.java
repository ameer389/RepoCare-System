package com.repocare.backend.healthsummary.dto;

import java.time.LocalDate;

public record BiomarkerHighlightResponse(
        String code,
        String displayName,
        Double value,
        String valueComparator,
        String unit,
        String flag,
        String sourceReportId,
        LocalDate reportDate
) {
}
