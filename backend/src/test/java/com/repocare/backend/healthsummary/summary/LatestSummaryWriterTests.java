package com.repocare.backend.healthsummary.summary;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.healthsummary.score.HeartHealthScore;
import com.repocare.backend.healthsummary.score.ScoreBasisItem;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.Component;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.Reason;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.SourceType;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.Status;
import com.repocare.backend.healthsummary.status.AttentionItem;
import com.repocare.backend.healthsummary.status.HealthStatus;
import com.repocare.backend.healthsummary.status.OverallStatus;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class LatestSummaryWriterTests {

    private static final HealthStatus GOOD = new HealthStatus(OverallStatus.GOOD, List.of());
    private static final HealthStatus INCOMPLETE = new HealthStatus(OverallStatus.INCOMPLETE, List.of());

    // Reference wording table (shared/domain/health-summary.md, Latest Summary Wording).

    @Test
    void referenceGoodWithScore() {
        assertThat(LatestSummaryWriter.write(score(87, used(Component.BMI, 100), used(Component.LIPIDS, 100),
                used(Component.GLUCOSE, 60)), GOOD, false))
                .isEqualTo("Your estimated Heart Health Score is 87/100. "
                        + "Your recent results are within their provided reference ranges.");
    }

    @Test
    void referenceAttentionWithScore() {
        assertThat(LatestSummaryWriter.write(score(87, used(Component.BMI, 100), used(Component.LIPIDS, 100),
                used(Component.GLUCOSE, 60)), attention(report("BLOOD_GLUCOSE", 1)), false))
                .isEqualTo("Your estimated Heart Health Score is 87/100. "
                        + "1 result in your blood glucose tests may need attention.");
    }

    @Test
    void referenceGoodWithoutScore() {
        assertThat(LatestSummaryWriter.write(score(null, used(Component.BMI, 100),
                unavailable(Component.LIPIDS, Reason.NO_RECENT_RESULT), used(Component.GLUCOSE, 100)), GOOD, false))
                .isEqualTo("Your recent results are within their provided reference ranges. "
                        + "Add a recent lipid profile to calculate your Heart Health Score.");
    }

    @Test
    void referenceAttentionWithoutScore() {
        assertThat(LatestSummaryWriter.write(score(null, used(Component.BMI, 100),
                unavailable(Component.LIPIDS, Reason.NO_RECENT_RESULT),
                unavailable(Component.GLUCOSE, Reason.NO_RECENT_RESULT)), attention(report("CBC", 3)), false))
                .isEqualTo("3 results in your blood count (CBC) may need attention. Add a recent lipid profile "
                        + "and a recent HbA1c or fasting glucose result to calculate your Heart Health Score.");
    }

    @Test
    void referenceEmptyStateEqualsTheContract() {
        assertThat(LatestSummaryWriter.write(allUnavailable(Reason.MISSING_PROFILE_DATA), INCOMPLETE, false))
                .isEqualTo("Not enough recent health data is available yet to generate a complete health summary. "
                        + "Add your age, height, and weight to your profile to calculate your Heart Health Score.");
    }

    // Composition rules.

    @Test
    void threeAttentionItemsGiveTwoSentencesAndOneMorePanel() {
        String summary = LatestSummaryWriter.write(fullScore(), attention(
                profileBmi(), report("CBC", 3), report("LFT", 1)), false);

        assertThat(summary).isEqualTo("Your estimated Heart Health Score is 100/100. Your BMI may need attention. "
                + "3 results in your blood count (CBC) may need attention. "
                + "Results in 1 more panel may need attention.");
    }

    @Test
    void fourAttentionItemsGiveTwoMorePanels() {
        String summary = LatestSummaryWriter.write(fullScore(), attention(
                report("KFT", 2), report("LFT", 1), report("LIPID_PROFILE", 1), report("CBC", 1)), false);

        assertThat(summary).isEqualTo("Your estimated Heart Health Score is 100/100. "
                + "2 results in your kidney function tests (KFT) may need attention. "
                + "1 result in your liver function tests (LFT) may need attention. "
                + "Results in 2 more panels may need attention.");
    }

    @Test
    void nullPanelIsARecentReport() {
        assertThat(LatestSummaryWriter.write(fullScore(), attention(report(null, 2)), false))
                .isEqualTo("Your estimated Heart Health Score is 100/100. "
                        + "2 results in a recent report may need attention.");
        assertThat(LatestSummaryWriter.write(fullScore(), attention(report("LIPID_PROFILE", 1)), false))
                .endsWith("1 result in your lipid profile may need attention.");
    }

    @Test
    void knownDiabetesMissingGlucoseAsksForHba1cOnly() {
        assertThat(LatestSummaryWriter.write(score(null, used(Component.BMI, 100), used(Component.LIPIDS, 100),
                unavailable(Component.GLUCOSE, Reason.NO_RECENT_RESULT)), GOOD, true))
                .isEqualTo("Your recent results are within their provided reference ranges. "
                        + "Add a recent HbA1c result to calculate your Heart Health Score.");
    }

    @Test
    void ageNotEligibleWording() {
        assertThat(LatestSummaryWriter.write(allUnavailable(Reason.AGE_NOT_ELIGIBLE), GOOD, false))
                .isEqualTo("Your recent results are within their provided reference ranges. "
                        + "The Heart Health Score is available for adults aged 20 and over.");
    }

    @Test
    void threeMissingItemsUseSerialComma() {
        assertThat(LatestSummaryWriter.write(score(null, unavailable(Component.BMI, Reason.MISSING_PROFILE_DATA),
                unavailable(Component.LIPIDS, Reason.NO_RECENT_RESULT),
                unavailable(Component.GLUCOSE, Reason.NO_RECENT_RESULT)), INCOMPLETE, false))
                .isEqualTo("Not enough recent health data is available yet to generate a complete health summary. "
                        + "Add your height and weight to your profile, a recent lipid profile, and a recent HbA1c "
                        + "or fasting glucose result to calculate your Heart Health Score.");
    }

    @Test
    void addSentenceComesBeforePerItemSentencesInScoreBasisOrder() {
        assertThat(LatestSummaryWriter.write(score(null, unavailable(Component.BMI, Reason.BMI_NOT_SCORED),
                unavailable(Component.LIPIDS, Reason.RESULT_NOT_SCORABLE),
                unavailable(Component.GLUCOSE, Reason.NO_RECENT_RESULT)), GOOD, false))
                .isEqualTo("Your recent results are within their provided reference ranges. "
                        + "Add a recent HbA1c or fasting glucose result to calculate your Heart Health Score. "
                        + "The Heart Health Score does not use your current BMI range. "
                        + "Your latest lipid result can't be used for the Heart Health Score.");
    }

    @Test
    void notScorableGlucoseOnlyHasNoAddSentence() {
        assertThat(LatestSummaryWriter.write(score(null, used(Component.BMI, 100), used(Component.LIPIDS, 100),
                unavailable(Component.GLUCOSE, Reason.RESULT_NOT_SCORABLE)), attention(report("BLOOD_GLUCOSE", 1)),
                false))
                .isEqualTo("1 result in your blood glucose tests may need attention. "
                        + "Your latest glucose result can't be used for the Heart Health Score.");
    }

    @Test
    void joinItems() {
        assertThat(LatestSummaryWriter.joinItems(List.of("a"))).isEqualTo("a");
        assertThat(LatestSummaryWriter.joinItems(List.of("a", "b"))).isEqualTo("a and b");
        assertThat(LatestSummaryWriter.joinItems(List.of("a", "b", "c"))).isEqualTo("a, b, and c");
    }

    private static HeartHealthScore fullScore() {
        return score(100, used(Component.BMI, 100), used(Component.LIPIDS, 100), used(Component.GLUCOSE, 100));
    }

    private static HeartHealthScore allUnavailable(Reason reason) {
        return score(null, unavailable(Component.BMI, reason), unavailable(Component.LIPIDS, reason),
                unavailable(Component.GLUCOSE, reason));
    }

    private static HeartHealthScore score(Integer healthScore, ScoreBasisItem... items) {
        return new HeartHealthScore(healthScore, List.of(items), null);
    }

    private static ScoreBasisItem used(Component component, int points) {
        return new ScoreBasisItem(component, Status.USED, points, null,
                component == Component.BMI ? SourceType.PROFILE : SourceType.MEDICAL_REPORT, null, null);
    }

    private static ScoreBasisItem unavailable(Component component, Reason reason) {
        return new ScoreBasisItem(component, Status.UNAVAILABLE, null, reason, null, null, null);
    }

    private static HealthStatus attention(AttentionItem... items) {
        return new HealthStatus(OverallStatus.ATTENTION, List.of(items));
    }

    private static AttentionItem report(String panel, int count) {
        return new AttentionItem(AttentionItem.Type.MEDICAL_REPORT, panel, count, "rep-1",
                LocalDate.parse("2026-09-01"));
    }

    private static AttentionItem profileBmi() {
        return new AttentionItem(AttentionItem.Type.PROFILE_BMI, null, 1, null, null);
    }
}
