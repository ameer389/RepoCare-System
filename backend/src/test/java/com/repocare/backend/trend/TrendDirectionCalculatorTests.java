package com.repocare.backend.trend;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class TrendDirectionCalculatorTests {

    private final TrendDirectionCalculator calculator = new TrendDirectionCalculator();

    @Test
    void returnsUnknownForFewerThanThreeValues() {
        assertThat(calculator.calculate(List.of(1.0, 2.0))).isEqualTo(TrendDirection.UNKNOWN);
    }

    @Test
    void classifiesIncreasingDecreasingStableAndFluctuatingSeries() {
        assertThat(calculator.calculate(List.of(100.0, 106.0, 112.0))).isEqualTo(TrendDirection.INCREASING);
        assertThat(calculator.calculate(List.of(112.0, 106.0, 100.0))).isEqualTo(TrendDirection.DECREASING);
        assertThat(calculator.calculate(List.of(100.0, 105.0, 100.0))).isEqualTo(TrendDirection.STABLE);
        assertThat(calculator.calculate(List.of(100.0, 110.0, 100.0))).isEqualTo(TrendDirection.FLUCTUATING);
    }

    @Test
    void zeroValuedSeriesIsSafeAndUsesTinyEpsilonFloor() {
        assertThat(calculator.calculate(List.of(0.0, 0.0, 0.0))).isEqualTo(TrendDirection.STABLE);
        assertThat(calculator.calculate(List.of(0.0, 0.00000001, 0.00000002)))
                .isEqualTo(TrendDirection.INCREASING);
    }

    @Test
    void toleranceBoundaryIsFlatBecauseMovementMustExceedTolerance() {
        assertThat(calculator.calculate(List.of(100.0, 105.0, 110.0))).isEqualTo(TrendDirection.STABLE);
    }

    @Test
    void suppliedEflmInformedDirectionalNoiseToleranceCanKeepGenericMovementFlat() {
        List<Double> values = List.of(100.0, 110.0, 120.0);

        assertThat(calculator.calculate(values)).isEqualTo(TrendDirection.INCREASING);
        assertThat(calculator.calculate(values, 12.6d)).isEqualTo(TrendDirection.STABLE);
    }

    @Test
    void movementBeyondSuppliedToleranceStillBecomesDirectional() {
        assertThat(calculator.calculate(List.of(100.0, 120.0, 140.0), 12.6d))
                .isEqualTo(TrendDirection.INCREASING);
    }

    @Test
    void exactSuppliedToleranceBoundaryRemainsFlat() {
        assertThat(calculator.calculate(List.of(437.0, 500.0, 563.0), 12.6d))
                .isEqualTo(TrendDirection.STABLE);
    }
}
