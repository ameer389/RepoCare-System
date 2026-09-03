package com.repocare.backend.report.structured;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ValueComparator;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class StructuredReportValidatorTests {

    private final StructuredReportValidator validator = new StructuredReportValidator();

    @Test
    void rejectsUnknownCanonicalCodesAndComparatorValueMismatch() {
        assertThatThrownBy(() -> validator.validate(new StructuredReportResult(
                List.of(DetectedReportType.CBC),
                List.of(biomarker("NOT_LOCKED", BigDecimal.ONE, ValueComparator.EQ)),
                true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("code");

        assertThatThrownBy(() -> validator.validate(new StructuredReportResult(
                List.of(DetectedReportType.CBC),
                List.of(biomarker("HGB", BigDecimal.ONE, null)),
                true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("comparator");
    }

    private StructuredBiomarker biomarker(String code, BigDecimal value, ValueComparator comparator) {
        return new StructuredBiomarker(
                code,
                "Hemoglobin",
                DetectedReportType.CBC,
                value,
                comparator,
                "g/dL",
                null,
                null,
                ReferenceRule.NONE,
                ReferenceSource.NONE,
                null,
                null,
                null,
                1,
                value != null,
                false);
    }
}
