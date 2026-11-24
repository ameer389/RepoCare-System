package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Q7b: term questions, unknown terms, did-you-mean and the enum-token clean-up (EN and AR). */
class ChatTermQuestionsTests {
    private static final Set<String> CBC = Set.of("HGB", "MCV", "MCH", "MCHC", "RBC", "WBC", "PLT", "HCT");

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "طيب وش هو HGB|HGB", "وش هو ال HGB|HGB", "ما هو الهيموغلوبين؟|HGB", "ما معنى MCV؟|MCV", "وش يعني الصوديوم؟|SODIUM",
            "What is hemoglobin?|HGB", "what's LDL?|LDL_C", "What does MCH mean?|MCH", "ok what is the HDL test?|HDL_C"})
    void termQuestionsNameOneCode(String question, String code) {
        assertThat(ChatTermQuestions.definitionCode(question)).as(question).contains(code);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What is my hemoglobin?", "كم الهيموغلوبين عندي؟", "وش نتيجة الهيموغلوبين؟", "وش عن الصوديوم؟",
            "What is the normal range of LDL?", "What does my LDL mean?", "Is my hemoglobin low?", "and my sodium?",
            "What is LDL and HDL?", "Explain my report"})
    void personalValueAndRangeQuestionsAreNotTermQuestions(String question) {
        assertThat(ChatTermQuestions.definitionCode(question)).as(question).isEmpty();
    }

    @Test
    void unknownTermsAreCapitalizedDigitBearingOrTheOnlySubject() {
        assertThat(ChatTermQuestions.unknownTerms("ماذا عن ال MVC").terms()).containsExactly("mvc");
        assertThat(ChatTermQuestions.unknownTerms("ماذا عن الـMVC").terms()).containsExactly("mvc");
        assertThat(ChatTermQuestions.unknownTerms("cbc4").terms()).containsExactly("cbc4");
        assertThat(ChatTermQuestions.unknownTerms("cbc4").strong()).isTrue();
        assertThat(ChatTermQuestions.unknownTerms("what about ferritin?").terms()).containsExactly("ferritin");
        assertThat(ChatTermQuestions.unknownTerms("what about ferritin?").strong()).isFalse();
        // Known lexicon terms always win: no unknown term at all.
        assertThat(ChatTermQuestions.unknownTerms("what about LDL?").none()).isTrue();
        assertThat(ChatTermQuestions.unknownTerms("ماذا عن الهيموغلوبين").none()).isTrue();
        // A lower-case word inside an ordinary sentence is not a test name.
        assertThat(ChatTermQuestions.unknownTerms("Should I drink more water before the test?").none()).isTrue();
        assertThat(ChatTermQuestions.unknownTerms("List my alerts").none()).isTrue();
        assertThat(ChatTermQuestions.unknownTerms("Explain these insights").none()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"and", "the", "ok", "bro", "ههه", "ok bro", "and the?", "thanks", "lol", "هههههه", "طيب",
            "what about it?", "is it ok bro", "ماذا عن هذا"})
    void stoplistWordsAreNeverTestNames(String message) {
        assertThat(ChatTermQuestions.unknownTerms(message).none()).as(message).isTrue();
    }

    @Test
    void fuzzyMatchingSuggestsExactlyOneCodeOfTheReport() {
        // One candidate.
        assertThat(ChatTermQuestions.suggest("mvc", CBC)).get().extracting(ChatTermQuestions.Suggestion::code).isEqualTo("MCV");
        assertThat(ChatTermQuestions.suggest("hgm", CBC)).get().extracting(ChatTermQuestions.Suggestion::abbreviation).isEqualTo("HGB");
        // Two candidates: MCB is one edit from MCH and from MCV.
        assertThat(ChatTermQuestions.suggest("mcb", CBC)).isEmpty();
        // Zero candidates.
        assertThat(ChatTermQuestions.suggest("xyz", CBC)).isEmpty();
        // Only codes present in the report are compared: MVC is not MCV when the report has no MCV.
        assertThat(ChatTermQuestions.suggest("mvc", Set.of("HGB", "PLT"))).isEmpty();
        // Only 2–6 letter words.
        assertThat(ChatTermQuestions.suggest("hemoglobinx", CBC)).isEmpty();
        assertThat(ChatTermQuestions.suggest("cbc4", CBC)).isEmpty();
        assertThat(ChatTermQuestions.distance("mvc", "mcv")).isEqualTo(1);
        assertThat(ChatTermQuestions.distance("ldl", "hdl")).isEqualTo(1);
    }

    @Test
    void suggestionTextUsesTheReviewedDisplayNames() {
        var mcv = ChatTermQuestions.suggest("mvc", CBC).orElseThrow();
        assertThat(ChatTermQuestions.suggestionText(mcv, AnswerLanguage.AR)).isEqualTo("هل تقصد MCV (متوسط حجم كريات الدم الحمراء)؟");
        assertThat(ChatTermQuestions.suggestionText(mcv, AnswerLanguage.EN)).isEqualTo("Did you mean MCV (mean corpuscular volume)?");
        var hgb = ChatTermQuestions.suggest("hgm", CBC).orElseThrow();
        assertThat(ChatTermQuestions.suggestionText(hgb, AnswerLanguage.EN)).isEqualTo("Did you mean HGB (hemoglobin)?");
        assertThat(ChatTermQuestions.isSuggestion("هل تقصد MCV (متوسط حجم كريات الدم الحمراء)؟")).isTrue();
        assertThat(ChatTermQuestions.isSuggestion("Did you mean HGB (hemoglobin)?")).isTrue();
        assertThat(ChatTermQuestions.isSuggestion("Your hemoglobin is 12.1 g/dL.")).isFalse();
    }

    @Test
    void affirmativeRepliesAndTheAcceptedQuestion() {
        for (String yes : List.of("ايه", "إيه", "نعم", "اي", "أي", "yes", "Yeah", "yes please", "ايه اقصده", "اكيد"))
            assertThat(ChatTermQuestions.affirmative(yes)).as(yes).isTrue();
        for (String other : List.of("no", "لا", "ok", "what is MCH?", "ايه وش يعني", "MCH"))
            assertThat(ChatTermQuestions.affirmative(other)).as(other).isFalse();
        assertThat(ChatTermQuestions.acceptedQuestion("ماذا عن ال MVC", "MCV")).isEqualTo("ماذا عن ال MCV");
        assertThat(ChatTermQuestions.acceptedQuestion("what about HGM?", "HGB")).isEqualTo("what about hemoglobin?");
    }

    @Test
    void enumTokensBecomeTheLocalizedLabelWithoutTouchingBiomarkerNamesOrUnits() {
        assertThat(ClassificationLabels.localize("وهذا مسجل كـ LOW", AnswerLanguage.AR)).isEqualTo("وهذا مسجل على أنه منخفض");
        assertThat(ClassificationLabels.localize("وهذا مسجل كـ HIGH", AnswerLanguage.AR)).isEqualTo("وهذا مسجل على أنه مرتفع");
        assertThat(ClassificationLabels.localize("قيمة HDL وLDL وMCH هي NORMAL (mg/dL)", AnswerLanguage.AR))
                .isEqualTo("قيمة HDL وLDL وMCH هي ضمن المرجع (mg/dL)");
        assertThat(ClassificationLabels.localize("The INDETERMINATE result is part of FULL_REPORT_SUMMARY.", AnswerLanguage.EN))
                .isEqualTo("The cannot be classified from this result result is part of the report summary.");
        assertThat(ClassificationLabels.localize("HDL, LDL and MCH stay; LOWER, HIGH-sensitivity and HIGH_RISK stay; LOW goes.",
                AnswerLanguage.EN)).isEqualTo("HDL, LDL and MCH stay; LOWER, HIGH-sensitivity and HIGH_RISK stay; low goes.");
        assertThat(ClassificationLabels.localize("Your heart rate is WITHIN range", AnswerLanguage.EN))
                .isEqualTo("Your heart rate is WITHIN range");
        assertThat(ClassificationLabels.localizeSource("Your heart rate is WITHIN the range", AnswerLanguage.EN))
                .isEqualTo("Your heart rate is within the usual range the range");
        assertThat(ClassificationLabels.count("HDL LDL MCH mg/dL", false)).isZero();
        assertThat(ClassificationLabels.label("HIGH", AnswerLanguage.AR)).isEqualTo("مرتفع");
        assertThat(ClassificationLabels.label("NORMAL", AnswerLanguage.EN)).isEqualTo("within the reference range");
        assertThat(ClassificationLabels.label("INDETERMINATE", AnswerLanguage.AR)).isEqualTo("لا يمكن تصنيفها من هذه النتيجة");
        assertThat(ClassificationLabels.label(null, AnswerLanguage.EN)).isNull();
        assertThat(ClassificationLabels.label("STORED_FACT", AnswerLanguage.EN)).isNull();
    }
}
