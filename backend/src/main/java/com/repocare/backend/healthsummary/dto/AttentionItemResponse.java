package com.repocare.backend.healthsummary.dto;

import java.time.LocalDate;

public record AttentionItemResponse(
        String type,
        String panel,
        Integer count,
        String sourceReportId,
        LocalDate reportDate
) {
}
