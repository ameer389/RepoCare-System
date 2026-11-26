package com.repocare.backend.ai.meal;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * What the vision model returns, after strict parsing. Internal to the AI layer: the public API uses its own DTOs
 * ({@code meal.dto}), and meal notes and {@code riskLevel} are decided by the backend, never by the model.
 */
public record MealAiResult(
        Status status,
        List<DetectedFood> detectedFoods,
        Integer estimatedCalories,
        String nutritionSummary) {

    public MealAiResult {
        Objects.requireNonNull(status, "status is required");
        Objects.requireNonNull(detectedFoods, "detectedFoods is required");

        detectedFoods = List.copyOf(detectedFoods);

        if (nutritionSummary == null || nutritionSummary.isBlank()) {
            throw new IllegalArgumentException("nutritionSummary is required");
        }

        if (estimatedCalories != null && estimatedCalories < 0) {
            throw new IllegalArgumentException(
                    "estimatedCalories must not be negative");
        }

        if (status == Status.FAILED
                && (!detectedFoods.isEmpty()
                    || estimatedCalories != null)) {
            throw new IllegalArgumentException(
                    "Failed results require empty foods and null calories");
        }
    }

    public record DetectedFood(String name, FoodCategory category, BigDecimal confidence) {

        public DetectedFood {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Food name is required");
            }

            Objects.requireNonNull(category, "category is required");

            if (confidence != null
                    && (confidence.compareTo(BigDecimal.ZERO) < 0
                        || confidence.compareTo(BigDecimal.ONE) > 0)) {
                throw new IllegalArgumentException(
                        "Confidence must be between 0 and 1");
            }
        }
    }

    public enum Status {
        COMPLETED,
        FAILED
    }
}
