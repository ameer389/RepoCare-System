package com.repocare.backend.healthsummary.evidence;

import com.repocare.backend.firebase.document.ValueComparator;
import java.time.LocalDate;

/** Evidence selected for one Heart Health Score component, or why none can be used. */
public sealed interface ComponentEvidence {

    /**
     * The newest usable evidence. {@code code} is NON_HDL_C for lipids (direct or derived) and HBA1C or
     * GLUCOSE_FASTING for glucose. {@code lipidSource} is null for glucose.
     */
    record Selected(
            String reportId,
            LocalDate effectiveDate,
            String code,
            double value,
            ValueComparator valueComparator,
            LipidSource lipidSource
    ) implements ComponentEvidence {
    }

    /** No usable evidence. The blocking report is set only for RESULT_NOT_SCORABLE. */
    record Unavailable(
            UnavailableReason reason,
            String blockingReportId,
            LocalDate blockingEffectiveDate
    ) implements ComponentEvidence {

        static Unavailable noRecentResult() {
            return new Unavailable(UnavailableReason.NO_RECENT_RESULT, null, null);
        }

        static Unavailable notScorable(EvidenceReport report) {
            return new Unavailable(UnavailableReason.RESULT_NOT_SCORABLE, report.reportId(),
                    EvidenceReports.effectiveDate(report));
        }
    }
}
