package com.repocare.backend.healthsummary.score;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.healthsummary.evidence.EvidenceBiomarker;
import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import com.repocare.backend.healthsummary.evidence.EvidenceSelection;
import com.repocare.backend.healthsummary.evidence.HealthSummaryEvidence;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.Component;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.Reason;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.SourceType;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.Status;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HeartHealthScoreCalculatorTests {

    private static final LocalDate TODAY = LocalDate.parse("2026-10-11");
    private static final List<String> NO_CONDITIONS = List.of();
    private static final List<String> KNOWN_DIABETES = List.of("Type 2 Diabetes");

    @ParameterizedTest
    @CsvSource({
            "18.49,", "18.5, 100", "24.99, 100", "25.0, 70", "29.99, 70",
            "30.0, 30", "34.99, 30", "35.0, 15", "39.99, 15", "40.0, 0"
    })
    void bmiBoundariesAtHeight100WhereBmiEqualsWeight(double weightKg, Integer expectedPoints) {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(40, 100.0, weightKg, scorableEvidence());

        assertThat(score.bmi()).isEqualTo(weightKg);
        ScoreBasisItem bmi = score.scoreBasis().get(0);
        if (expectedPoints == null) {
            assertUnavailable(bmi, Component.BMI, Reason.BMI_NOT_SCORED, SourceType.PROFILE, null, null);
            assertThat(score.healthScore()).isNull();
        } else {
            assertThat(bmi).isEqualTo(new ScoreBasisItem(Component.BMI, Status.USED, expectedPoints, null,
                    SourceType.PROFILE, null, null));
            assertThat(score.healthScore()).isNotNull();
        }
    }

    @ParameterizedTest
    @CsvSource({"70, 100", "95, 30", "85, 70"})
    void realisticBmiAt175Cm(double weightKg, int expectedPoints) {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 175.0, weightKg, scorableEvidence());

        assertThat(score.bmi()).isCloseTo(weightKg / (1.75 * 1.75), within(1e-12));
        assertThat(score.scoreBasis().get(0).points()).isEqualTo(expectedPoints);
    }

    @Test
    void bmiIsNotRoundedBeforeBanding() {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 175.0, 76.4, scorableEvidence());

        assertThat(score.bmi()).isBetween(24.9, 25.0);
        assertThat(score.scoreBasis().get(0).points()).isEqualTo(100);
    }

    @ParameterizedTest
    @CsvSource({
            ", 70", "0, 70", "-175, 70", "NaN, 70", "Infinity, 70",
            "175, ", "175, 0", "175, -70", "175, NaN", "175, Infinity"
    })
    void missingOrInvalidHeightOrWeightIsMissingProfileData(Double heightCm, Double weightKg) {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, heightCm, weightKg, scorableEvidence());

        assertUnavailable(score.scoreBasis().get(0), Component.BMI, Reason.MISSING_PROFILE_DATA, null, null, null);
        assertThat(score.bmi()).isNull();
        assertThat(score.healthScore()).isNull();
        assertThat(score.scoreBasis().get(1).used()).isTrue();
        assertThat(score.scoreBasis().get(2).used()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"1.75, 70", "49.99, 70", "250.01, 70", "175, 1.99", "175, 400.01", "175, 70000"})
    void heightOrWeightOutsideProfileBoundsIsNotScored(Double heightCm, Double weightKg) {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, heightCm, weightKg, scorableEvidence());

        assertUnavailable(score.scoreBasis().get(0), Component.BMI, Reason.MISSING_PROFILE_DATA, null, null, null);
        assertThat(score.bmi()).isNull();
        assertThat(score.healthScore()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"50, 2", "250, 400", "50, 400", "250, 2"})
    void heightAndWeightOnTheProfileBoundsAreStillUsed(Double heightCm, Double weightKg) {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, heightCm, weightKg, scorableEvidence());

        assertThat(score.bmi()).isCloseTo(weightKg / Math.pow(heightCm / 100.0, 2), within(1e-9));
    }

    @Test
    void nonFiniteBmiIsMissingProfileData() {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 1e-200, 70.0, scorableEvidence());

        assertUnavailable(score.scoreBasis().get(0), Component.BMI, Reason.MISSING_PROFILE_DATA, null, null, null);
        assertThat(score.bmi()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "129, 100", "130, 60", "159, 60", "160, 40", "189, 40",
            "190, 20", "219, 20", "220, 0"
    })
    void nonHdlBoundariesThroughTheFullPath(double nonHdl, int expectedPoints) {
        HealthSummaryEvidence evidence = EvidenceSelection.select(List.of(
                report("rep-lipid", "2026-09-01", lipid("NON_HDL_C", nonHdl)),
                report("rep-glucose", "2026-08-01", hba1c(5.4))), NO_CONDITIONS, TODAY);

        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 175.0, 70.0, evidence);

        assertThat(score.scoreBasis().get(1)).isEqualTo(new ScoreBasisItem(Component.LIPIDS, Status.USED,
                expectedPoints, null, SourceType.MEDICAL_REPORT, "rep-lipid", LocalDate.parse("2026-09-01")));
    }

    @ParameterizedTest
    @CsvSource({
            "HBA1C, 5.6, false, 100", "HBA1C, 5.7, false, 60", "HBA1C, 6.4, false, 60",
            "GLUCOSE_FASTING, 99, false, 100", "GLUCOSE_FASTING, 100, false, 60", "GLUCOSE_FASTING, 125, false, 60",
            "HBA1C, 6.9, true, 40", "HBA1C, 7.0, true, 30", "HBA1C, 7.9, true, 30", "HBA1C, 8.0, true, 20",
            "HBA1C, 9.0, true, 10", "HBA1C, 9.9, true, 10", "HBA1C, 10.0, true, 0"
    })
    void glucoseBoundariesThroughTheFullPath(String code, double value, boolean knownDiabetes, int expectedPoints) {
        EvidenceBiomarker glucose = "HBA1C".equals(code) ? hba1c(value) : fasting(value);
        HealthSummaryEvidence evidence = EvidenceSelection.select(List.of(
                report("rep-lipid", "2026-09-01", lipid("NON_HDL_C", 100)),
                report("rep-glucose", "2026-08-01", glucose)),
                knownDiabetes ? KNOWN_DIABETES : NO_CONDITIONS, TODAY);

        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 175.0, 70.0, evidence);

        assertThat(score.scoreBasis().get(2)).isEqualTo(new ScoreBasisItem(Component.GLUCOSE, Status.USED,
                expectedPoints, null, SourceType.MEDICAL_REPORT, "rep-glucose", LocalDate.parse("2026-08-01")));
    }

    @Test
    void contractExampleSummaryWithScoreIs87() {
        HealthSummaryEvidence evidence = EvidenceSelection.select(List.of(
                report("rep_123456", "2026-06-20", fasting(104)),
                report("rep_120001", "2026-05-15", lipid("NON_HDL_C", 120))), NO_CONDITIONS, TODAY);

        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 175.0, 70.0, evidence);

        assertThat(score.healthScore()).isEqualTo(87);
        assertThat(score.scoreBasis()).containsExactly(
                new ScoreBasisItem(Component.BMI, Status.USED, 100, null, SourceType.PROFILE, null, null),
                new ScoreBasisItem(Component.LIPIDS, Status.USED, 100, null, SourceType.MEDICAL_REPORT,
                        "rep_120001", LocalDate.parse("2026-05-15")),
                new ScoreBasisItem(Component.GLUCOSE, Status.USED, 60, null, SourceType.MEDICAL_REPORT,
                        "rep_123456", LocalDate.parse("2026-06-20")));
    }

    @Test
    void contractWrappedExampleWithBmi27Is90() {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 175.0, 85.0, scorableEvidence());

        assertThat(score.scoreBasis()).extracting(ScoreBasisItem::points).containsExactly(70, 100, 100);
        assertThat(score.healthScore()).isEqualTo(90);
    }

    @Test
    void kitScenarioS10KnownDiabetesHba1c75Is77() {
        HealthSummaryEvidence evidence = EvidenceSelection.select(List.of(
                report("rep-glucose", "2026-10-11", hba1c(7.5)),
                report("rep-lipid", "2026-10-11", lipid("TOTAL_CHOLESTEROL", 180), lipid("HDL_C", 55))),
                KNOWN_DIABETES, TODAY);

        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 175.0, 70.0, evidence);

        assertThat(score.scoreBasis()).extracting(ScoreBasisItem::points).containsExactly(100, 100, 30);
        assertThat(score.healthScore()).isEqualTo(77);
    }

    @ParameterizedTest
    @CsvSource({
            "100, 6.0, 260, 87", // 100 + 100 + 60 = 260, mean 86.67
            "130, 6.0, 220, 73", // 100 + 60 + 60 = 220, mean 73.33
            "170, 5.4, 240, 80"  // 100 + 40 + 100 = 240, mean 80.00
    })
    void meanOfThreeIntegerPointsRoundsToNearest(double nonHdl, double hba1c, int expectedSum, int expectedScore) {
        HealthSummaryEvidence evidence = EvidenceSelection.select(List.of(
                report("rep-lipid", "2026-09-01", lipid("NON_HDL_C", nonHdl)),
                report("rep-glucose", "2026-08-01", hba1c(hba1c))), NO_CONDITIONS, TODAY);

        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 175.0, 70.0, evidence);

        assertThat(score.scoreBasis().stream().mapToInt(ScoreBasisItem::points).sum()).isEqualTo(expectedSum);
        assertThat(score.healthScore()).isEqualTo(expectedScore);
    }

    @Test
    void missingAgeMakesEveryComponentMissingProfileDataEvenWithReportEvidence() {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(null, 175.0, 70.0, scorableEvidence());

        assertAllUnavailable(score, Reason.MISSING_PROFILE_DATA);
    }

    @ParameterizedTest
    @CsvSource({"0", "-5"})
    void invalidAgeIsMissingProfileData(int age) {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(age, 175.0, 70.0, scorableEvidence());

        assertAllUnavailable(score, Reason.MISSING_PROFILE_DATA);
    }

    @ParameterizedTest
    @CsvSource({"1", "17", "19"})
    void ageUnder20IsNotEligible(int age) {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(age, 175.0, 70.0, scorableEvidence());

        assertAllUnavailable(score, Reason.AGE_NOT_ELIGIBLE);
    }

    @Test
    void age20IsEvaluated() {
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(20, 175.0, 70.0, scorableEvidence());

        assertThat(score.scoreBasis()).allMatch(ScoreBasisItem::used);
        assertThat(score.healthScore()).isEqualTo(100);
        assertThat(score.bmi()).isNotNull();
    }

    @Test
    void oneNotScorableComponentNullsTheScoreButKeepsTheOthersUsed() {
        HealthSummaryEvidence evidence = EvidenceSelection.select(List.of(
                report("rep-diagnostic", "2026-09-10", hba1c(7.2)),
                report("rep-lipid", "2026-06-01", lipid("NON_HDL_C", 140)),
                report("rep-old-normal", "2025-03-10", hba1c(5.4))), NO_CONDITIONS, TODAY);

        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 175.0, 85.0, evidence);

        assertThat(score.healthScore()).isNull();
        assertThat(score.scoreBasis().get(0)).isEqualTo(
                new ScoreBasisItem(Component.BMI, Status.USED, 70, null, SourceType.PROFILE, null, null));
        assertThat(score.scoreBasis().get(1)).isEqualTo(new ScoreBasisItem(Component.LIPIDS, Status.USED, 60, null,
                SourceType.MEDICAL_REPORT, "rep-lipid", LocalDate.parse("2026-06-01")));
        assertUnavailable(score.scoreBasis().get(2), Component.GLUCOSE, Reason.RESULT_NOT_SCORABLE,
                SourceType.MEDICAL_REPORT, "rep-diagnostic", LocalDate.parse("2026-09-10"));
    }

    @Test
    void noRecentResultHasNoSource() {
        HealthSummaryEvidence evidence = EvidenceSelection.select(List.of(
                report("rep-lipid", "2026-06-01", lipid("NON_HDL_C", 120))), NO_CONDITIONS, TODAY);

        HeartHealthScore score = HeartHealthScoreCalculator.calculate(30, 175.0, 70.0, evidence);

        assertThat(score.healthScore()).isNull();
        assertUnavailable(score.scoreBasis().get(2), Component.GLUCOSE, Reason.NO_RECENT_RESULT, null, null, null);
    }

    @Test
    void emptyStateInputYieldsTheContractEmptyStateScoreBasis() {
        HealthSummaryEvidence evidence = EvidenceSelection.select(List.of(), List.of(), TODAY);

        HeartHealthScore score = HeartHealthScoreCalculator.calculate(null, null, null, evidence);

        assertThat(score.healthScore()).isNull();
        assertThat(score.bmi()).isNull();
        assertThat(score.scoreBasis()).containsExactly(
                new ScoreBasisItem(Component.BMI, Status.UNAVAILABLE, null, Reason.MISSING_PROFILE_DATA,
                        null, null, null),
                new ScoreBasisItem(Component.LIPIDS, Status.UNAVAILABLE, null, Reason.MISSING_PROFILE_DATA,
                        null, null, null),
                new ScoreBasisItem(Component.GLUCOSE, Status.UNAVAILABLE, null, Reason.MISSING_PROFILE_DATA,
                        null, null, null));
    }

    private static void assertAllUnavailable(HeartHealthScore score, Reason reason) {
        assertThat(score.healthScore()).isNull();
        assertThat(score.bmi()).isNull();
        assertThat(score.scoreBasis()).hasSize(3);
        assertUnavailable(score.scoreBasis().get(0), Component.BMI, reason, null, null, null);
        assertUnavailable(score.scoreBasis().get(1), Component.LIPIDS, reason, null, null, null);
        assertUnavailable(score.scoreBasis().get(2), Component.GLUCOSE, reason, null, null, null);
    }

    private static void assertUnavailable(ScoreBasisItem item, Component component, Reason reason,
            SourceType sourceType, String sourceReportId, LocalDate reportDate) {
        assertThat(item).isEqualTo(new ScoreBasisItem(component, Status.UNAVAILABLE, null, reason, sourceType,
                sourceReportId, reportDate));
    }

    /** Lipids 100 and glucose 100 points. */
    private static HealthSummaryEvidence scorableEvidence() {
        return EvidenceSelection.select(List.of(
                report("rep-lipid", "2026-09-01", lipid("NON_HDL_C", 100)),
                report("rep-glucose", "2026-08-01", hba1c(5.4))), NO_CONDITIONS, TODAY);
    }

    private static EvidenceReport report(String reportId, String reportDate, EvidenceBiomarker... biomarkers) {
        return new EvidenceReport(reportId, "COMPLETED", LocalDate.parse(reportDate),
                Instant.parse(reportDate + "T08:00:00Z"), Instant.parse(reportDate + "T08:05:00Z"), List.of(biomarkers));
    }

    private static EvidenceBiomarker lipid(String code, double value) {
        return new EvidenceBiomarker(code, null, value, ValueComparator.EQ, "mg/dL", "NORMAL", "LIPID_PROFILE", null);
    }

    private static EvidenceBiomarker hba1c(double value) {
        return new EvidenceBiomarker("HBA1C", null, value, ValueComparator.EQ, "%", "NORMAL", "BLOOD_GLUCOSE", null);
    }

    private static EvidenceBiomarker fasting(double value) {
        return new EvidenceBiomarker("GLUCOSE_FASTING", null, value, ValueComparator.EQ, "mg/dL", "NORMAL",
                "BLOOD_GLUCOSE", null);
    }
}
