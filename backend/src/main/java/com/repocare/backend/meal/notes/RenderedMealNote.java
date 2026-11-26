package com.repocare.backend.meal.notes;

import java.time.LocalDate;

/** A stored note rendered in one language: the approved text and the localized source name. */
public record RenderedMealNote(String key, String text, String biomarker, LocalDate reportDate, String source) {
}
