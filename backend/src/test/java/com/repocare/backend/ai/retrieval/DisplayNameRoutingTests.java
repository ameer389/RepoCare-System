package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.chat.ChatBiomarkerDisplayNames;
import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Every name the chat itself shows for a biomarker resolves to exactly that biomarker, in Arabic and English. */
class DisplayNameRoutingTests {

    static Stream<Arguments> questions() {
        return ChatBiomarkerDisplayNames.all().entrySet().stream().flatMap(entry -> Stream.of(
                Arguments.of(entry.getKey(), "كم " + entry.getValue().arabic() + " عندي؟"),
                Arguments.of(entry.getKey(), "What is my " + entry.getValue().english() + "?")));
    }

    @ParameterizedTest(name = "{1} -> {0}")
    @MethodSource("questions")
    void displayNameResolvesToExactlyItsOwnCode(String code, String question) {
        var match = ChatBiomarkerLexicon.match(question);
        assertThat(match.ambiguous()).as(question).isFalse();
        assertThat(match.codes()).as(question).containsExactly(code);
        assertThat(MedicalQuestionProfile.analyze(question).canonicalBiomarkers()).as(question).containsExactly(code);
    }

    @Test
    void longerNamesWinOverTheShorterNamesTheyContain() {
        // Non-HDL must not become total cholesterol + HDL; fasting glucose must not become unspecified glucose.
        assertThat(ChatBiomarkerLexicon.match("كم الكوليسترول غير HDL عندي؟").codes()).containsExactly("NON_HDL_C");
        assertThat(ChatBiomarkerLexicon.match("كم الكوليسترول HDL عندي؟").codes()).containsExactly("HDL_C");
        assertThat(ChatBiomarkerLexicon.match("كم سكر الدم الصائم عندي؟").codes()).containsExactly("GLUCOSE_FASTING");
        assertThat(ChatBiomarkerLexicon.match("كم الكوليسترول عندي؟").codes()).containsExactly("TOTAL_CHOLESTEROL");
        assertThat(ChatBiomarkerLexicon.match("كم سكر الدم عندي؟").codes()).containsExactly("GLUCOSE_UNSPECIFIED");
    }

    @Test
    void everyDisplayNameCodeIsCovered() {
        assertThat(ChatBiomarkerDisplayNames.all().keySet()).containsExactlyInAnyOrderElementsOf(ChatBiomarkerLexicon.codes());
    }
}
