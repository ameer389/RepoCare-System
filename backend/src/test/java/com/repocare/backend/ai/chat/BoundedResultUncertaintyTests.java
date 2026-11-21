package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.Measurement;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;

class BoundedResultUncertaintyTests {
    @ParameterizedTest
    @CsvSource({
        "LT,120,LT,,100,true", "LT,90,LT,,100,false", "GT,120,LT,,100,false",
        "LTE,100,LT,,100,true", "LT,100,LTE,,100,false", "GT,60,GTE,60,,false",
        "GT,60,RANGE,60,120,true", "GTE,60,GT,60,,true", "LTE,60,GT,60,,false",
        "LT,60,GTE,60,,false", "LTE,60,GTE,60,,true", "GTE,120,RANGE,60,120,true",
        "GT,120,RANGE,60,120,false", "LT,60,RANGE,60,120,false", "LTE,60,RANGE,60,120,true",
        "EQ,100,LT,,100,false", "LT,120,NONE,,,false", "LT,120,LT,,,false",
        "LT,120,RANGE,120,60,false", "LT,120,RANGE,60,60,false", "LT,120,LT,50,100,false",
        "LT,,LT,,100,false"
    })
    void eligibilityUsesValidReferenceAndExactEndpointSemantics(String comparator, Double value, String rule,
            Double min, Double max, boolean expected) {
        var m = row("HDL_C", value, comparator, rule, min, max, null, value == null ? "MISSING_VALUE" : "AVAILABLE");
        assertThat(BoundedResultUncertainty.applies(m)).isEqualTo(expected);
        assertThat(m.storedFlag()).isNull();
    }

    @Test
    void unavailableAndStoredFlagsNeverAcquireAnUncertaintyNotice() {
        for (String flag : new String[]{"HIGH", "LOW", "NORMAL"})
            assertThat(BoundedResultUncertainty.applies(row("HDL_C", 120.0, "LT", "LT", null, 100.0, flag, "AVAILABLE"))).isFalse();
        assertThat(BoundedResultUncertainty.applies(row("HDL_C", 120.0, "LT", "LT", null, 100.0, null, "MISSING_VALUE"))).isFalse();
        assertThat(BoundedResultUncertainty.applies(row("HDL_C", Double.NaN, "LT", "LT", null, 100.0, null, "AVAILABLE"))).isFalse();
        assertThat(BoundedResultUncertainty.applies(row("HDL_C", 120.0, "LT", "LT", null, Double.POSITIVE_INFINITY, null, "AVAILABLE"))).isFalse();
    }

    @Test
    void sameReadOnlyRuleAppliesAcrossTheWholeCatalog() {
        var definitions = new BiomarkerCatalog().all();
        assertThat(definitions).hasSize(61);
        for (var d : definitions) {
            var m = row(d.code(), 120.0, "LT", "LT", null, 100.0, null, "AVAILABLE");
            assertThat(BoundedResultUncertainty.applies(m)).as(d.code()).isTrue();
        }
    }

    private Measurement row(String code, Double value, String comparator, String rule, Double min, Double max, String flag, String availability) {
        return new Measurement("R1", code, code, "LIPID_PROFILE", value, comparator, "mg/dL", rule, min, max, flag, null, availability);
    }
}
