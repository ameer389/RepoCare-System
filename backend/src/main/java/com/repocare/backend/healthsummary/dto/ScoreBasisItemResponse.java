package com.repocare.backend.healthsummary.dto;

import java.time.LocalDate;

public record ScoreBasisItemResponse(
        String component,
        String status,
        Integer points,
        String reason,
        String sourceType,
        String sourceReportId,
        LocalDate reportDate
) {
}
