package com.repocare.backend.insight;

import java.util.List;

/**
 * Deterministic report summary (shared/domain/report-insights.md, Summary Wording). Contains no values.
 */
final class ReportInsightSummaryWriter {

    record AbnormalResult(String displayName, boolean high) {
    }

    record Counts(int measured, int normal, int noComparison, List<AbnormalResult> abnormal) {
        Counts {
            abnormal = List.copyOf(abnormal);
        }
    }

    private ReportInsightSummaryWriter() {
    }

    static String summary(InsightLanguage language, Counts counts) {
        if (counts.measured() < 1) {
            throw new IllegalArgumentException("A report insight summary needs at least one measured result.");
        }
        return language == InsightLanguage.ARABIC ? arabic(counts) : english(counts);
    }

    private static String english(Counts counts) {
        int measured = counts.measured();
        int abnormal = counts.abnormal().size();
        StringBuilder summary = new StringBuilder();
        if (abnormal > 0) {
            summary.append("This report has ").append(results(measured)).append(". ")
                    .append(abnormal).append(abnormal == 1 ? " is outside its reference range: " : " are outside their reference ranges: ")
                    .append(String.join(", ", counts.abnormal().stream()
                            .map(result -> result.displayName() + (result.high() ? " (high)" : " (low)"))
                            .toList()))
                    .append('.');
        } else if (counts.noComparison() == 0) {
            summary.append(measured == 1
                    ? "This report has 1 result, and it is within its reference range."
                    : "This report has " + results(measured) + ", and all of them are within their reference ranges.");
        } else if (counts.normal() > 0) {
            summary.append("This report has ").append(results(measured)).append(". ")
                    .append(counts.normal()).append(counts.normal() == 1
                            ? " is within its reference range."
                            : " are within their reference ranges.");
        } else {
            summary.append("This report has ").append(results(measured)).append('.');
        }
        if (counts.noComparison() > 0) {
            summary.append(' ').append(results(counts.noComparison()))
                    .append(" could not be compared with a reference range.");
        }
        return summary.toString();
    }

    private static String arabic(Counts counts) {
        String measured = ArabicResultCount.format(counts.measured());
        int abnormal = counts.abnormal().size();
        StringBuilder summary = new StringBuilder();
        if (abnormal > 0) {
            summary.append("في هذا التقرير ").append(measured).append("، منها ").append(ArabicResultCount.format(abnormal))
                    .append(" خارج النطاق المرجعي: ")
                    .append(String.join("، ", counts.abnormal().stream()
                            .map(result -> result.displayName() + (result.high() ? " (مرتفع)" : " (منخفض)"))
                            .toList()))
                    .append('.');
        } else if (counts.noComparison() == 0) {
            summary.append(counts.measured() == 1
                    ? "في هذا التقرير نتيجة واحدة، وهي ضمن النطاق المرجعي."
                    : "في هذا التقرير " + measured + "، وجميعها ضمن النطاق المرجعي.");
        } else if (counts.normal() > 0) {
            summary.append("في هذا التقرير ").append(measured).append("، منها ")
                    .append(ArabicResultCount.format(counts.normal())).append(" ضمن النطاق المرجعي.");
        } else {
            summary.append("في هذا التقرير ").append(measured).append('.');
        }
        if (counts.noComparison() > 0) {
            summary.append(' ').append(ArabicResultCount.format(counts.noComparison())).append(" دون مقارنة بنطاق مرجعي.");
        }
        return summary.toString();
    }

    private static String results(int count) {
        return count == 1 ? "1 result" : count + " results";
    }
}
