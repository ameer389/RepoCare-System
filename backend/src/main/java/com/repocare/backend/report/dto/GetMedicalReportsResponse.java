package com.repocare.backend.report.dto;

import java.util.List;

public record GetMedicalReportsResponse(
        List<MedicalReportSummaryResponse> reports
) {
}
