package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** E4c: the closed help-request set, "explain it" after a guide, and the fixed guide texts. */
class HelpRequestsTests {

    @ParameterizedTest
    @ValueSource(strings = {"ممكن تساعدني؟", "ساعدني", "تقدر تساعدني في التقرير؟", "can you help me?", "help",
            "what can you do?", "وش تقدر تسوي؟", "Help!", "help me please", "Can you help me with this report?",
            "hi, what can you do?", "How can you help me?", "I need help", "ايش تقدر تسوي", "كيف تقدر تساعدني؟",
            "ماذا يمكنك أن تفعل؟", "أحتاج مساعدة", "لو سمحت ساعدني", "تساعدني؟", "بماذا تستطيع مساعدتي؟"})
    void genericHelpRequestsMatch(String message) {
        assertThat(HelpRequests.detect(message)).isTrue();
    }

    /** A message that names a subject (biomarker, topic, source, action) is routed normally, never the guide. */
    @ParameterizedTest
    @ValueSource(strings = {"help me understand my LDL", "ممكن تساعدني في فهم الكوليسترول؟", "can you help me lower my cholesterol?",
            "help me read my band readings", "what can you do about my high ALT?", "Explain my latest report",
            "ساعدني افهم التقرير", "I need help, I have chest pain", "what can you do for diabetes?", "helpful", ""})
    void messagesWithASubjectDoNotMatch(String message) {
        assertThat(HelpRequests.detect(message)).isFalse();
    }

    @Test
    void explainItAfterAGuide() {
        for (String yes : new String[] {"طيب اشرحه", "اشرحه", "وضحه لي", "اشرح لي التقرير", "explain it", "ok explain this report",
                "Explain it please"})
            assertThat(HelpRequests.explainAfterGuide(yes)).as(yes).isTrue();
        for (String no : new String[] {"explain LDL", "اشرح الكوليسترول", "طيب", "why?", "explain my latest report"})
            assertThat(HelpRequests.explainAfterGuide(no)).as(no).isFalse();
    }

    /** Every guide ends with the emergency line, built from the same numbers as the urgent answer (no drift). */
    @Test
    void everyGuideEndsWithTheEmergencyLineInItsLanguage() {
        for (AnswerLanguage language : AnswerLanguage.values()) {
            String numbers = EmergencySignalDetector.emergencyNumbers(language);
            assertThat(numbers).contains("997", "911");
            assertThat(EmergencySignalDetector.answer(EmergencySignalDetector.Signal.MEDICAL_EMERGENCY, language))
                    .contains(numbers);
            String line = EmergencySignalDetector.emergencyLine(language);
            assertThat(line).contains(numbers);
            for (String guide : new String[] {HelpGuide.general(language), HelpGuide.report(language, null),
                    HelpGuide.report(language, "LDL")})
                assertThat(guide).endsWith(line);
        }
        assertThat(EmergencySignalDetector.emergencyLine(AnswerLanguage.EN))
                .isEqualTo("If this is an emergency, call 997 (Red Crescent) or 911 (unified emergency number) now.");
        assertThat(EmergencySignalDetector.emergencyLine(AnswerLanguage.AR))
                .isEqualTo("إذا كانت هذه حالة طارئة، اتصل الآن على 997 (الهلال الأحمر) أو 911 (رقم الطوارئ الموحد).");
    }

    @Test
    void theReportGuideNamesTheBiomarkerAndHoldsNoOtherDigits() {
        String en = HelpGuide.report(AnswerLanguage.EN, "Creatinine");
        assertThat(en).contains("\"Explain this report\"", "\"What does Creatinine mean?\"", "\"Is my Creatinine normal?\"",
                "\"In short\"");
        String ar = HelpGuide.report(AnswerLanguage.AR, "الكرياتينين");
        assertThat(ar).contains("«اشرح لي هذا التقرير»", "«ماذا يعني الكرياتينين؟»", "«هل الكرياتينين عندي طبيعي؟»", "«باختصار»");
        for (String guide : new String[] {en, ar, HelpGuide.general(AnswerLanguage.EN), HelpGuide.general(AnswerLanguage.AR)})
            assertThat(guide.replace("997", "").replace("911", "")).doesNotContainPattern("\\p{Nd}");
        assertThat(HelpGuide.report(AnswerLanguage.EN, null)).doesNotContain("What does", "Is my");
    }
}
