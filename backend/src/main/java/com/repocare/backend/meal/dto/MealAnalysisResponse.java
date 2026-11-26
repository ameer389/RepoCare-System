package com.repocare.backend.meal.dto;

import java.time.Instant;
import java.util.List;

/** API-owned response (shared/dto-specs/Meal-Analysis/MealAnalysisResponse.md); never the AI layer's types. */
public record MealAnalysisResponse(
        String mealId,
        String mealName,
        MealAnalysisStatus status,
        List<DetectedFoodResponse> detectedFoods,
        Integer estimatedCalories,
        String nutritionSummary,
        List<MealNoteResponse> mealNotes,
        MealRiskLevel riskLevel,
        Instant createdAt,
        Instant updatedAt
) {
}
