package com.repocare.backend.trend;

import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class TrendDirectionCalculator {

    private static final double GENERIC_TOLERANCE_PERCENT = 5.0d;
    private static final double EPSILON = 1.0e-9d;

    TrendDirection calculate(List<Double> values) {
        return calculate(values, GENERIC_TOLERANCE_PERCENT);
    }

    TrendDirection calculate(List<Double> values, double tolerancePercent) {
        if (values == null || values.size() < 3 || values.stream().anyMatch(this::isInvalid)) {
            return TrendDirection.UNKNOWN;
        }

        List<Double> absoluteValues = values.stream()
                .map(Math::abs)
                .sorted()
                .toList();
        double seriesLevel = median(absoluteValues);
        double tolerance = Math.max(seriesLevel * tolerancePercent / 100.0d, EPSILON);

        boolean hasUp = false;
        boolean hasDown = false;
        for (int index = 1; index < values.size(); index++) {
            double delta = values.get(index) - values.get(index - 1);
            if (!Double.isFinite(delta)) {
                return TrendDirection.UNKNOWN;
            }
            if (delta > tolerance) {
                hasUp = true;
            } else if (delta < -tolerance) {
                hasDown = true;
            }
        }

        if (hasUp && hasDown) {
            return TrendDirection.FLUCTUATING;
        }
        if (hasUp) {
            return TrendDirection.INCREASING;
        }
        if (hasDown) {
            return TrendDirection.DECREASING;
        }
        return TrendDirection.STABLE;
    }

    private boolean isInvalid(Double value) {
        return value == null || !Double.isFinite(value);
    }

    private double median(List<Double> sortedValues) {
        int middle = sortedValues.size() / 2;
        if (sortedValues.size() % 2 == 1) {
            return sortedValues.get(middle);
        }
        return sortedValues.get(middle - 1) / 2.0d + sortedValues.get(middle) / 2.0d;
    }
}

enum TrendDirection {
    INCREASING,
    DECREASING,
    STABLE,
    FLUCTUATING,
    UNKNOWN
}
