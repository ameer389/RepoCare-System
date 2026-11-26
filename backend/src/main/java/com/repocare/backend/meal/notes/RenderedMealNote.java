package com.repocare.backend.meal.notes;

import java.time.LocalDate;

/** A stored note rendered in one language: its kind, the approved text and the localized source name. */
public record RenderedMealNote(String key, MealNotesTable.Kind kind, String text, String biomarker, LocalDate reportDate,
        String source) {
}
