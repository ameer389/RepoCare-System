package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.*;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BilingualFollowUpTests {
    private final ConversationQuestionResolver resolver = new ConversationQuestionResolver();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "طيب ونتيجتي؟|What is my fasting glucose value?",
            "طيب حقي كم؟|What is my fasting glucose value?",
            "هل هو مرتفع؟|Explain whether my fasting glucose result is high.",
            "هل هو منخفض؟|Explain whether my fasting glucose result is low.",
            "وش يعني هذا؟|Explain my fasting glucose result.",
            "هل نتيجتي مرتفعة؟|Explain whether my fasting glucose result is high.",
            "هل نتيجتي خارج المدى الطبيعي؟|Explain my fasting glucose result.",
            "What about mine?|What is my fasting glucose value?",
            "Is my result high?|Explain whether my fasting glucose result is high.",
            "Is it below normal?|Explain whether my fasting glucose result is low."
    })
    void followUpsKeepExactSubtypeWithoutReusingAnyPriorValueOrReportId(String question, String expected) {
        var result = resolver.resolve(question, List.of(
                new ConversationHistoryMessage("USER", "وش نتيجة السكر الصايم؟ 999 rep_private"),
                new ConversationHistoryMessage("ASSISTANT", "HGB was 111 in rep_other")));
        assertThat(result.requiresClarification()).isFalse();
        assertThat(result.retrievalQuestion()).isEqualTo(expected).doesNotContain("999", "111", "rep_");
        assertThat(result.resolvedTopic()).isEqualTo("fasting glucose");
    }

    @ParameterizedTest @ValueSource(strings = {"هل هو مرتفع؟", "طيب ونتيجتي؟", "طيب وش عن الثاني؟", "Is it below normal?"})
    void ambiguousNewestUserContextNeverFallsBackToAnOlderTopic(String question) {
        assertThat(resolver.resolve(question, List.of(new ConversationHistoryMessage("USER", "HGB"),
                new ConversationHistoryMessage("USER", "وش نتيجة ALT و AST؟"))).requiresClarification()).isTrue();
        assertThat(resolver.resolve(question, List.of()).requiresClarification()).isTrue();
    }

    @ParameterizedTest @ValueSource(strings = {"وش نتيجة الهيموغلوبين؟", "كم LDL عندي؟", "What is my HBA1C result?"})
    void anExplicitCurrentIdentityWinsOverHistory(String question) {
        var result = resolver.resolve(question, List.of(new ConversationHistoryMessage("USER", "ALT and AST")));
        assertThat(result.requiresClarification()).isFalse();
        assertThat(result.retrievalQuestion()).isEqualTo(question);
    }

    @org.junit.jupiter.api.Test
    void aBiomarkerCodeInsideAHistoricalIdentifierIsNotAnAntecedent() {
        assertThat(resolver.resolve("What about mine?", List.of(new ConversationHistoryMessage("USER",
                "Show report-HGB-123"))).requiresClarification()).isTrue();
    }
}
