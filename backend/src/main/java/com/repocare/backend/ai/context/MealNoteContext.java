package com.repocare.backend.ai.context;

import java.time.LocalDate;

/**
 * A stored meal note reference for chat: the approved table key and the report result it refers to (biomarker code,
 * flag, report date, range wording). Never a value, never note text written by an AI; chat renders the approved table
 * wording from the key.
 */
public record MealNoteContext(String key, String biomarker, String flag, LocalDate reportDate, boolean standardRange) {
}
