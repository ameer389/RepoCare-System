package com.repocare.backend.meal.dto;

import java.time.LocalDate;

/** One meal note in the request language (shared/dto-specs/Meal-Analysis/MealNoteResponse.md). */
public record MealNoteResponse(String key, String kind, String text, String biomarker, LocalDate reportDate,
        String source) {
}
