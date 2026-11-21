package com.repocare.backend.ai.response;

import com.repocare.backend.ai.history.ConversationHistoryMessage;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.*;

class ResponseLanguageResolverTests {
    private final ResponseLanguageResolver resolver = new ResponseLanguageResolver();

    @ParameterizedTest
    @CsvSource({"كم نتيجة HDL عندي mg/dL,AR,false", "What is my HDL value?,EN,false",
            "اشرح HDL و LDL عندي,AR,false", "What is HDL? answer in Arabic,AR,false",
            "اشرح HDL جاوب بالانجليزي,EN,false", "HDL mg/dL,AR,false",
            "اشرح my HDL,AR,true", "What is HDL عندي,EN,true"})
    void deterministicLanguageRules(String question, String expected, boolean mixed) {
        var result = resolver.resolve(question, List.of());
        assertThat(result.answerLanguage().name()).isEqualTo(expected);
        assertThat(result.mixedInput()).isEqualTo(mixed);
    }

    @Test
    void ambiguousMixedQuestionUsesOnlyLatestUnambiguousUserLanguage() {
        var history = List.of(new ConversationHistoryMessage("USER", "What is HDL?"),
                new ConversationHistoryMessage("ASSISTANT", "بالعربي هذه نتيجة"));
        assertThat(resolver.resolve("اشرح my HDL", history).answerLanguage().name()).isEqualTo("EN");
        assertThat(resolver.resolve("اشرح my HDL", List.of(new ConversationHistoryMessage("ASSISTANT", "What is HDL?")))
                .answerLanguage().name()).isEqualTo("AR");
        assertThat(resolver.resolve("HDL", List.of(new ConversationHistoryMessage("USER", "What is HDL?"),
                new ConversationHistoryMessage("USER", "كم نتيجتي"))).answerLanguage().name()).isEqualTo("AR");
    }
}
