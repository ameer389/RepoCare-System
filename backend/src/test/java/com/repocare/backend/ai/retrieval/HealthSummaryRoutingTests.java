package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HealthSummaryRoutingTests {

    @ParameterizedTest
    @ValueSource(strings = {"What does my Health Score mean?", "What is my Heart Health Score?", "Why is my score empty?",
            "Explain my health status", "Give me my health summary", "ماذا تعني نتيجتي الصحية؟", "وش درجتي الصحيه؟",
            "كم سكوري؟", "وش حالتي الصحية؟", "اعطني ملخصي الصحي", "كيف وضعي الصحي؟"})
    void healthScoreStatusAndSummaryQuestionsArePersonalHealthSummaryRequests(String question) {
        var profile = MedicalQuestionProfile.analyze(question);
        assertThat(profile.personalSource()).isEqualTo("HEALTH_SUMMARY");
        assertThat(profile.personal()).isTrue();
        assertThat(profile.canonicalBiomarkers()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"What is my weight?", "وش نتيجتي في الكوليسترول؟", "What is a credit score?"})
    void otherQuestionsAreNotHealthSummaryRequests(String question) {
        assertThat(MedicalQuestionProfile.analyze(question).personalSource()).isNotEqualTo("HEALTH_SUMMARY");
    }
}
