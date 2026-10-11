package com.repocare.backend.healthsummary.summary;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.healthsummary.evidence.EvidenceBiomarker;
import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import com.repocare.backend.healthsummary.evidence.EvidenceReports;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Latest report display: the first COMPLETED report in evidence order, not limited by the evidence window.
 * Highlights are measured biomarkers from that report only, LOW/HIGH first, each group in report order.
 */
public final class LatestReportSelector {

    static final int MAX_HIGHLIGHTS = 5;

    /** Panel order (CBC, LFT, KFT, LIPID_PROFILE, BLOOD_GLUCOSE), then order inside the panel. Unknown last. */
    private static final Comparator<EvidenceBiomarker> REPORT_ORDER = Comparator
            .comparing(LatestReportSelector::panelRank, Comparator.nullsLast(Comparator.<Integer>naturalOrder()))
            .thenComparing(EvidenceBiomarker::order, Comparator.nullsLast(Comparator.<Integer>naturalOrder()));

    private LatestReportSelector() {
    }

    public static LatestReport select(List<EvidenceReport> reports) {
        return (reports == null ? List.<EvidenceReport>of() : reports).stream()
                .filter(report -> EvidenceReports.COMPLETED.equals(report.status()))
                .min(EvidenceReports.ORDER)
                .map(LatestReportSelector::latestReport)
                .orElse(LatestReport.NONE);
    }

    private static LatestReport latestReport(EvidenceReport report) {
        LocalDate reportDate = EvidenceReports.effectiveDate(report);
        // Stable sort: stored list order breaks ties.
        List<EvidenceBiomarker> measured = report.biomarkers().stream()
                .filter(EvidenceBiomarker::measured)
                .sorted(REPORT_ORDER)
                .toList();
        List<BiomarkerHighlight> highlights = Stream.concat(
                        measured.stream().filter(EvidenceBiomarker::lowOrHigh),
                        measured.stream().filter(biomarker -> !biomarker.lowOrHigh()))
                .limit(MAX_HIGHLIGHTS)
                .map(biomarker -> new BiomarkerHighlight(biomarker.code(), biomarker.displayName(), biomarker.value(),
                        biomarker.valueComparator(), biomarker.unit(), biomarker.flag(), report.reportId(),
                        reportDate))
                .toList();
        return new LatestReport(report.reportId(), reportDate, highlights);
    }

    private static Integer panelRank(EvidenceBiomarker biomarker) {
        return DetectedReportType.fromFirestoreValue(biomarker.panelType()).map(Enum::ordinal).orElse(null);
    }
}
