package com.repocare.backend.meal.dto;

import com.repocare.backend.ai.meal.MealAiResult;
import java.time.Instant;
import java.util.List;

public record MealAnalysisResponse(
        String mealId,
        String mealName,
        MealAiResult.Status status,
        List<MealAiResult.DetectedFood> detectedFoods,
        Integer estimatedCalories,
        String nutritionSummary,
        MealAiResult.RiskLevel riskLevel,
        Instant createdAt,
        Instant updatedAt
) {
}
