package com.repocare.backend.healthsummary.status;

import static com.repocare.backend.healthsummary.HealthSummaryFixtures.TODAY;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.biomarker;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.cbc;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.completed;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.hba1c;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.report;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import com.repocare.backend.healthsummary.evidence.EvidenceSelection;
import com.repocare.backend.healthsummary.score.HeartHealthScoreCalculator;
import com.repocare.backend.healthsummary.status.AttentionItem.Type;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OverallStatusCalculatorTests {

    @Test
    void newerNormalResultReplacesOlderLow() {
        HealthStatus status = calculate(null,
                completed("rep-new", "2026-06-01", cbc("HGB", 1, 14.0, "NORMAL")),
                completed("rep-old", "2026-01-01", cbc("HGB", 1, 11.0, "LOW")));

        assertThat(status).isEqualTo(new HealthStatus(OverallStatus.GOOD, List.of()));
    }

    @Test
    void newerMeasuredResultWithNullFlagReplacesOlderLow() {
        HealthStatus status = calculate(null,
                completed("rep-new", "2026-06-01", cbc("HGB", 1, 14.0, null)),
                completed("rep-old", "2026-01-01", cbc("HGB", 1, 11.0, "LOW")));

        // Not attention, and the superseded LOW does not count as a flag either.
        assertThat(status).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
    }

    @Test
    void newerNullFlagResultReplacesOlderNormal() {
        HealthStatus status = calculate(null,
                completed("rep-new", "2026-06-01", cbc("HGB", 1, 14.0, null)),
                completed("rep-old", "2026-01-01", cbc("HGB", 1, 13.5, "NORMAL")));

        assertThat(status).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
    }

    @Test
    void oneCodeWithNewestNormalIsGoodEvenWhenAnotherCodeHasNullFlag() {
        HealthStatus status = calculate(null,
                completed("rep-new", "2026-06-01", cbc("HGB", 1, 14.0, null)),
                completed("rep-old", "2026-01-01", cbc("HGB", 1, 13.5, "NORMAL"), cbc("WBC", 7, 6.0, "NORMAL")));

        assertThat(status).isEqualTo(new HealthStatus(OverallStatus.GOOD, List.of()));
    }

    @Test
    void newerUnmeasuredResultDoesNotReplaceOlderLow() {
        HealthStatus status = calculate(null,
                completed("rep-new", "2026-06-01", cbc("HGB", 1, null, null)),
                completed("rep-old", "2026-01-01", cbc("HGB", 1, 11.0, "LOW")));

        assertThat(status.attentionItems()).containsExactly(
                new AttentionItem(Type.MEDICAL_REPORT, "CBC", 1, "rep-old", LocalDate.parse("2026-01-01")));
    }

    @Test
    void flaggedResultExactly24MonthsOldCounts() {
        HealthStatus status = calculate(null, completed("rep-edge", "2024-10-11", cbc("HGB", 1, 11.0, "LOW")));

        assertThat(status.overallStatus()).isEqualTo(OverallStatus.ATTENTION);
        assertThat(status.attentionItems()).containsExactly(
                new AttentionItem(Type.MEDICAL_REPORT, "CBC", 1, "rep-edge", LocalDate.parse("2024-10-11")));
    }

    @Test
    void flaggedResult24MonthsAndOneDayOldIsIgnored() {
        HealthStatus status = calculate(null, completed("rep-old", "2024-10-10", cbc("HGB", 1, 11.0, "LOW")));

        assertThat(status).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
    }

    @Test
    void reportThatIsNotCompletedIsIgnored() {
        HealthStatus status = calculate(null, report("rep-failed", "FAILED", "2026-09-01", cbc("HGB", 1, 11.0, "LOW")));

        assertThat(status).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
    }

    @ParameterizedTest
    @CsvSource({"29.99, false", "30.0, true", "18.49, true", "18.5, false"})
    void bmiAttentionBoundaries(double bmi, boolean attention) {
        HealthStatus status = calculate(bmi);

        if (attention) {
            assertThat(status.overallStatus()).isEqualTo(OverallStatus.ATTENTION);
            assertThat(status.attentionItems())
                    .containsExactly(new AttentionItem(Type.PROFILE_BMI, null, 1, null, null));
        } else {
            assertThat(status).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
        }
    }

    @Test
    void age19WithBmi35IsNotAttention() {
        Double bmi = HeartHealthScoreCalculator.calculate(19, 100.0, 35.0,
                EvidenceSelection.select(List.of(), List.of(), TODAY)).bmi();

        assertThat(bmi).isNull();
        assertThat(calculate(bmi)).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
    }

    @Test
    void threeFlagsInOneCbcReportAreOneItem() {
        HealthStatus status = calculate(null, completed("rep-cbc", "2026-09-01",
                cbc("HGB", 1, 11.0, "LOW"),
                cbc("RBC", 2, 4.8, "NORMAL"),
                cbc("WBC", 7, 12.5, "HIGH"),
                cbc("PLT", 8, 480.0, "HIGH")));

        assertThat(status.attentionItems()).containsExactly(
                new AttentionItem(Type.MEDICAL_REPORT, "CBC", 3, "rep-cbc", LocalDate.parse("2026-09-01")));
    }

    @Test
    void samePanelInTwoReportsIsTwoItemsNewestFirst() {
        HealthStatus status = calculate(null,
                completed("rep-old", "2026-05-01", cbc("WBC", 7, 12.5, "HIGH")),
                completed("rep-new", "2026-09-01", cbc("HGB", 1, 11.0, "LOW")));

        assertThat(status.attentionItems()).containsExactly(
                new AttentionItem(Type.MEDICAL_REPORT, "CBC", 1, "rep-new", LocalDate.parse("2026-09-01")),
                new AttentionItem(Type.MEDICAL_REPORT, "CBC", 1, "rep-old", LocalDate.parse("2026-05-01")));
    }

    @Test
    void profileBmiComesBeforeReportItems() {
        HealthStatus status = calculate(31.0,
                completed("rep-a", "2026-09-01", cbc("HGB", 1, 11.0, "LOW")),
                completed("rep-b", "2026-03-01", hba1c(6.0, "HIGH")));

        assertThat(status.attentionItems()).extracting(AttentionItem::type, AttentionItem::sourceReportId)
                .containsExactly(
                        tuple(Type.PROFILE_BMI, null),
                        tuple(Type.MEDICAL_REPORT, "rep-a"),
                        tuple(Type.MEDICAL_REPORT, "rep-b"));
    }

    @Test
    void sameDateItemsAreOrderedByPanelWithNullLastThenReportId() {
        HealthStatus status = calculate(null,
                completed("rep-2", "2026-09-01", cbc("HGB", 1, 11.0, "LOW")),
                completed("rep-1", "2026-09-01",
                        cbc("WBC", 7, 12.5, "HIGH"),
                        biomarker("OLD_CODE", null, null, 3.0, ValueComparator.EQ, "u", "HIGH"),
                        hba1c(6.0, "HIGH")));

        assertThat(status.attentionItems()).extracting(AttentionItem::panel, AttentionItem::sourceReportId)
                .containsExactly(
                        tuple("BLOOD_GLUCOSE", "rep-1"),
                        tuple("CBC", "rep-1"),
                        tuple("CBC", "rep-2"),
                        tuple(null, "rep-1"));
    }

    @Test
    void onlyNullFlagsInWindowIsIncomplete() {
        HealthStatus status = calculate(null, completed("rep-1", "2026-09-01",
                cbc("HGB", 1, 14.0, null), cbc("WBC", 7, 6.0, null)));

        assertThat(status).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
    }

    @Test
    void oneNormalFlagInWindowIsGood() {
        HealthStatus status = calculate(null, completed("rep-1", "2026-09-01",
                cbc("HGB", 1, 14.0, null), cbc("WBC", 7, 6.0, "NORMAL")));

        assertThat(status).isEqualTo(new HealthStatus(OverallStatus.GOOD, List.of()));
    }

    @Test
    void flagWithoutMeasuredValueDoesNotMakeGood() {
        HealthStatus status = calculate(null, completed("rep-1", "2026-09-01",
                biomarker("HGB", "CBC", 1, null, null, "g/dL", "NORMAL")));

        assertThat(status).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
    }

    @Test
    void attentionItemsMustMatchStatus() {
        assertThatThrownBy(() -> new HealthStatus(OverallStatus.ATTENTION, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HealthStatus(OverallStatus.GOOD, List.of(AttentionItem.profileBmi())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static HealthStatus calculate(Double bmi, EvidenceReport... reports) {
        return OverallStatusCalculator.calculate(List.of(reports), TODAY, bmi);
    }
}
