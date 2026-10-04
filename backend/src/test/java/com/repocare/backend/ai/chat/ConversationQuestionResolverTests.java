package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.*;

import com.repocare.backend.ai.history.ConversationHistoryMessage;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ConversationQuestionResolverTests {
    private final ConversationQuestionResolver resolver = new ConversationQuestionResolver();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "What is ALT?|What about mine?|What is my ALT value?",
            "What is creatinine?|Is mine high?|Explain whether my creatinine result is high.",
            "Explain my glucose.|What does that mean?|Explain my glucose result.",
            "What is ALT?|What does that mean?|Explain ALT.",
            "What is AST?|Is mine low?|Explain whether my AST result is low.",
            "What is hemoglobin?|Was that value high?|Explain whether my hemoglobin result is high.",
            "What is HbA1c?|Was that value low?|Explain whether my HbA1c result is low.",
            "What is cholesterol?|Is that dangerous?|Explain the health significance of cholesterol.",
            "Explain my ALT.|Is that serious?|Explain the health significance of my ALT result.",
            "What is ALT?|Is my result high?|Explain whether my ALT result is high."})
    void controlledTemplates(String prior, String current, String expected) {
        var result = resolver.resolve(current, List.of(user(prior)));
        assertThat(result.requiresClarification()).isFalse();
        assertThat(result.retrievalQuestion()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What is cholesterol?", "Hello", "Explain my glucose.", "What is ALT and AST?"})
    void currentQuestionWins(String current) {
        assertThat(resolver.resolve(current, List.of(user("Explain my ALT."))).retrievalQuestion()).isEqualTo(current);
    }

    @Test
    void ambiguousNewestRelevantSubjectDoesNotFallBackToOlderSingleTopic() {
        var result = resolver.resolve("Is mine high?", List.of(user("ALT"), user("glucose and creatinine")));
        assertThat(result.requiresClarification()).isTrue();
    }

    @Test
    void skipsNonTopicUsersAndAssistantFacts() {
        var result = resolver.resolve("Is mine high?", List.of(user("My creatinine was 2.1 in rep_secret_123."),
                user("Thanks"), new ConversationHistoryMessage("ASSISTANT", "ALT is 300")));
        assertThat(result.retrievalQuestion()).isEqualTo("Explain whether my creatinine result is high.");
        assertThat(result.resolvedTopic()).isEqualTo("creatinine");
    }

    @Test
    void missingOrAssistantOnlyTopicClarifies() {
        assertThat(resolver.resolve("What about mine?", List.of()).requiresClarification()).isTrue();
        assertThat(resolver.resolve("What about mine?", List.of(
                new ConversationHistoryMessage("ASSISTANT", "ALT"))).requiresClarification()).isTrue();
    }

    @Test
    void arabicPersonalFollowUpUsesOnlyAllowlistedPriorTopic() {
        var result = resolver.resolve("طيب ونتيجتي؟", List.of(user("وش الهيموجلوبين؟")));
        assertThat(result.requiresClarification()).isFalse();
        assertThat(result.resolvedTopic()).isEqualTo("hemoglobin");
        assertThat(result.retrievalQuestion()).isEqualTo("What is my hemoglobin value?");
    }

    @Test
    void followUpPreservesExplicitCreatinineSpecimenIdentity() {
        var result = resolver.resolve("Is mine high?", List.of(user("What is serum creatinine?")));
        assertThat(result.resolvedTopic()).isEqualTo("serum creatinine");
        assertThat(result.retrievalQuestion()).isEqualTo("Explain whether my serum creatinine result is high.");
    }

    @Test
    void personalAstFollowUpUsesBackendResolvedTopic() {
        var result = resolver.resolve("What does that mean?", List.of(user("My AST result was high.")));

        assertThat(result.requiresClarification()).isFalse();
        assertThat(result.resolvedTopic()).isEqualTo("AST");
        assertThat(result.retrievalQuestion()).isEqualTo("Explain my AST result.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"RDW-SD", "RDW\u2011SD", "RDW\u2013SD", "RDW_SD"})
    void rdwSdFollowUpHandlesCanonicalPunctuationVariants(String rdwSd) {
        var result = resolver.resolve("What does that mean?", List.of(user("Explain my " + rdwSd + ".")));

        assertThat(result.requiresClarification()).isFalse();
        assertThat(result.resolvedTopic()).isEqualTo("RDW-SD");
        assertThat(result.retrievalQuestion()).isEqualTo("Explain my RDW-SD result.");
    }

    @Test
    void topicMatchingUsesWordBoundariesAndCanonicalCase() {
        assertThat(resolver.resolve("What does that mean?", List.of(user("salt"))).requiresClarification()).isTrue();
        assertThat(resolver.resolve("What does that mean?", List.of(user("hBa1C"))).resolvedTopic()).isEqualTo("HbA1c");
    }

    private ConversationHistoryMessage user(String content) {
        return new ConversationHistoryMessage("USER", content);
    }
    @Test
    void whatAboutThatClarifiesCompetingTopicsAndLatestSingleTopicWins() {
        assertThat(resolver.resolve("What about that?", List.of(user("ALT and AST"))).requiresClarification()).isTrue();
        assertThat(resolver.resolve("What about that?", List.of(user("ALT"), user("glucose"))).retrievalQuestion())
                .isEqualTo("Explain glucose.");
    }
}
