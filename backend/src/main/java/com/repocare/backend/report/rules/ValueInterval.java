package com.repocare.backend.report.rules;

import com.repocare.backend.firebase.document.ValueComparator;
import java.math.BigDecimal;

record ValueInterval(
        BigDecimal lower,
        boolean lowerInclusive,
        BigDecimal upper,
        boolean upperInclusive
) {
    static ValueInterval from(BigDecimal value, ValueComparator comparator) {
        return switch (comparator) {
            case EQ -> new ValueInterval(value, true, value, true);
            case LT -> new ValueInterval(null, false, value, false);
            case LTE -> new ValueInterval(null, false, value, true);
            case GT -> new ValueInterval(value, false, null, false);
            case GTE -> new ValueInterval(value, true, null, false);
        };
    }

    boolean allLessThan(BigDecimal threshold) {
        return upper != null
                && (upper.compareTo(threshold) < 0 || (upper.compareTo(threshold) == 0 && !upperInclusive));
    }

    boolean allLessThanOrEqualTo(BigDecimal threshold) {
        return upper != null && upper.compareTo(threshold) <= 0;
    }

    boolean allGreaterThan(BigDecimal threshold) {
        return lower != null
                && (lower.compareTo(threshold) > 0 || (lower.compareTo(threshold) == 0 && !lowerInclusive));
    }

    boolean allGreaterThanOrEqualTo(BigDecimal threshold) {
        return lower != null && lower.compareTo(threshold) >= 0;
    }
}
