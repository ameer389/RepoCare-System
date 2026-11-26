package com.repocare.backend.meal;

import com.repocare.backend.ai.meal.FoodCategory;
import com.repocare.backend.meal.dto.MealAnalysisStatus;
import com.repocare.backend.meal.notes.StoredMealNote;
import java.time.Instant;
import java.util.List;

/**
 * A meal analysis as stored in {@code mealAnalyses} (internal; never returned as is). Notes are stored as keys with
 * their report reference, decided once at analysis time; the API renders their text per request language.
 */
record MealRecord(
        String mealId,
        String mealName,
        MealAnalysisStatus status,
        List<StoredFood> detectedFoods,
        Integer estimatedCalories,
        String nutritionSummary,
        List<StoredMealNote> notes,
        String notesVersion,
        NotesStatus notesStatus,
        Instant createdAt,
        Instant updatedAt
) {

    MealRecord {
        detectedFoods = detectedFoods == null ? List.of() : List.copyOf(detectedFoods);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    /** category is null only for meals analyzed before categories existed. */
    record StoredFood(String name, FoodCategory category) {
    }

    enum NotesStatus {
        /** Notes were decided from the table (possibly none). */
        EVALUATED,
        /** The analysis completed but the report read failed, so notes could not be decided. */
        UNAVAILABLE,
        /** FAILED analyses and meals stored before meal notes existed. */
        NOT_EVALUATED
    }
}
