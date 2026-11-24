package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ReportInsightQuestionTests {
    private static final String INSIGHT = "INSIGHT-SENTINEL: creatinine and sodium are also abnormal; hepatic necrosis.";

    @Test
    void englishAppTemplateKeepsOnlyTheNamedBiomarker() {
        String scoped = ReportInsightQuestion.scope("Please explain the following information about Alanine Aminotransferase"
                + " from my medical report in more detail: " + INSIGHT + "\nSecond line.");
        assertThat(scoped).isEqualTo("Please explain Alanine Aminotransferase in my medical report in more detail.");
        assertThat(ChatBiomarkerLexicon.match(scoped).codes()).containsExactly("ALT");
    }

    @Test
    void arabicAppTemplateKeepsOnlyTheNamedBiomarker() {
        String scoped = ReportInsightQuestion.scope("اشرح لي بشكل أوسع المعلومة التالية عن Creatinine الموجودة في تقريري الطبي: " + INSIGHT);
        assertThat(scoped).isEqualTo("اشرح لي Creatinine الموجود في تقريري الطبي بشكل أوسع.");
        assertThat(ChatBiomarkerLexicon.match(scoped).codes()).containsExactly("CREATININE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"اشرح لي Creatinine الموجود في تقريري الطبي بشكل أوسع.", "explain these insights",
            "وش معنى النتائج", "Please explain the insights in this medical report in more detail."})
    void otherQuestionsAreUnchanged(String question) {
        assertThat(ReportInsightQuestion.scope(question)).isEqualTo(question);
    }
}
