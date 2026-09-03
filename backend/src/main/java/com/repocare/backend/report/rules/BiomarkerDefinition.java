package com.repocare.backend.report.rules;

import com.repocare.backend.firebase.document.DetectedReportType;
import java.util.List;

public record BiomarkerDefinition(
        String code,
        String displayName,
        DetectedReportType panelType,
        String canonicalUnit,
        int order,
        List<String> aliases,
        boolean trustedFallbackSupported
) {
    public BiomarkerDefinition {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Biomarker code is required.");
        }
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("Biomarker display name is required.");
        }
        if (panelType == null) {
            throw new IllegalArgumentException("Biomarker panel type is required.");
        }
        if (order < 1) {
            throw new IllegalArgumentException("Biomarker order must be positive.");
        }
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }
}
