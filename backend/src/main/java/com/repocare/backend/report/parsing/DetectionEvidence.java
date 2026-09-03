package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;

public record DetectionEvidence(
        DetectedReportType panelType,
        DetectionEvidenceKind kind,
        String text,
        int pageNumber,
        int lineNumber,
        String reason
) {
    public DetectionEvidence {
        if (panelType == null) {
            throw new IllegalArgumentException("Panel type is required.");
        }
        if (kind == null) {
            throw new IllegalArgumentException("Evidence kind is required.");
        }
        text = text == null ? "" : text;
        reason = reason == null ? "" : reason;
    }
}
