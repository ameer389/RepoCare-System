package com.repocare.backend.healthsummary.evidence;

import java.time.LocalDate;
import java.util.List;

/** Entry point for evidence selection. {@code today} is the Asia/Riyadh date ({@code RepoCareTime.today(clock)}). */
public final class EvidenceSelection {

    private EvidenceSelection() {
    }

    public static HealthSummaryEvidence select(
            List<EvidenceReport> reports,
            List<String> chronicConditions,
            LocalDate today
    ) {
        List<EvidenceReport> windowed = EvidenceReports.windowed(reports, today);
        boolean knownDiabetes = KnownDiabetes.isKnown(chronicConditions);
        return new HealthSummaryEvidence(
                knownDiabetes,
                LipidEvidenceSelector.select(windowed),
                GlucoseEvidenceSelector.select(windowed, knownDiabetes));
    }
}
