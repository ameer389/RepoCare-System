package com.repocare.backend.report.rules;

import com.repocare.backend.firebase.document.ValueComparator;
import java.math.BigDecimal;

public record BiomarkerMeasurement(
        BigDecimal value,
        ValueComparator comparator,
        String unit
) {
    public BiomarkerMeasurement {
        if (value == null && comparator != null) {
            throw new IllegalArgumentException("Comparator must be null when value is absent.");
        }
        if (value != null && comparator == null) {
            comparator = ValueComparator.EQ;
        }
    }
}
