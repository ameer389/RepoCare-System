package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Q7: first-person symptom questions (EN, MSA, Saudi dialect) versus general and data questions. */
class SymptomQuestionDetectorTests {
    private final SymptomQuestionDetector detector = new SymptomQuestionDetector();

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "عندي صداع من يومين وش ممكن يكون؟", "I feel dizzy when I stand up", "رجلي تنمل", "رِجْلِي تَنْمُل",
            "أشعر بتعب وإرهاق طوال اليوم", "احس بدوخة كل ما اقوم", "راسي يعورني من الصبح", "بطني يوجعني بعد الأكل",
            "I've had a headache for two days", "My back hurts when I sit for long", "I keep feeling tired",
            "صار لي اسبوع ما انام زين وعندي أرق", "I'm feeling nauseous after meals"})
    void firstPersonSymptomsAreDetected(String question) {
        assertThat(detector.detect(question)).isTrue();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "What causes dizziness?", "ما أسباب الصداع؟", "What is my sodium?", "هل الصوديوم عندي طبيعي؟",
            "Explain my latest report", "عندي سكر وش أكل؟", "What is diabetes?", "وش الطقس اليوم؟", "",
            "I have high cholesterol, what foods help?",
            // A named lab marker makes it a question about the user's results.
            "Is my hemoglobin weak?", "عندي ضعف في الهيموغلوبين؟", "my sodium is low, what does it mean?"})
    void generalDataAndNonHealthQuestionsAreNotSymptomQuestions(String question) {
        assertThat(detector.detect(question)).isFalse();
    }
}
