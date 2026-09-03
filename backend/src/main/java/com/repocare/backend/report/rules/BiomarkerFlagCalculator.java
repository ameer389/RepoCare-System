package com.repocare.backend.report.rules;

import com.repocare.backend.firebase.document.ReferenceRule;
import java.math.BigDecimal;

public final class BiomarkerFlagCalculator {

    public String calculate(BiomarkerMeasurement measurement, ReferenceRange referenceRange) {
        if (measurement == null || measurement.value() == null || measurement.comparator() == null || referenceRange == null) {
            return null;
        }
        if (referenceRange.rule() == ReferenceRule.NONE) {
            return null;
        }
        ValueInterval interval = ValueInterval.from(measurement.value(), measurement.comparator());
        return switch (referenceRange.rule()) {
            case RANGE -> rangeFlag(interval, referenceRange.minimum(), referenceRange.maximum());
            case LT -> ltFlag(interval, referenceRange.maximum(), false);
            case LTE -> ltFlag(interval, referenceRange.maximum(), true);
            case GT -> gtFlag(interval, referenceRange.minimum(), false);
            case GTE -> gtFlag(interval, referenceRange.minimum(), true);
            case NONE -> null;
        };
    }

    private String rangeFlag(ValueInterval interval, BigDecimal min, BigDecimal max) {
        if (min == null || max == null) {
            return null;
        }
        if (interval.allLessThan(min)) {
            return "LOW";
        }
        if (interval.allGreaterThan(max)) {
            return "HIGH";
        }
        if (interval.allGreaterThanOrEqualTo(min) && interval.allLessThanOrEqualTo(max)) {
            return "NORMAL";
        }
        return null;
    }

    private String ltFlag(ValueInterval interval, BigDecimal max, boolean inclusive) {
        if (max == null) {
            return null;
        }
        if (inclusive ? interval.allLessThanOrEqualTo(max) : interval.allLessThan(max)) {
            return "NORMAL";
        }
        if (inclusive ? interval.allGreaterThan(max) : interval.allGreaterThanOrEqualTo(max)) {
            return "HIGH";
        }
        return null;
    }

    private String gtFlag(ValueInterval interval, BigDecimal min, boolean inclusive) {
        if (min == null) {
            return null;
        }
        if (inclusive ? interval.allGreaterThanOrEqualTo(min) : interval.allGreaterThan(min)) {
            return "NORMAL";
        }
        if (inclusive ? interval.allLessThan(min) : interval.allLessThanOrEqualTo(min)) {
            return "LOW";
        }
        return null;
    }

}
