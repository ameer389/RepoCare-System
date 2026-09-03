package com.repocare.backend.report.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ValueComparator;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class BiomarkerFlagCalculatorTests {

    private final BiomarkerFlagCalculator calculator = new BiomarkerFlagCalculator();

    @Test
    void calculatesExactRangeFlagsIncludingBoundaries() {
        ReferenceRange range = reference("10", "20", ReferenceRule.RANGE);

        assertThat(flag("9.99", ValueComparator.EQ, range)).isEqualTo("LOW");
        assertThat(flag("10", ValueComparator.EQ, range)).isEqualTo("NORMAL");
        assertThat(flag("15", ValueComparator.EQ, range)).isEqualTo("NORMAL");
        assertThat(flag("20", ValueComparator.EQ, range)).isEqualTo("NORMAL");
        assertThat(flag("20.01", ValueComparator.EQ, range)).isEqualTo("HIGH");
    }

    @Test
    void respectsStrictAndInclusiveOneSidedReferences() {
        assertThat(flag("5", ValueComparator.EQ, reference(null, "5", ReferenceRule.LT))).isEqualTo("HIGH");
        assertThat(flag("5", ValueComparator.EQ, reference(null, "5", ReferenceRule.LTE))).isEqualTo("NORMAL");
        assertThat(flag("5", ValueComparator.EQ, reference("5", null, ReferenceRule.GT))).isEqualTo("LOW");
        assertThat(flag("5", ValueComparator.EQ, reference("5", null, ReferenceRule.GTE))).isEqualTo("NORMAL");
    }

    @Test
    void returnsNullForNoneReferenceOrMissingValue() {
        assertThat(calculator.calculate(new BiomarkerMeasurement(null, null, "mg/dL"), ReferenceRange.none())).isNull();
        assertThat(flag("5", ValueComparator.EQ, ReferenceRange.none())).isNull();
    }

    @Test
    void preservesComparatorMeaningAndReturnsNullWhenClassificationIsUncertain() {
        assertThat(flag("60", ValueComparator.GT, reference("60", null, ReferenceRule.GTE))).isEqualTo("NORMAL");
        assertThat(flag("90", ValueComparator.GTE, reference("60", null, ReferenceRule.GTE))).isEqualTo("NORMAL");
        assertThat(flag("60", ValueComparator.LT, reference("60", null, ReferenceRule.GTE))).isEqualTo("LOW");
        assertThat(flag("60", ValueComparator.LTE, reference("60", null, ReferenceRule.GTE))).isNull();
        assertThat(flag("60", ValueComparator.GT, reference("60", "120", ReferenceRule.RANGE))).isNull();
        assertThat(flag("5", ValueComparator.LT, reference(null, "10", ReferenceRule.LT))).isEqualTo("NORMAL");
        assertThat(flag("10", ValueComparator.GTE, reference(null, "10", ReferenceRule.LT))).isEqualTo("HIGH");
    }

    private String flag(String value, ValueComparator comparator, ReferenceRange referenceRange) {
        return calculator.calculate(new BiomarkerMeasurement(new BigDecimal(value), comparator, referenceRange.unit()), referenceRange);
    }

    private ReferenceRange reference(String min, String max, ReferenceRule rule) {
        return new ReferenceRange(decimal(min), decimal(max), rule, ReferenceSource.REPORT, "mg/dL", null, null, null);
    }

    private BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }
}
