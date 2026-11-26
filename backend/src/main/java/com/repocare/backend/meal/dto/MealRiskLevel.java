package com.repocare.backend.meal.dto;

/**
 * Whether a meal has a LIMIT meal note; not a health risk. UI label for ATTENTION: "انتباه" / "Attention", never "خطر"/"Risk"
 * (shared/api-contracts/meal-analysis.md, Risk Level Values).
 */
public enum MealRiskLevel {
    /** COMPLETED with at least one LIMIT meal note. */
    ATTENTION,
    /** COMPLETED without a LIMIT note (POSITIVE notes may still be shown), including meals from before meal notes. */
    NO_ATTENTION,
    /** FAILED, or the notes could not be evaluated at analysis time. */
    UNKNOWN
}
