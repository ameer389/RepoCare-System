package com.repocare.backend.insight;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class InsightLanguageTests {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "en", "en-US", "fr", "*", "en;q=0.9, ar;q=0.8", "ar;q=0, en", ";;;", "ar;q=abc"})
    void defaultsToEnglish(String header) {
        assertThat(InsightLanguage.fromAcceptLanguage(header)).isEqualTo(InsightLanguage.ENGLISH);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ar", "AR", "ar-SA", "ar-sa", "ar;q=0.8, en;q=0.5", "en;q=0.5, ar-SA", "fr;q=0.1, ar;q=0.9"})
    void choosesArabicWhenTheHighestPriorityEntryIsArabic(String header) {
        assertThat(InsightLanguage.fromAcceptLanguage(header)).isEqualTo(InsightLanguage.ARABIC);
    }

    @ParameterizedTest
    @CsvSource({"ENGLISH,en", "ARABIC,ar"})
    void exposesTheResponseLanguageCode(InsightLanguage language, String code) {
        assertThat(language.code()).isEqualTo(code);
    }
}
