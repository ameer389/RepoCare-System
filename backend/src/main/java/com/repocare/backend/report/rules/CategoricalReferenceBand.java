package com.repocare.backend.report.rules;

import java.math.BigDecimal;
import java.util.Set;

public record CategoricalReferenceBand(
        BigDecimal lowerBoundary,
        boolean lowerInclusive,
        BigDecimal upperBoundary,
        boolean upperInclusive,
        String publicFlag,
        InterpretationCategory interpretationCategory,
        String trustedSourceId,
        String trustedSourceVersion
) {
    private static final Set<String> PUBLIC_FLAGS = Set.of("LOW", "NORMAL", "HIGH");

    public CategoricalReferenceBand {
        if (lowerBoundary == null && lowerInclusive) {
            throw new IllegalArgumentException("Unbounded lower boundary cannot be inclusive.");
        }
        if (upperBoundary == null && upperInclusive) {
            throw new IllegalArgumentException("Unbounded upper boundary cannot be inclusive.");
        }
        if (lowerBoundary != null && upperBoundary != null && lowerBoundary.compareTo(upperBoundary) >= 0) {
            throw new IllegalArgumentException("Categorical band lower boundary must be less than upper boundary.");
        }
        if (publicFlag != null && !PUBLIC_FLAGS.contains(publicFlag)) {
            throw new IllegalArgumentException("Unsupported public flag.");
        }
        if (interpretationCategory == null) {
            throw new IllegalArgumentException("Interpretation category is required.");
        }
    }

    boolean contains(BigDecimal value) {
        if (value == null) {
            return false;
        }
        if (lowerBoundary != null) {
            int lowerComparison = value.compareTo(lowerBoundary);
            if (lowerComparison < 0 || (lowerComparison == 0 && !lowerInclusive)) {
                return false;
            }
        }
        if (upperBoundary != null) {
            int upperComparison = value.compareTo(upperBoundary);
            if (upperComparison > 0 || (upperComparison == 0 && !upperInclusive)) {
                return false;
            }
        }
        return true;
    }

    boolean containsAll(ValueInterval interval) {
        return containsLower(interval) && containsUpper(interval);
    }

    private boolean containsLower(ValueInterval interval) {
        if (lowerBoundary == null) {
            return true;
        }
        return lowerInclusive
                ? interval.allGreaterThanOrEqualTo(lowerBoundary)
                : interval.allGreaterThan(lowerBoundary);
    }

    private boolean containsUpper(ValueInterval interval) {
        if (upperBoundary == null) {
            return true;
        }
        return upperInclusive
                ? interval.allLessThanOrEqualTo(upperBoundary)
                : interval.allLessThan(upperBoundary);
    }
}
