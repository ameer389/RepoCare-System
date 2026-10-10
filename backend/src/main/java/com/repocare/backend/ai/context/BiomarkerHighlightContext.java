package com.repocare.backend.ai.context;

import java.time.LocalDate;

public record BiomarkerHighlightContext(
        String code,
        String displayName,
        Double value,
        String valueComparator,
        String unit,
        String flag,
        String sourceReportId,
        LocalDate reportDate
) {
    /** Convenience for callers without a comparator; never infer EQ. */
    public BiomarkerHighlightContext(String code, String displayName, Double value, String unit,
            String flag, String sourceReportId, LocalDate reportDate) {
        this(code, displayName, value, null, unit, flag, sourceReportId, reportDate);
    }
}
