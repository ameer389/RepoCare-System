package com.repocare.backend.healthsummary.summary;

import java.time.LocalDate;
import java.util.List;

/** The single latest COMPLETED report (not windowed) and up to 5 highlights from it. */
public record LatestReport(String reportId, LocalDate reportDate, List<BiomarkerHighlight> biomarkers) {

    /** No COMPLETED report exists. */
    public static final LatestReport NONE = new LatestReport(null, null, List.of());

    public LatestReport {
        biomarkers = List.copyOf(biomarkers);
    }
}
