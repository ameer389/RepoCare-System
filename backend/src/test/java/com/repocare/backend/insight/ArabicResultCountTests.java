package com.repocare.backend.insight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ArabicResultCountTests {

    @ParameterizedTest
    @CsvSource({
            "1, نتيجة واحدة",
            "2, نتيجتان",
            "3, 3 نتائج",
            "10, 10 نتائج",
            "11, 11 نتيجة",
            "61, 61 نتيجة"
    })
    void formatsCountsWithArabicNumberAgreement(int count, String expected) {
        assertThat(ArabicResultCount.format(count)).isEqualTo(expected);
    }

    @Test
    void rejectsCountsBelowOne() {
        assertThatThrownBy(() -> ArabicResultCount.format(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
