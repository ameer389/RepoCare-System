package com.repocare.backend.healthsummary.evidence;

/** Selected evidence for the report-based Heart Health Score components. */
public record HealthSummaryEvidence(
        boolean knownDiabetes,
        ComponentEvidence lipids,
        ComponentEvidence glucose
) {
}
