package com.repocare.backend.healthsummary;

import static com.repocare.backend.healthsummary.HealthSummaryFixtures.TODAY;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.cbc;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.completed;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.hba1c;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.lipid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import com.repocare.backend.healthsummary.evidence.EvidenceSelection;
import com.repocare.backend.healthsummary.evidence.HealthSummaryEvidence;
import com.repocare.backend.healthsummary.score.HeartHealthScore;
import com.repocare.backend.healthsummary.score.HeartHealthScoreCalculator;
import com.repocare.backend.healthsummary.score.ScoreBasisItem;
import com.repocare.backend.healthsummary.status.AttentionItem;
import com.repocare.backend.healthsummary.status.HealthStatus;
import com.repocare.backend.healthsummary.status.OverallStatus;
import com.repocare.backend.healthsummary.status.OverallStatusCalculator;
import com.repocare.backend.healthsummary.summary.BiomarkerHighlight;
import com.repocare.backend.healthsummary.summary.LatestReport;
import com.repocare.backend.healthsummary.summary.LatestReportSelector;
import com.repocare.backend.healthsummary.summary.LatestSummaryWriter;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The Overall Status Examples in shared/domain/health-summary.md, through evidence, score, status and wording. */
class HealthSummaryDomainExamplesTests {

    private static final double HEIGHT_CM = 175.0;

    @Test
    void cbcThisYearAllNormalWithIncompleteScoreIsGood() {
        Result result = run(70.0, completed("rep-cbc", "2026-03-10",
                cbc("HGB", 1, 14.0, "NORMAL"), cbc("WBC", 7, 6.0, "NORMAL")));

        assertThat(result.score().healthScore()).isNull();
        assertThat(result.status()).isEqualTo(new HealthStatus(OverallStatus.GOOD, List.of()));
        assertThat(result.summary()).isEqualTo("Your recent results are within their provided reference ranges. "
                + "Add a recent lipid profile and a recent HbA1c or fasting glucose result to calculate your "
                + "Heart Health Score.");
    }

    @Test
    void profileOnlyBmi22IsIncomplete() {
        Result result = run(weightForBmi(22));

        assertThat(result.score().healthScore()).isNull();
        assertThat(result.score().scoreBasis().get(0).points()).isEqualTo(100);
        assertThat(result.status()).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
        assertThat(result.summary()).isEqualTo(
                "Not enough recent health data is available yet to generate a complete health summary. "
                        + "Add a recent lipid profile and a recent HbA1c or fasting glucose result to calculate "
                        + "your Heart Health Score.");
    }

    @Test
    void profileOnlyBmi27IsIncompleteNotAttention() {
        Result result = run(weightForBmi(27));

        assertThat(result.score().healthScore()).isNull();
        assertThat(result.score().scoreBasis().get(0).points()).isEqualTo(70);
        assertThat(result.status()).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
    }

    @Test
    void profileOnlyBmi31IsAttentionWithProfileBmi() {
        Result result = run(weightForBmi(31));

        assertThat(result.score().healthScore()).isNull();
        assertThat(result.status()).isEqualTo(new HealthStatus(OverallStatus.ATTENTION,
                List.of(new AttentionItem(AttentionItem.Type.PROFILE_BMI, null, 1, null, null))));
        assertThat(result.summary()).startsWith("Your BMI may need attention. Add a recent lipid profile");
    }

    @Test
    void onlyReport30MonthsOldWithHighLdlIsIncompleteButStillShown() {
        Result result = run(70.0, completed("rep-old", "2024-04-11", lipid("LDL_C", 3, 190.0, "HIGH")));

        assertThat(result.status()).isEqualTo(new HealthStatus(OverallStatus.INCOMPLETE, List.of()));
        assertThat(result.latest().reportId()).isEqualTo("rep-old");
        assertThat(result.latest().reportDate()).isEqualTo(LocalDate.parse("2024-04-11"));
        assertThat(result.latest().biomarkers()).extracting(BiomarkerHighlight::code, BiomarkerHighlight::flag)
                .containsExactly(tuple("LDL_C", "HIGH"));
        assertThat(result.score().scoreBasis().get(1).reason()).isEqualTo(ScoreBasisItem.Reason.NO_RECENT_RESULT);
    }

    @Test
    void diagnosticHba1cIsNotScorableButIsAttention() {
        Result result = run(70.0,
                completed("rep-2026-09", "2026-09-10", hba1c(7.2, "HIGH")),
                completed("rep-2025-03", "2025-03-10", hba1c(5.4, "NORMAL")));

        assertThat(result.score().healthScore()).isNull();
        assertThat(result.score().scoreBasis().get(2)).isEqualTo(new ScoreBasisItem(ScoreBasisItem.Component.GLUCOSE,
                ScoreBasisItem.Status.UNAVAILABLE, null, ScoreBasisItem.Reason.RESULT_NOT_SCORABLE,
                ScoreBasisItem.SourceType.MEDICAL_REPORT, "rep-2026-09", LocalDate.parse("2026-09-10")));
        assertThat(result.status()).isEqualTo(new HealthStatus(OverallStatus.ATTENTION, List.of(
                new AttentionItem(AttentionItem.Type.MEDICAL_REPORT, "BLOOD_GLUCOSE", 1, "rep-2026-09",
                        LocalDate.parse("2026-09-10")))));
        assertThat(result.summary()).isEqualTo("1 result in your blood glucose tests may need attention. "
                + "Add a recent lipid profile to calculate your Heart Health Score. "
                + "Your latest glucose result can't be used for the Heart Health Score.");
        assertThat(result.summary()).doesNotContain("7.2").doesNotContain("5.4");
    }

    private static Result run(double weightKg, EvidenceReport... reports) {
        List<EvidenceReport> all = List.of(reports);
        HealthSummaryEvidence evidence = EvidenceSelection.select(all, List.of(), TODAY);
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, HEIGHT_CM, weightKg, evidence);
        HealthStatus status = OverallStatusCalculator.calculate(all, TODAY, score.bmi());
        return new Result(score, status, LatestReportSelector.select(all),
                LatestSummaryWriter.write(score, status, evidence.knownDiabetes()));
    }

    private static double weightForBmi(double bmi) {
        return bmi * (HEIGHT_CM / 100) * (HEIGHT_CM / 100);
    }

    private record Result(HeartHealthScore score, HealthStatus status, LatestReport latest, String summary) {
    }
}
