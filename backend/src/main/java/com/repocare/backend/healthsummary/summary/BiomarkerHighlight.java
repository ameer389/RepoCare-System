package com.repocare.backend.healthsummary.summary;

import com.repocare.backend.firebase.document.ValueComparator;
import java.time.LocalDate;

/** One latest-report highlight, as in the public {@code BiomarkerHighlight}. The comparator is never flattened. */
public record BiomarkerHighlight(
        String code,
        String displayName,
        Double value,
        ValueComparator valueComparator,
        String unit,
        String flag,
        String sourceReportId,
        LocalDate reportDate
) {
}
