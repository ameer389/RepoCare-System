package com.repocare.backend.meal.dto;

/**
 * Whether a meal has meal notes; not a health risk. UI label for ATTENTION: "انتباه" / "Attention", never "خطر"/"Risk"
 * (shared/api-contracts/meal-analysis.md, Risk Level Values).
 */
public enum MealRiskLevel {
    /** COMPLETED with at least one meal note. */
    ATTENTION,
    /** COMPLETED without meal notes (including meals analyzed before meal notes existed). */
    NO_NOTES,
    /** FAILED, or the notes could not be evaluated at analysis time. */
    UNKNOWN
}
