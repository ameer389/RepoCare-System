package com.repocare.backend.ai.meal;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

public record MealAiResult(
        Status status,
        List<DetectedFood> detectedFoods,
        Integer estimatedCalories,
        String nutritionSummary,
        RiskLevel riskLevel) {

    public MealAiResult {
        Objects.requireNonNull(status, "status is required");
        Objects.requireNonNull(detectedFoods, "detectedFoods is required");
        Objects.requireNonNull(riskLevel, "riskLevel is required");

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
                    || estimatedCalories != null
                    || riskLevel != RiskLevel.UNKNOWN)) {
            throw new IllegalArgumentException(
                    "Failed results require empty foods, null calories and UNKNOWN risk");
        }
    }

    public record DetectedFood(String name, BigDecimal confidence) {

        public DetectedFood {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Food name is required");
            }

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

    public enum RiskLevel {
        LOW,
        MEDIUM,
        HIGH,
        UNKNOWN
    }
}