package com.repocare.backend.glucose.analytics;

import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Metrics;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Range;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.ComparisonNote;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.NoteRules;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PatternChange;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PatternEvidence;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PeriodResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The small, documented rule set behind the factual period-comparison summary (docs/GLUCOSE_INTELLIGENCE_PHASE7.md
 * §3). It only DESCRIBES differences between two observed periods; it never scores health, never calls a change an
 * improvement and never explains a cause. A rise in time below range is always stated, even when time in range rose.
 */
final class ComparisonNotes {

    static final NoteRules RULES = new NoteRules(1.0, 0.1, 20.0, 1.0, 70.0);

    private ComparisonNotes() {
    }

    /** Change statements, then limitations. Both periods must have readings. */
    static List<ComparisonNote> notes(PeriodResult a, PeriodResult b) {
        List<ComparisonNote> notes = new ArrayList<>();
        Metrics ma = a.metrics();
        Metrics mb = b.metrics();
        double tir = ma.tirPercent() - mb.tirPercent();
        String tirCode = Math.abs(tir) < RULES.similarTirPp() ? "TIR_SIMILAR" : tir > 0 ? "TIR_ROSE" : "TIR_FELL";
        notes.add(new ComparisonNote(tirCode, null, ma.tirPercent(), mb.tirPercent(), tir));
        // Lows are compared at the one decimal the user sees, so 1.2% -> 1.5% is never called "similar".
        long tbrA = tenths(ma.tbrPercent());
        long tbrB = tenths(mb.tbrPercent());
        if (tbrA != tbrB) {
            notes.add(new ComparisonNote(tbrA > tbrB ? "TBR_ROSE" : "TBR_FELL", null, ma.tbrPercent(),
                    mb.tbrPercent(), ma.tbrPercent() - mb.tbrPercent()));
        }
        double veryLowA = veryLow(ma);
        double veryLowB = veryLow(mb);
        if (tenths(veryLowA) > tenths(veryLowB)) {
            notes.add(new ComparisonNote("VERY_LOW_ROSE", null, veryLowA, veryLowB, veryLowA - veryLowB));
        }
        notes.addAll(limitations(a, b));
        return List.copyOf(notes);
    }

    static List<ComparisonNote> limitations(PeriodResult a, PeriodResult b) {
        List<ComparisonNote> notes = new ArrayList<>();
        boolean representativeA = "REPRESENTATIVE".equals(a.sufficiency().status());
        boolean representativeB = "REPRESENTATIVE".equals(b.sufficiency().status());
        if (!representativeA || !representativeB) {
            notes.add(new ComparisonNote("NOT_REPRESENTATIVE", representativeA ? "B" : representativeB ? "A" : null,
                    null, null, null));
        }
        for (PeriodResult period : List.of(a, b)) {
            double coverage = period.sufficiency().coveragePercent();
            if (coverage < RULES.lowCoveragePercent()) {
                notes.add(new ComparisonNote("LOW_COVERAGE", period.label(), coverage, null, null));
            }
        }
        double daysA = a.sufficiency().observedDays();
        double daysB = b.sufficiency().observedDays();
        if (Math.abs(daysA - daysB) >= RULES.observedDaysDifference()) {
            notes.add(new ComparisonNote("FEWER_DAYS_OBSERVED", daysA < daysB ? "A" : "B", daysA, daysB,
                    daysA - daysB));
        }
        double coverageA = a.sufficiency().coveragePercent();
        double coverageB = b.sufficiency().coveragePercent();
        if (Math.abs(coverageA - coverageB) >= RULES.coverageDifferencePp()) {
            notes.add(new ComparisonNote("COVERAGE_DIFFERS", null, coverageA, coverageB, coverageA - coverageB));
        }
        for (PeriodResult period : List.of(a, b)) {
            if (period.period().partial()) {
                notes.add(new ComparisonNote("PARTIAL_PERIOD", period.label(), null, null, null));
            }
        }
        for (PeriodResult period : List.of(a, b)) {
            if (period.sufficiency().reasons().contains("IRREGULAR_CADENCE")) {
                notes.add(new ComparisonNote("IRREGULAR_CADENCE", period.label(), null, null, null));
            }
        }
        return notes;
    }

    /**
     * Every (kind, block) with a recurring pattern in at least one period, with both periods' evidence. A block
     * without enough eligible days is {@code INSUFFICIENT_EVIDENCE}, never "not detected".
     */
    static List<PatternChange> patternChanges(PatternDetector.Result a, PatternDetector.Result b,
            AnalyticsPolicy policy) {
        Map<String, PatternDetector.Finding> keys = new LinkedHashMap<>();
        for (PatternDetector.Finding finding : a.findings()) {
            keys.putIfAbsent(finding.kind() + "@" + finding.blockStartHour(), finding);
        }
        for (PatternDetector.Finding finding : b.findings()) {
            keys.putIfAbsent(finding.kind() + "@" + finding.blockStartHour(), finding);
        }
        List<PatternChange> changes = new ArrayList<>();
        for (PatternDetector.Finding any : keys.values()) {
            changes.add(new PatternChange(any.kind().name(), any.thresholdMgDl(), any.blockStartHour(),
                    any.blockEndHour(), evidence(a, any, policy), evidence(b, any, policy)));
        }
        changes.sort(Comparator.comparing(PatternChange::kind).reversed()
                .thenComparingInt(PatternChange::blockStartHour));
        return List.copyOf(changes);
    }

    private static PatternEvidence evidence(PatternDetector.Result result, PatternDetector.Finding key,
            AnalyticsPolicy policy) {
        for (PatternDetector.Finding finding : result.findings()) {
            if (finding.kind() == key.kind() && finding.blockStartHour() == key.blockStartHour()) {
                return new PatternEvidence("DETECTED", finding.eligibleDays(), finding.affectedDays(),
                        finding.affectedShare());
            }
        }
        int eligible = result.eligibleDaysByBlock().get(key.blockStartHour() / policy.blockHours());
        return new PatternEvidence(eligible >= policy.minEligibleDays() ? "NOT_DETECTED" : "INSUFFICIENT_EVIDENCE",
                eligible, null, null);
    }

    private static double veryLow(Metrics metrics) {
        for (Range range : metrics.ranges()) {
            if ("VERY_LOW".equals(range.band())) {
                return range.samplePercent();
            }
        }
        return 0;
    }

    private static long tenths(double percent) {
        return Math.round(percent * 10);
    }
}
