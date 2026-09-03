package com.repocare.backend.report.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record GetMedicalReportResponse(
        String reportId,
        String reportName,
        String reportType,
        List<String> detectedReportTypes,
        String status,
        LocalDate reportDate,
        Instant uploadedAt,
        Instant processedAt,
        List<BiomarkerResponse> biomarkers
) {
}
