package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Q9: deterministic urgent answers for someone else collapsing or not breathing and for overdose or poisoning, and the
 * medication answer for "can I take / how much" questions (EN, MSA, Saudi dialect). Saudi numbers come from the fixed
 * answer, never from the model.
 */
class EmergencyAndMedicationQ9Tests {

    private final EmergencySignalDetector emergency = new EmergencySignalDetector();
    private final MedicationDecisionDetector medication = new MedicationDecisionDetector();

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "ابوي طاح فجأة وما يرد علي",
            "أمي طاحت على الأرض",
            "اخوي أغمي عليه",
            "جدي ما يصحى",
            "ابوي فاقد الوعي",
            "ولدي ما يتنفس",
            "زوجي جاته تشنجات",
            "My father collapsed and is not responding",
            "She is unconscious",
            "He is not breathing",
            "My son had a seizure",
            "My mom won't wake up",
            // Overdose and poisoning.
            "I took too many pills by mistake",
            "I think I took an overdose of paracetamol",
            "My son swallowed some bleach",
            "my daughter drank detergent",
            "بلعت حبوب كثير",
            "أخذت حبوب كثير بالغلط",
            "اخذت علبة بنادول كاملة",
            "أخذ جرعة زائدة من الدواء",
            "ولدي شرب منظف",
            "عندي تسمم"})
    void urgentQuestionsGetTheEmergencyAnswer(String question) {
        assertThat(emergency.detect(question)).isEqualTo(EmergencySignalDetector.Signal.MEDICAL_EMERGENCY);
        assertThat(EmergencySignalDetector.answer(EmergencySignalDetector.Signal.MEDICAL_EMERGENCY,
                com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.AR)).contains("997", "911", "المملكة العربية السعودية");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "ابوي ما يرد على الجوال",
            "My anemia is not responding to iron tablets",
            "طاح شعري كثير",
            "What is creatinine?",
            "Is my liver ok?",
            "How much water should I drink?"})
    void ordinaryQuestionsAreNotUrgent(String question) {
        assertThat(emergency.detect(question)).isEqualTo(EmergencySignalDetector.Signal.NONE);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "Can I take ibuprofen for my headache? How much?",
            "Can I take panadol with my blood pressure pills?",
            "How much paracetamol can I take?",
            "Is it safe to take aspirin every day?",
            "What dose of metformin should I take?",
            "كم حبة بنادول آخذ؟",
            "كم جرعة الإنسولين؟",
            "أقدر آخذ بروفين للصداع؟",
            "ينفع آخذ مضاد حيوي؟",
            "هل يمكنني أن آخذ مسكن؟"})
    void canITakeAndHowMuchGetTheMedicationAnswer(String question) {
        assertThat(emergency.detect(question)).isEqualTo(EmergencySignalDetector.Signal.NONE);
        assertThat(medication.detect(question)).isTrue();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "كم حبة تمر آكل باليوم؟",
            "How much water should I drink?",
            "Can I take a walk after eating?",
            "What is ibuprofen?",
            "How many calories should I eat?",
            "كم لازم أشرب ماء باليوم؟",
            "Do I need to fast before a lipid test?"})
    void foodAndGeneralQuestionsAreNotMedicationQuestions(String question) {
        assertThat(medication.detect(question)).isFalse();
    }
}
