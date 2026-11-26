package com.repocare.backend.meal.notes;

import java.time.LocalDate;
import java.util.Objects;

/**
 * One meal note as stored on the meal document at analysis time: the table key and the report result it refers to.
 * No text is stored; the text is rendered from the key in the language of each request. {@code reportId} is an opaque
 * owned report id, kept for traceability and never returned through the API.
 */
public record StoredMealNote(String key, String biomarker, String flag, String reportId, LocalDate reportDate,
        boolean standardRange) {

    public StoredMealNote {
        Objects.requireNonNull(key, "key is required");
        Objects.requireNonNull(biomarker, "biomarker is required");
        Objects.requireNonNull(flag, "flag is required");
        Objects.requireNonNull(reportDate, "reportDate is required");
    }
}
