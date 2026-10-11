package com.repocare.backend.healthsummary.status;

import com.repocare.backend.healthsummary.evidence.EvidenceBiomarker;
import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import com.repocare.backend.healthsummary.evidence.EvidenceReports;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Overall Status and attention items from Medical Report flags in the evidence window and the Profile BMI.
 * Not derived from the Heart Health Score.
 */
public final class OverallStatusCalculator {

    static final double BMI_ATTENTION_BELOW = 18.5;
    static final double BMI_ATTENTION_FROM = 30.0;

    /** reportDate DESC, panel (lexical, null last), sourceReportId. */
    private static final Comparator<AttentionItem> REPORT_ITEM_ORDER = Comparator
            .comparing(AttentionItem::reportDate, Comparator.nullsLast(Comparator.<LocalDate>reverseOrder()))
            .thenComparing(AttentionItem::panel, Comparator.nullsLast(Comparator.<String>naturalOrder()))
            .thenComparing(AttentionItem::sourceReportId, Comparator.nullsLast(Comparator.<String>naturalOrder()));

    private OverallStatusCalculator() {
    }

    /**
     * {@code today} is the Asia/Riyadh date. {@code bmi} is {@code HeartHealthScore.bmi()}: already null when age is
     * missing or under 20, or height/weight is invalid.
     */
    public static HealthStatus calculate(List<EvidenceReport> reports, LocalDate today, Double bmi) {
        List<CurrentResult> current = currentResults(EvidenceReports.windowed(reports, today));
        List<AttentionItem> attentionItems = new ArrayList<>();
        if (bmiNeedsAttention(bmi)) {
            attentionItems.add(AttentionItem.profileBmi());
        }
        attentionItems.addAll(reportAttentionItems(current));
        if (!attentionItems.isEmpty()) {
            return new HealthStatus(OverallStatus.ATTENTION, attentionItems);
        }
        boolean anyCurrentFlag = current.stream().anyMatch(result -> result.biomarker().flag() != null);
        return new HealthStatus(anyCurrentFlag ? OverallStatus.GOOD : OverallStatus.INCOMPLETE, List.of());
    }

    static boolean bmiNeedsAttention(Double bmi) {
        return bmi != null && (bmi < BMI_ATTENTION_BELOW || bmi >= BMI_ATTENTION_FROM);
    }

    /**
     * Current evidence: per code, the newest measured result (value present), even when its flag is null.
     * Superseded results never count. {@code windowedReports} must be in evidence order.
     */
    private static List<CurrentResult> currentResults(List<EvidenceReport> windowedReports) {
        Set<String> decidedCodes = new HashSet<>();
        List<CurrentResult> current = new ArrayList<>();
        for (EvidenceReport report : windowedReports) {
            for (EvidenceBiomarker biomarker : report.biomarkers()) {
                if (biomarker.code() != null && biomarker.measured() && decidedCodes.add(biomarker.code())) {
                    current.add(new CurrentResult(report, biomarker));
                }
            }
        }
        return current;
    }

    /** Current LOW/HIGH results grouped by (panel, report of that result). */
    private static List<AttentionItem> reportAttentionItems(List<CurrentResult> current) {
        Map<GroupKey, Integer> counts = new LinkedHashMap<>();
        for (CurrentResult result : current) {
            if (result.biomarker().lowOrHigh()) {
                counts.merge(new GroupKey(result.biomarker().panelType(), result.report().reportId(),
                        EvidenceReports.effectiveDate(result.report())), 1, Integer::sum);
            }
        }
        return counts.entrySet().stream()
                .map(entry -> new AttentionItem(AttentionItem.Type.MEDICAL_REPORT, entry.getKey().panel(),
                        entry.getValue(), entry.getKey().reportId(), entry.getKey().reportDate()))
                .sorted(REPORT_ITEM_ORDER)
                .toList();
    }

    private record CurrentResult(EvidenceReport report, EvidenceBiomarker biomarker) {
    }

    private record GroupKey(String panel, String reportId, LocalDate reportDate) {
    }
}
