package com.repocare.backend.healthsummary.evidence;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** One Medical Report as seen by Health Summary evidence selection. Mapped from storage in a later phase. */
public record EvidenceReport(
        String reportId,
        String status,
        LocalDate reportDate,
        Instant uploadedAt,
        Instant processedAt,
        List<EvidenceBiomarker> biomarkers
) {

    public EvidenceReport {
        biomarkers = biomarkers == null ? List.of() : List.copyOf(biomarkers);
    }

    /** First biomarker with the given code; Medical Reports stores at most one per code. */
    Optional<EvidenceBiomarker> biomarker(String code) {
        return biomarkers.stream().filter(biomarker -> code.equals(biomarker.code())).findFirst();
    }
}
