package com.repocare.backend.ai.context;

import java.time.LocalDate;

/** One group of attention evidence from the Health Summary; never contains biomarker names or values. */
public record AttentionItemContext(
        String type,
        String panel,
        Integer count,
        String sourceReportId,
        LocalDate reportDate
) {
}
