package com.repocare.backend.report.structured;

import com.repocare.backend.firebase.document.ValueComparator;
import java.math.BigDecimal;

record ParsedNumericValue(
        BigDecimal value,
        ValueComparator comparator
) {
}
