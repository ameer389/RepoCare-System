package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Q9 routing: the Heart Health Score by its Arabic name goes to the health summary, the user's own pulse / oxygen /
 * temperature to the band readings (never answered without reading them), and a panel named as a follow-up ("CBC") to
 * the newest report holding that panel.
 */
class Q9RoutingTests {

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "وش يعني درجة صحة القلب حقتي؟|HEALTH_SUMMARY",
            "درجة صحة القلب لي كم؟|HEALTH_SUMMARY",
            "What does my Heart Health Score mean?|HEALTH_SUMMARY",
            "وش سكوري؟|HEALTH_SUMMARY",
            "نبضي طبيعي؟|SENSOR_READING",
            "نبض قلبي سريع؟|SENSOR_READING",
            "الأكسجين حقي كم؟|SENSOR_READING",
            "حرارتي طبيعية؟|SENSOR_READING",
            "Is my pulse normal?|SENSOR_READING",
            "What is my heart rate?|SENSOR_READING",
            "my blood oxygen|SENSOR_READING"})
    void ownScoreAndReadingsRouteToTheirSource(String question, String source) {
        var profile = MedicalQuestionProfile.analyze(question);
        assertThat(profile.personalSource()).isEqualTo(source);
        assertThat(profile.personal()).isTrue();
        assertThat(profile.canonicalBiomarkers()).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"What is a normal resting heart rate?", "ما هو معدل النبض الطبيعي؟", "What is pulse oximetry?"})
    void generalReadingQuestionsStayGeneral(String question) {
        assertThat(MedicalQuestionProfile.analyze(question).personalSource()).isNull();
    }

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "CBC|CBC",
            "cbc?|CBC",
            "and the CBC?|CBC",
            "وصورة الدم؟|CBC",
            "طيب تحليل الدهون؟|LIPID_PROFILE",
            "lipid profile|LIPID_PROFILE",
            "وظائف الكلى؟|KFT",
            "liver function tests|LFT"})
    void aPanelOnlyMessageNamesItsPanel(String question, String panel) {
        assertThat(ResponseContextPreparationService.panelOnlyRequest(question)).isEqualTo(panel);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"What is my CBC hemoglobin?", "Explain my latest CBC report", "What is a CBC test used for?",
            "hemoglobin", "اشرح لي آخر تقرير"})
    void otherMessagesAreNotPanelOnly(String question) {
        assertThat(ResponseContextPreparationService.panelOnlyRequest(question)).isNull();
    }
}
