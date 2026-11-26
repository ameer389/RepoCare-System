package com.repocare.backend.meal.dto;

import java.math.BigDecimal;

/** category: a FoodCategory name, or null for meals analyzed before categories existed. confidence: always null. */
public record DetectedFoodResponse(String name, String category, BigDecimal confidence) {
}
