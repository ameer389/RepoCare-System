package com.repocare.backend.report.dto;

import java.time.Instant;
import java.time.LocalDate;

public record MedicalReportSummaryResponse(
        String reportId,
        String reportName,
        String reportType,
        String status,
        LocalDate reportDate,
        Instant uploadedAt
) {
}
