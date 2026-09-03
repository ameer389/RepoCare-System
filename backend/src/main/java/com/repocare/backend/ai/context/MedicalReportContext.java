package com.repocare.backend.ai.context;

import java.time.LocalDate;
import java.util.List;

public record MedicalReportContext(
        String reportId,
        String reportName,
        String reportType,
        String status,
        LocalDate reportDate,
        List<MedicalReportBiomarkerContext> biomarkers
) {
}
