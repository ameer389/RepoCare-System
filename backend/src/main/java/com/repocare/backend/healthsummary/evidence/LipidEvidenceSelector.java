package com.repocare.backend.healthsummary.evidence;

import com.repocare.backend.firebase.document.ValueComparator;
import java.util.List;
import java.util.Optional;

/**
 * Lipid component evidence: direct NON_HDL_C, else TOTAL_CHOLESTEROL - HDL_C from the same report.
 * The newest report with a usable value decides; if that value cannot be scored, selection stops.
 */
public final class LipidEvidenceSelector {

    static final String NON_HDL_C = "NON_HDL_C";
    static final String TOTAL_CHOLESTEROL = "TOTAL_CHOLESTEROL";
    static final String HDL_C = "HDL_C";
    static final String CANONICAL_UNIT = "mg/dL";

    private LipidEvidenceSelector() {
    }

    /** {@code windowedReports} must already be COMPLETED, in window, and in evidence order. */
    public static ComponentEvidence select(List<EvidenceReport> windowedReports) {
        for (EvidenceReport report : windowedReports) {
            Optional<Candidate> candidate = candidate(report);
            if (candidate.isEmpty()) {
                continue;
            }
            Candidate value = candidate.get();
            if (ScoreBands.singleBand(ScoreBands.NON_HDL_C, value.value(), value.comparator()).isEmpty()) {
                return ComponentEvidence.Unavailable.notScorable(report);
            }
            return new ComponentEvidence.Selected(report.reportId(), EvidenceReports.effectiveDate(report),
                    NON_HDL_C, value.value(), value.comparator(), value.source());
        }
        return ComponentEvidence.Unavailable.noRecentResult();
    }

    private static Optional<Candidate> candidate(EvidenceReport report) {
        Optional<EvidenceBiomarker> direct = report.biomarker(NON_HDL_C)
                .filter(biomarker -> biomarker.usable(CANONICAL_UNIT));
        if (direct.isPresent()) {
            return Optional.of(new Candidate(direct.get().value(), direct.get().valueComparator(), LipidSource.DIRECT));
        }
        Optional<EvidenceBiomarker> total = exactUsable(report, TOTAL_CHOLESTEROL);
        Optional<EvidenceBiomarker> hdl = exactUsable(report, HDL_C);
        if (total.isEmpty() || hdl.isEmpty()) {
            return Optional.empty();
        }
        double derived = total.get().value() - hdl.get().value();
        if (!Double.isFinite(derived)) {
            return Optional.empty();
        }
        return Optional.of(new Candidate(derived, ValueComparator.EQ, LipidSource.DERIVED));
    }

    private static Optional<EvidenceBiomarker> exactUsable(EvidenceReport report, String code) {
        return report.biomarker(code)
                .filter(biomarker -> biomarker.usable(CANONICAL_UNIT))
                .filter(biomarker -> biomarker.valueComparator() == ValueComparator.EQ);
    }

    private record Candidate(double value, ValueComparator comparator, LipidSource source) {
    }
}
