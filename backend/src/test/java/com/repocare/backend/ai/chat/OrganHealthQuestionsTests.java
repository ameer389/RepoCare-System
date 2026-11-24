package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Q9: organ-health and condition-type questions about the user, detected deterministically (EN, MSA, dialect). */
class OrganHealthQuestionsTests {

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "هل كبدي سليم؟|LFT",
            "كبدي سليم؟|LFT",
            "كبدي زين؟|LFT",
            "طيب كبدي؟|LFT",
            "وظائف الكبد عندي طبيعية؟|LFT",
            "liver ok?|LFT",
            "Is my liver ok?|LFT",
            "How is my liver doing?|LFT",
            "هل كليتي سليمة؟|KFT",
            "كلاويي زينة؟|KFT",
            "Are my kidneys healthy?|KFT",
            "Is my kidney function normal?|KFT",
            "kidneys ok?|KFT"})
    void organQuestionsNameTheirPanel(String question, String panel) {
        assertThat(OrganHealthQuestions.organPanel(question)).contains(panel);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "Is my ALT ok?",
            "هل الكرياتينين عندي طبيعي؟",
            "What does the liver do?",
            "ما هي وظيفة الكبد؟",
            "هل الأكل الدهني يضر كبدي؟",
            "Explain my latest liver function report",
            "How can I keep my kidneys healthy?",
            "كيف أحافظ على كبدي سليم؟",
            "How can I keep my kidneys healthy as I get older and avoid problems later in life?"})
    void otherQuestionsAreNotOrganQuestions(String question) {
        assertThat(OrganHealthQuestions.organPanel(question)).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "وش نوع فقر الدم اللي عندي؟",
            "هل عندي فقر دم؟",
            "هل أنا مصاب بالأنيميا؟",
            "Do I have anemia?",
            "Am I anemic?",
            "What type of anemia do I have?"})
    void conditionTypeQuestionsAreDetected(String question) {
        assertThat(OrganHealthQuestions.conditionTypeQuestion(question)).isTrue();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"ما هو فقر الدم؟", "What causes anemia?", "What is anemia?", "Is my hemoglobin low?"})
    void generalAnemiaQuestionsAreNotConditionTypeQuestions(String question) {
        assertThat(OrganHealthQuestions.conditionTypeQuestion(question)).isFalse();
    }
}
