package com.repocare.backend.healthsummary.evidence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class KnownDiabetesTests {

    @ParameterizedTest
    @ValueSource(strings = {"Type 2 Diabetes", "diabetic", "سكري", "مرض السكر", "  TYPE 1 DIABETES  "})
    void diabetesTermsAreKnownDiabetes(String condition) {
        assertThat(KnownDiabetes.isKnown(List.of(condition))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Prediabetes", "pre-diabetes", "Diabetes insipidus", "مقدمات السكري", "ما قبل السكري", "", "   ",
            "Hypertension"})
    void exclusionsAndUnrelatedEntriesAreNotKnownDiabetes(String condition) {
        assertThat(KnownDiabetes.isKnown(List.of(condition))).isFalse();
    }

    @Test
    void nullListAndNullEntriesAreNotKnownDiabetes() {
        assertThat(KnownDiabetes.isKnown(null)).isFalse();
        assertThat(KnownDiabetes.isKnown(Arrays.asList((String) null))).isFalse();
    }

    @Test
    void anyMatchingEntryMakesDiabetesKnown() {
        assertThat(KnownDiabetes.isKnown(List.of("Prediabetes", "Hypertension", "Type 2 Diabetes"))).isTrue();
    }
}
