package com.repocare.backend.report.structured;

import com.repocare.backend.firebase.document.DetectedReportType;
import java.util.List;

public record StructuredReportResult(
        List<DetectedReportType> detectedReportTypes,
        List<StructuredBiomarker> biomarkers,
        boolean hasUsableSupportedEvidence
) {
    public StructuredReportResult {
        detectedReportTypes = detectedReportTypes == null ? List.of() : List.copyOf(detectedReportTypes);
        biomarkers = biomarkers == null ? List.of() : List.copyOf(biomarkers);
    }
}
