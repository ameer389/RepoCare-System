package com.repocare.backend.healthsummary.score;

import java.util.List;

/**
 * Heart Health Score result. {@code scoreBasis} is always BMI, LIPIDS, GLUCOSE and {@code healthScore} is non-null
 * if and only if all three are USED. {@code bmi} is the unrounded Profile BMI, set only when age >= 20 and height
 * and weight are valid (also when it is below the scored range), so Overall Status can reuse it.
 */
public record HeartHealthScore(Integer healthScore, List<ScoreBasisItem> scoreBasis, Double bmi) {

    private static final List<ScoreBasisItem.Component> ORDER = List.of(
            ScoreBasisItem.Component.BMI, ScoreBasisItem.Component.LIPIDS, ScoreBasisItem.Component.GLUCOSE);

    public HeartHealthScore {
        scoreBasis = List.copyOf(scoreBasis);
        if (!ORDER.equals(scoreBasis.stream().map(ScoreBasisItem::component).toList())) {
            throw new IllegalArgumentException("scoreBasis must be BMI, LIPIDS, GLUCOSE");
        }
        if ((healthScore != null) != scoreBasis.stream().allMatch(ScoreBasisItem::used)) {
            throw new IllegalArgumentException("healthScore must be non-null if and only if all components are USED");
        }
    }
}
