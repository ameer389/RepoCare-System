package com.repocare.backend.insight.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class BiomarkerInsightKnowledgeBaseLoadingTests {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String NAME = "test-insights.json";

    @Test
    void loadsAValidFileIntoImmutableRecords() {
        BiomarkerInsightKnowledgeBase knowledgeBase = load(validContent());

        assertThat(knowledgeBase.version()).isEqualTo("TEST_V1");
        assertThat(knowledgeBase.shared().normal()).isEqualTo(new LocalizedText("normal en", "normal ar"));
        BiomarkerInsightEntry entry = knowledgeBase.find("HGB").orElseThrow();
        assertThat(entry.about()).isEqualTo(new LocalizedText("about en", "about ar"));
        assertThat(entry.low()).isNull();
        assertThat(entry.high()).isEqualTo(new LocalizedText("high en", "high ar"));
        assertThat(entry.sourcePages()).containsExactly("lab-tests/hemoglobin-test");
        assertThat(entry.review()).isEqualTo(InsightReviewStatus.REVIEWED);
    }

    @Test
    void missingFileFailsWithAClearMessage() {
        assertThatThrownBy(() -> new BiomarkerInsightKnowledgeBase("insights/does-not-exist.json"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Report Insights knowledge base not found on classpath: insights/does-not-exist.json");
    }

    @Test
    void malformedJsonFailsWithLocationButWithoutFileContent() {
        assertThatThrownBy(() -> load("{\"version\": \"TEST_V1\", \"source\": SECRET_TEXT"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Report Insights knowledge base is invalid (test-insights.json): malformed JSON at line 1")
                .hasMessageNotContaining("SECRET_TEXT")
                .hasNoCause();
    }

    @Test
    void duplicateKeysAreRejected() {
        assertThatThrownBy(() -> load("{\"version\": \"A\", \"version\": \"B\"}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("malformed JSON");
    }

    @Test
    void missingAboutFails() {
        assertInvalid(content -> entry(content).remove("about"), "missing field biomarkers.HGB.about");
    }

    @Test
    void nullAboutFails() {
        assertInvalid(content -> entry(content).put("about", null), "biomarkers.HGB.about must be an object with en and ar");
    }

    @Test
    void blankArabicFails() {
        assertInvalid(content -> text(entry(content), "high").put("ar", " "), "biomarkers.HGB.high.ar must be non-blank text");
    }

    @Test
    void missingEnglishFails() {
        assertInvalid(content -> text(shared(content), "followUp").remove("en"), "missing field shared.followUp.en");
    }

    @Test
    void unknownReviewValueFails() {
        assertInvalid(content -> entry(content).put("review", "DRAFT"), "biomarkers.HGB.review must be PENDING or REVIEWED");
    }

    @Test
    void missingSharedTextFails() {
        assertInvalid(content -> shared(content).remove("fallbackNote"), "missing field shared.fallbackNote");
    }

    @Test
    void unknownFieldFails() {
        assertInvalid(content -> entry(content).put("medium", text("x")), "unknown field biomarkers.HGB.medium");
    }

    @Test
    void blankVersionFails() {
        assertInvalid(content -> content.put("version", ""), "version must be non-blank text");
    }

    @Test
    void invalidCodeFails() {
        assertInvalid(content -> biomarkers(content).put("hgb", biomarkers(content).get("HGB")),
                "biomarker code must match [A-Z0-9_]+: hgb");
    }

    @Test
    void errorMessagesNeverContainTexts() {
        assertThatThrownBy(() -> load(mutated(content -> text(entry(content), "high").put("ar", 42))))
                .hasMessageNotContaining("high en")
                .hasMessageNotContaining("about en");
    }

    private void assertInvalid(Consumer<Map<String, Object>> mutation, String reason) {
        assertThatThrownBy(() -> load(mutated(mutation)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Report Insights knowledge base is invalid (test-insights.json): " + reason + ".");
    }

    private static BiomarkerInsightKnowledgeBase load(String content) {
        return new BiomarkerInsightKnowledgeBase(NAME, new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    private static String mutated(Consumer<Map<String, Object>> mutation) {
        Map<String, Object> content = validMap();
        mutation.accept(content);
        return write(content);
    }

    private static String validContent() {
        return write(validMap());
    }

    private static Map<String, Object> validMap() {
        Map<String, Object> shared = new LinkedHashMap<>();
        for (String key : List.of("normal", "noFlag", "noDirectionText", "fallbackNote", "fallbackNormal",
                "fallbackOutside", "followUp", "sourceAttribution")) {
            shared.put(key, text(key));
        }
        Map<String, Object> hgb = new LinkedHashMap<>();
        hgb.put("about", text("about"));
        hgb.put("low", null);
        hgb.put("high", text("high"));
        hgb.put("sourcePages", new ArrayList<>(List.of("lab-tests/hemoglobin-test")));
        hgb.put("review", "REVIEWED");
        Map<String, Object> biomarkers = new LinkedHashMap<>();
        biomarkers.put("HGB", hgb);
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("version", "TEST_V1");
        content.put("source", "Test source");
        content.put("shared", shared);
        content.put("biomarkers", biomarkers);
        return content;
    }

    private static Map<String, Object> text(String prefix) {
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("en", prefix + " en");
        text.put("ar", prefix + " ar");
        return text;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> text(Map<String, Object> parent, String key) {
        return (Map<String, Object>) parent.get(key);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> shared(Map<String, Object> content) {
        return (Map<String, Object>) content.get("shared");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> biomarkers(Map<String, Object> content) {
        return (Map<String, Object>) content.get("biomarkers");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> entry(Map<String, Object> content) {
        return (Map<String, Object>) biomarkers(content).get("HGB");
    }

    private static String write(Map<String, Object> content) {
        try {
            return JSON.writeValueAsString(content);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
