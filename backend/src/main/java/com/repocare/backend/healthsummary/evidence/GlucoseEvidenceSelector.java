package com.repocare.backend.healthsummary.evidence;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Glucose component evidence. Without known diabetes: HBA1C and GLUCOSE_FASTING, newest effective date wins,
 * HBA1C first on the same date, diagnostic range stops. With known diabetes: HBA1C only.
 */
public final class GlucoseEvidenceSelector {

    static final String HBA1C = "HBA1C";
    static final String GLUCOSE_FASTING = "GLUCOSE_FASTING";
    static final String HBA1C_UNIT = "%";
    static final String GLUCOSE_FASTING_UNIT = "mg/dL";

    private GlucoseEvidenceSelector() {
    }

    /** {@code windowedReports} must already be COMPLETED, in window, and in evidence order. */
    public static ComponentEvidence select(List<EvidenceReport> windowedReports, boolean knownDiabetes) {
        List<Candidate> candidates = new ArrayList<>();
        for (EvidenceReport report : windowedReports) {
            addIfUsable(candidates, report, HBA1C, HBA1C_UNIT, 0);
            if (!knownDiabetes) {
                addIfUsable(candidates, report, GLUCOSE_FASTING, GLUCOSE_FASTING_UNIT, 1);
            }
        }
        // Stable sort: report evidence order is kept for equal effective date and code priority.
        candidates.sort(Comparator.comparing(Candidate::effectiveDate, Comparator.reverseOrder())
                .thenComparingInt(Candidate::codePriority));
        if (candidates.isEmpty()) {
            return ComponentEvidence.Unavailable.noRecentResult();
        }
        Candidate newest = candidates.get(0);
        EvidenceBiomarker biomarker = newest.biomarker();
        if (ScoreBands.singleBand(table(newest.code(), knownDiabetes), biomarker.value(), biomarker.valueComparator())
                .isEmpty()) {
            return ComponentEvidence.Unavailable.notScorable(newest.report());
        }
        return new ComponentEvidence.Selected(newest.report().reportId(), newest.effectiveDate(), newest.code(),
                biomarker.value(), biomarker.valueComparator(), null);
    }

    /** The band table for a glucose code; Phase 3 uses the same table to read points. */
    public static List<ScoreBand> table(String code, boolean knownDiabetes) {
        if (knownDiabetes) {
            return ScoreBands.HBA1C_WITH_KNOWN_DIABETES;
        }
        return HBA1C.equals(code)
                ? ScoreBands.HBA1C_WITHOUT_KNOWN_DIABETES
                : ScoreBands.GLUCOSE_FASTING_WITHOUT_KNOWN_DIABETES;
    }

    private static void addIfUsable(List<Candidate> candidates, EvidenceReport report, String code, String unit,
            int codePriority) {
        report.biomarker(code)
                .filter(biomarker -> biomarker.usable(unit))
                .ifPresent(biomarker -> candidates.add(new Candidate(report, EvidenceReports.effectiveDate(report),
                        code, codePriority, biomarker)));
    }

    private record Candidate(
            EvidenceReport report,
            LocalDate effectiveDate,
            String code,
            int codePriority,
            EvidenceBiomarker biomarker
    ) {
    }
}
