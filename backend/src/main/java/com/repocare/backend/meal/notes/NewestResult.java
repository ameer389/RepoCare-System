package com.repocare.backend.meal.notes;

import java.time.LocalDate;

/**
 * The user's newest value for one table biomarker: its flag (possibly NORMAL or null), the report holding it, that
 * report's effective date, and whether the flag came from a standard range rather than the report's own range.
 */
public record NewestResult(String biomarker, String flag, String reportId, LocalDate reportDate, boolean standardRange) {
}
