package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Q9: Saudi spelling variants of the main markers (arabic-biomarkers.tsv), with the article and a joined و. */
class ChatBiomarkerSpellingVariantsTests {

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "والهيموقلوبين؟|HGB",
            "الهيموقلوبين|HGB",
            "هيموقلوبين|HGB",
            "الهيموجلوبين|HGB",
            "الهموغلوبين|HGB",
            "كم الهيموقلوبين عندي؟|HGB",
            "الكولسترول|TOTAL_CHOLESTEROL",
            "الكوليسترول|TOTAL_CHOLESTEROL",
            "الكلسترول|TOTAL_CHOLESTEROL",
            "الكولسترول الضار|LDL_C",
            "الكولسترول النافع|HDL_C",
            "القلوكوز|GLUCOSE_UNSPECIFIED",
            "الجلوكوز|GLUCOSE_UNSPECIFIED",
            "الجلوكوز الصايم|GLUCOSE_FASTING",
            "الكرياتنين|CREATININE",
            "الكرياتينين|CREATININE",
            "الصوديوم|SODIUM",
            "صوديوم|SODIUM",
            "والصوديوم؟|SODIUM",
            "التراكمي|HBA1C",
            "الهيموقلوبين السكري|HBA1C",
            "الدهون الثلاثيه|TRIGLYCERIDES"})
    void spellingVariantsMatchTheirMarker(String text, String code) {
        var match = ChatBiomarkerLexicon.match(text);
        assertThat(match.ambiguous()).isFalse();
        assertThat(match.codes()).containsExactly(code);
    }
}
