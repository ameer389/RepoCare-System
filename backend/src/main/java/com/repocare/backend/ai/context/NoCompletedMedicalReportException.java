package com.repocare.backend.ai.context;

import com.repocare.backend.common.exception.ResourceNotFoundException;

/**
 * The user owns no COMPLETED medical report, so no "latest report" exists. Still a not-found for non-chat callers;
 * AI Chat answers it with a localized sentence instead. A missing or foreign attached report is a plain
 * {@link ResourceNotFoundException} and keeps failing as not found.
 */
public final class NoCompletedMedicalReportException extends ResourceNotFoundException {
    public NoCompletedMedicalReportException() {
        super("Medical report not found.");
    }
}
