package com.repocare.backend.ai.healthdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.repocare.backend.firebase.repository.DailyMetricRepository;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.HealthSessionRepository;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** The two flags are independent and both default off; with both off there is no health-data chat bean at all. */
class HealthDataChatConfigurationTests {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(HealthDataChatConfiguration.class)
            .withBean(DailyMetricRepository.class, () -> mock(DailyMetricRepository.class))
            .withBean(HealthSampleRepository.class, () -> mock(HealthSampleRepository.class))
            .withBean(HealthSessionRepository.class, () -> mock(HealthSessionRepository.class))
            .withBean(GlucoseAnalyticsService.class, () -> mock(GlucoseAnalyticsService.class));

    @Test
    void offByDefault() {
        runner.run(context -> assertThat(context).doesNotHaveBean(HealthDataChatService.class));
        runner.withPropertyValues("repocare.ai.health-data-chat.google-health.enabled=false",
                "repocare.ai.health-data-chat.glucose.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(HealthDataChatService.class));
    }

    @Test
    void eachFlagEnablesOnlyItsOwnDomain() {
        runner.withPropertyValues("repocare.ai.health-data-chat.google-health.enabled=true").run(context -> {
            var service = context.getBean(HealthDataChatService.class);
            assertThat(service.enabled()).isTrue();
            assertThat(HealthChatQuestion.parse("كم مشيت خطوة أمس؟", java.util.List.of(), true, false)).isPresent();
        });
        runner.withPropertyValues("repocare.ai.health-data-chat.glucose.enabled=true").run(context -> {
            var service = context.getBean(HealthDataChatService.class);
            var principal = new com.repocare.backend.security.AuthenticatedFirebasePrincipal("uid", null, null, true);
            // Google Health questions are not recognized with only the glucose flag on.
            assertThat(service.answer(principal, "كم مشيت خطوة أمس؟", java.util.List.of(), null,
                    com.repocare.backend.ai.response.ResponseContext.AnswerLanguage.AR)).isEmpty();
        });
    }

    @Test
    void providerProcessingRequiresBothTheFlagAndTheLocalEmulator() {
        assertThat(HealthDataChatConfiguration.providerAllowed(false, "localhost:8080")).isFalse();
        assertThat(HealthDataChatConfiguration.providerAllowed(true, null)).isFalse();
        assertThat(HealthDataChatConfiguration.providerAllowed(true, "firestore.example:8080")).isFalse();
        assertThat(HealthDataChatConfiguration.providerAllowed(true, "localhost.example:8080")).isFalse();
        assertThat(HealthDataChatConfiguration.providerAllowed(true, "localhost:invalid")).isFalse();
        assertThat(HealthDataChatConfiguration.providerAllowed(true, "localhost:8080")).isTrue();
        assertThat(HealthDataChatConfiguration.providerAllowed(true, "127.0.0.1:8080")).isTrue();
    }
}
