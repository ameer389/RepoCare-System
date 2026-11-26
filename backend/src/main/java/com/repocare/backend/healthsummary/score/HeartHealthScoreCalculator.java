package com.repocare.backend.healthsummary.score;

import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.healthsummary.evidence.ComponentEvidence;
import com.repocare.backend.healthsummary.evidence.GlucoseEvidenceSelector;
import com.repocare.backend.healthsummary.evidence.HealthSummaryEvidence;
import com.repocare.backend.healthsummary.evidence.ScoreBand;
import com.repocare.backend.healthsummary.evidence.ScoreBands;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.Component;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.Reason;
import com.repocare.backend.healthsummary.score.ScoreBasisItem.SourceType;
import java.util.List;

/**
 * Heart Health Score V1 (REPOCARE_HS_V1) from Profile facts and selected report evidence.
 * Points come only from {@link ScoreBands}.
 */
public final class HeartHealthScoreCalculator {

    static final int MIN_ELIGIBLE_AGE = 20;
    private static final double MIN_HEIGHT_CM = 50.0;
    private static final double MAX_HEIGHT_CM = 250.0;
    private static final double MIN_WEIGHT_KG = 2.0;
    private static final double MAX_WEIGHT_KG = 400.0;

    private HeartHealthScoreCalculator() {
    }

    public static HeartHealthScore calculate(Integer age, Double heightCm, Double weightKg,
            HealthSummaryEvidence evidence) {
        if (age == null || age <= 0) {
            return allUnavailable(Reason.MISSING_PROFILE_DATA);
        }
        if (age < MIN_ELIGIBLE_AGE) {
            return allUnavailable(Reason.AGE_NOT_ELIGIBLE);
        }
        Double bmi = bmi(heightCm, weightKg);
        List<ScoreBasisItem> scoreBasis = List.of(
                bmiItem(bmi),
                reportItem(Component.LIPIDS, evidence.lipids(), ScoreBands.NON_HDL_C),
                reportItem(Component.GLUCOSE, evidence.glucose(), glucoseTable(evidence)));
        return new HeartHealthScore(healthScore(scoreBasis), scoreBasis, bmi);
    }

    /**
     * weightKg / (heightCm / 100)^2, unrounded; null when height or weight is missing or invalid. Values outside the
     * profile bounds (height 50-250 cm, weight 2-400 kg; shared/dto-specs/profile/UpdateProfileRequest.md) count as
     * invalid, so an implausible stored profile (e.g. height 1.75 entered in metres) is never scored.
     */
    static Double bmi(Double heightCm, Double weightKg) {
        if (!positiveFinite(heightCm) || !positiveFinite(weightKg)
                || heightCm < MIN_HEIGHT_CM || heightCm > MAX_HEIGHT_CM
                || weightKg < MIN_WEIGHT_KG || weightKg > MAX_WEIGHT_KG) {
            return null;
        }
        double heightMeters = heightCm / 100.0;
        double bmi = weightKg / (heightMeters * heightMeters);
        return Double.isFinite(bmi) ? bmi : null;
    }

    private static ScoreBasisItem bmiItem(Double bmi) {
        if (bmi == null) {
            return ScoreBasisItem.unavailable(Component.BMI, Reason.MISSING_PROFILE_DATA);
        }
        return ScoreBands.singleBand(ScoreBands.BMI, bmi, ValueComparator.EQ)
                .map(band -> ScoreBasisItem.used(Component.BMI, band.points(), SourceType.PROFILE, null, null))
                .orElseGet(() -> ScoreBasisItem.unavailable(Component.BMI, Reason.BMI_NOT_SCORED, SourceType.PROFILE,
                        null, null));
    }

    private static ScoreBasisItem reportItem(Component component, ComponentEvidence evidence, List<ScoreBand> table) {
        if (evidence instanceof ComponentEvidence.Selected selected) {
            ScoreBand band = ScoreBands.singleBand(table, selected.value(), selected.valueComparator())
                    .orElseThrow(() -> new IllegalStateException(
                            "Selected " + component + " evidence has no scorable band"));
            return ScoreBasisItem.used(component, band.points(), SourceType.MEDICAL_REPORT, selected.reportId(),
                    selected.effectiveDate());
        }
        ComponentEvidence.Unavailable unavailable = (ComponentEvidence.Unavailable) evidence;
        return switch (unavailable.reason()) {
            case NO_RECENT_RESULT -> ScoreBasisItem.unavailable(component, Reason.NO_RECENT_RESULT);
            case RESULT_NOT_SCORABLE -> ScoreBasisItem.unavailable(component, Reason.RESULT_NOT_SCORABLE,
                    SourceType.MEDICAL_REPORT, unavailable.blockingReportId(), unavailable.blockingEffectiveDate());
        };
    }

    /** The glucose table for the selected code; unused when glucose evidence is unavailable. */
    private static List<ScoreBand> glucoseTable(HealthSummaryEvidence evidence) {
        return evidence.glucose() instanceof ComponentEvidence.Selected selected
                ? GlucoseEvidenceSelector.table(selected.code(), evidence.knownDiabetes())
                : List.of();
    }

    /** round(mean of the 3 points) when all are USED, else null. The mean ends in .00, .33 or .67, never .5. */
    private static Integer healthScore(List<ScoreBasisItem> scoreBasis) {
        if (!scoreBasis.stream().allMatch(ScoreBasisItem::used)) {
            return null;
        }
        int sum = scoreBasis.stream().mapToInt(ScoreBasisItem::points).sum();
        return (int) Math.round(sum / (double) scoreBasis.size());
    }

    private static HeartHealthScore allUnavailable(Reason reason) {
        return new HeartHealthScore(null, List.of(
                ScoreBasisItem.unavailable(Component.BMI, reason),
                ScoreBasisItem.unavailable(Component.LIPIDS, reason),
                ScoreBasisItem.unavailable(Component.GLUCOSE, reason)), null);
    }

    private static boolean positiveFinite(Double value) {
        return value != null && Double.isFinite(value) && value > 0;
    }
}
