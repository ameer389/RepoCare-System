package com.repocare.backend.ai.context;

import java.time.LocalDate;

/** One Heart Health Score component from the Health Summary; never contains biomarker values. */
public record ScoreBasisItemContext(
        String component,
        String status,
        Integer points,
        String reason,
        String sourceType,
        String sourceReportId,
        LocalDate reportDate
) {
}
