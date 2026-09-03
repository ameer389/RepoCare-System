package com.repocare.backend.ai.context;

import java.time.LocalDate;

public record BiomarkerHighlightContext(
        String code,
        String displayName,
        Double value,
        String unit,
        String flag,
        String sourceReportId,
        LocalDate reportDate
) {
}
