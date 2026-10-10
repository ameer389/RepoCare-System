package com.repocare.backend.healthsummary.evidence;

import com.repocare.backend.common.time.RepoCareTime;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/** Effective date, deterministic ordering, and the 24-month evidence window for Medical Reports. */
public final class EvidenceReports {

    public static final String COMPLETED = "COMPLETED";
    public static final int EVIDENCE_WINDOW_MONTHS = 24;

    /** effectiveDate DESC, processedAt DESC, uploadedAt DESC, reportId ASC. Null values sort last. */
    public static final Comparator<EvidenceReport> ORDER = Comparator
            .comparing(EvidenceReports::effectiveDate, Comparator.nullsLast(Comparator.<LocalDate>reverseOrder()))
            .thenComparing(EvidenceReport::processedAt, Comparator.nullsLast(Comparator.<Instant>reverseOrder()))
            .thenComparing(EvidenceReport::uploadedAt, Comparator.nullsLast(Comparator.<Instant>reverseOrder()))
            .thenComparing(EvidenceReport::reportId, Comparator.nullsLast(Comparator.<String>naturalOrder()));

    private EvidenceReports() {
    }

    /** reportDate, else the Asia/Riyadh calendar date of uploadedAt; null when neither exists. */
    public static LocalDate effectiveDate(EvidenceReport report) {
        if (report.reportDate() != null) {
            return report.reportDate();
        }
        if (report.uploadedAt() != null) {
            return LocalDate.ofInstant(report.uploadedAt(), RepoCareTime.BUSINESS_ZONE);
        }
        return null;
    }

    /** effectiveDate >= today minus 24 months (inclusive). */
    public static boolean inWindow(EvidenceReport report, LocalDate today) {
        LocalDate effectiveDate = effectiveDate(report);
        return effectiveDate != null && !effectiveDate.isBefore(today.minusMonths(EVIDENCE_WINDOW_MONTHS));
    }

    /** COMPLETED reports with an effective date inside the evidence window, in evidence order. */
    public static List<EvidenceReport> windowed(List<EvidenceReport> reports, LocalDate today) {
        return (reports == null ? List.<EvidenceReport>of() : reports).stream()
                .filter(report -> COMPLETED.equals(report.status()))
                .filter(report -> inWindow(report, today))
                .sorted(ORDER)
                .toList();
    }
}
