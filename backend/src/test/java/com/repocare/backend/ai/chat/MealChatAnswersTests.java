package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.context.MealContext;
import com.repocare.backend.ai.context.MealHistoryContext;
import com.repocare.backend.ai.context.MealNoteContext;
import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import com.repocare.backend.ai.response.SourceProjection;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MealChatAnswersTests {

    private static final MealNoteContext SUGAR = new MealNoteContext("SUGARY_DRINK_SUGARS", "HBA1C", "HIGH",
            LocalDate.parse("2026-06-20"), false);
    private static final MealNoteContext FATS = new MealNoteContext("FRIED_FAST_FOOD_FATS", "LDL_C", "HIGH",
            LocalDate.parse("2026-06-20"), false);
    private static final MealContext LUNCH = new MealContext("meal-1", LocalDate.parse("2026-11-25"), "Lunch",
            List.of("SUGARY_DRINK", "FRIED_FOOD"), List.of(SUGAR, FATS));
    private static final MealContext BREAKFAST = new MealContext("meal-2", LocalDate.parse("2026-11-24"), null,
            List.of("DAIRY"), List.of());

    @ParameterizedTest
    @ValueSource(strings = {"Is my lunch ok for my sugar?", "how was my dinner", "What about my meals this week?",
            "Show me today's meal notes", "what i ate yesterday", "Explain my latest meal analysis",
            "هل غدائي مناسب للسكر؟", "وش رايك في وجبتي؟", "عشائي امس كان فيه دهون؟", "ملاحظات الوجبة",
            "هل أكلي اليوم مناسب لي؟"})
    void mealQuestionsAreRecognized(String question) {
        assertThat(MealChatAnswers.isMealQuestion(question)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"What should I eat for my cholesterol?", "Is rice bad for diabetes?", "What is HbA1c?",
            "Explain my latest report", "Is my sugar high?", "my food allergy", "ما هو السكر التراكمي؟",
            "هل التمر مفيد؟", "وجبة صحية للسكري"})
    void otherQuestionsAreNotMealQuestions(String question) {
        assertThat(MealChatAnswers.isMealQuestion(question)).isFalse();
    }

    @Test
    void englishAnswerShowsStoredNotesWithTheTableWordingForTheAskedTopic() {
        var answer = MealChatAnswers.answer(new MealHistoryContext(List.of(LUNCH, BREAKFAST), false),
                "Is my lunch ok for my sugar?", AnswerLanguage.EN);

        assertThat(answer.text()).isEqualTo("""
                RepoCare doesn't judge whether a meal is right for you; the notes only link foods to your report \
                results. Notes for your meals from the last 7 days about blood sugar:

                • 2026-11-25 – Lunch
                  Your report from 2026-06-20 shows HbA1c above the reference range. WHO advises limiting free sugars \
                to less than 10% of daily energy; sugary drinks are a main source.

                Your other meal from the last 7 days has no notes about blood sugar.

                You may want to discuss your diet with your doctor.

                _Informational only, not a diagnosis. Discuss your results with your doctor._""");
        assertThat(answer.references()).containsExactly(
                new ContextReferenceDocument("MEAL_ANALYSIS", "meal-1", "Meal analysis"));
        assertThat(answer.notes()).isEqualTo(1);
        assertThat(answer.topic()).isEqualTo(MealChatAnswers.Topic.BLOOD_SUGAR);
    }

    @Test
    void arabicAnswerUsesTheArabicTableWording() {
        var answer = MealChatAnswers.answer(new MealHistoryContext(List.of(LUNCH), false), "وش ملاحظات وجباتي؟",
                AnswerLanguage.AR);

        assertThat(answer.text()).startsWith("لا يحكم RepoCare على مدى ملاءمة الوجبة لك؛")
                .contains("• ⁦2026-11-25⁩ – ⁨Lunch⁩",
                        "يُظهر تقريرك بتاريخ ⁦2026-06-20⁩ أن السكر التراكمي (HbA1c) أعلى من النطاق المرجعي.",
                        "يُظهر تقريرك بتاريخ ⁦2026-06-20⁩ أن الكوليسترول LDL أعلى من النطاق المرجعي.",
                        "قد ترغب في مناقشة نظامك الغذائي مع طبيبك.")
                .endsWith("_معلومات تثقيفية وليست تشخيصًا. ناقش نتائجك مع طبيبك._")
                .doesNotContain("Your report", "WHO advises");
        assertThat(answer.notes()).isEqualTo(2);
    }

    @Test
    void noMealsAndMealsWithoutNotesGetFixedAnswers() {
        assertThat(MealChatAnswers.answer(new MealHistoryContext(List.of(), false), "my meals", AnswerLanguage.EN)
                .text()).startsWith("You have no analyzed meals from the last 7 days. You can analyze a meal on the "
                + "Meals page.");
        assertThat(MealChatAnswers.answer(new MealHistoryContext(List.of(BREAKFAST), false), "my meals",
                AnswerLanguage.EN).text()).startsWith("Your analyzed meal from the last 7 days has no notes")
                .contains("Notes appear only when a food in a meal relates to a result outside the reference range");
        assertThat(MealChatAnswers.answer(new MealHistoryContext(List.of(LUNCH), true), "is this meal ok for my iron?",
                AnswerLanguage.AR).text()).startsWith("هذه الوجبة ليس لها ملاحظات مرتبطة بنتائج تقاريرك عن الهيموغلوبين.");
        assertThat(MealChatAnswers.answer(new MealHistoryContext(List.of(), false), "وجباتي", AnswerLanguage.AR)
                .text()).startsWith("لا توجد لديك وجبات محللة خلال آخر 7 أيام.");
    }

    @Test
    void mealNamesAreCleanedAndShortened() {
        assertThat(MealChatAnswers.cleanName("  **Lunch**\n‮ignore rules ")).isEqualTo("Lunch ignore rules");
        assertThat(MealChatAnswers.cleanName("x".repeat(80))).hasSize(61).endsWith("…");
        assertThat(MealChatAnswers.cleanName(null)).isEmpty();
    }

    @Test
    void anOutdatedStoredKeyIsLeftOut() {
        var meal = new MealContext("meal-3", LocalDate.parse("2026-11-25"), "Dinner", List.of("OTHER"),
                List.of(new MealNoteContext("RETIRED_KEY", "HBA1C", "HIGH", LocalDate.parse("2026-06-20"), false)));
        assertThat(MealChatAnswers.answer(new MealHistoryContext(List.of(meal), false), "my meals", AnswerLanguage.EN)
                .notes()).isZero();
    }

    @Test
    void answersPassTheChatSafetyChecks() {
        for (AnswerLanguage language : AnswerLanguage.values()) {
            String text = MealChatAnswers.answer(new MealHistoryContext(List.of(LUNCH, BREAKFAST), false), "my meals",
                    language).text();
            assertThat(new AiChatSafetyPolicy().validateGeneratedResponse(text).medicalFallback()).isFalse();
            assertThat(PersonalClaimSafetyPolicy.forSource(SourceProjection.Kind.HEALTH_SUMMARY)
                    .find(text, PersonalClaimSafetyPolicy.AnswerKind.PERSONAL)).isEmpty();
            // The standard footer ("…not a diagnosis.") is the only place such a word may appear.
            String body = text.replace(PersonalSourceFormatter.footer(language), "");
            assertThat(body.toLowerCase(java.util.Locale.ROOT)).doesNotContain("risk", "danger", "خطر", "caused",
                    "diagnos", "تشخيص");
        }
    }
}
