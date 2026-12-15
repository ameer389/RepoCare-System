package com.repocare.backend.ai.healthdata;

import com.repocare.backend.common.time.RepoCareTime;
import com.repocare.backend.firebase.repository.DailyMetricRepository;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.HealthSessionRepository;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService;
import com.repocare.backend.sensor.HealthDataReadService;
import java.time.Clock;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Health-data chat retrieval. Created only when at least one of its two independent flags is on (both default off);
 * with both off the chat has no such bean and behaves exactly as before. The read service is built the same way as
 * HealthDataController builds its own: the existing repositories, read-only.
 */
@Configuration
@ConditionalOnExpression("${repocare.ai.health-data-chat.google-health.enabled:false}"
        + " or ${repocare.ai.health-data-chat.glucose.enabled:false}")
class HealthDataChatConfiguration {

    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(HealthDataChatConfiguration.class);
    private static final Pattern LOCAL_EMULATOR = Pattern.compile("(?:127\\.0\\.0\\.1|localhost):[0-9]{1,5}");

    @Bean
    HealthDataChatService healthDataChatService(
            @Value("${repocare.ai.health-data-chat.google-health.enabled:false}") boolean googleHealthEnabled,
            @Value("${repocare.ai.health-data-chat.glucose.enabled:false}") boolean glucoseEnabled,
            @Value("${repocare.ai.health-data-chat.provider.enabled:false}") boolean providerEnabled,
            ObjectProvider<DailyMetricRepository> daily, ObjectProvider<HealthSampleRepository> samples,
            ObjectProvider<HealthSessionRepository> sessions, ObjectProvider<GlucoseAnalyticsService> analytics) {
        Clock clock = Clock.systemUTC();
        GoogleHealthChatRetriever googleHealth = null;
        if (googleHealthEnabled) {
            googleHealth = new GoogleHealthChatRetriever(new HealthDataReadService(daily.getObject(), samples.getObject(),
                    sessions.getObject(), clock), RepoCareTime.BUSINESS_ZONE);
        }
        GlucoseChatRetriever glucose = glucoseEnabled
                ? new GlucoseChatRetriever(analytics.getObject(), RepoCareTime.BUSINESS_ZONE) : null;
        return new HealthDataChatService(googleHealth, glucose, googleHealthEnabled, glucoseEnabled,
                providerAllowed(providerEnabled, System.getenv("FIRESTORE_EMULATOR_HOST")), clock,
                RepoCareTime.BUSINESS_ZONE);
    }

    /**
     * Provider processing of Google Health and CGM glucose projections stays off for real
     * data until consent and provider terms are confirmed: the flag takes effect only against the local Firestore
     * emulator, which holds synthetic test data. Anywhere else it is ignored and the data stays in the backend.
     */
    static boolean providerAllowed(boolean providerEnabled, String firestoreEmulatorHost) {
        boolean emulator = firestoreEmulatorHost != null && LOCAL_EMULATOR.matcher(firestoreEmulatorHost).matches();
        if (providerEnabled && !emulator) {
            LOGGER.warn("AI chat health data: provider processing requested outside the Firestore emulator; kept off");
        }
        return providerEnabled && emulator;
    }
}
