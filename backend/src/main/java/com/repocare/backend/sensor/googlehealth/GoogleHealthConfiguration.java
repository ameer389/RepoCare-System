package com.repocare.backend.sensor.googlehealth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.firebase.repository.DailyMetricRepository;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.HealthSessionRepository;
import com.repocare.backend.firebase.repository.OAuthStateRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.firebase.repository.SensorReadingWriteRepository;
import java.net.http.HttpClient;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Wires the Google Health integration. Nothing here is created unless {@code repocare.google-health.enabled=true},
 * so deployments without the feature flag are unaffected.
 */
@Configuration
@ConditionalOnProperty(prefix = "repocare.google-health", name = "enabled", havingValue = "true")
class GoogleHealthConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(20);

    @Bean
    GoogleHealthHttp googleHealthHttp(ObjectMapper objectMapper) {
        return new GoogleHealthHttp(objectMapper, duration -> Thread.sleep(duration.toMillis()));
    }

    @Bean
    GoogleHealthTokenCipher googleHealthTokenCipher(GoogleHealthProperties properties) {
        properties.validateForUse();
        return new GoogleHealthTokenCipher(properties.tokenKeys(), properties.tokenActiveKeyId(), new SecureRandom());
    }

    @Bean
    GoogleHealthOAuthClient googleHealthOAuthClient(
            RestClient.Builder restClientBuilder,
            GoogleHealthHttp http,
            GoogleHealthProperties properties
    ) {
        return new GoogleHealthOAuthClient(restClient(restClientBuilder), http, properties);
    }

    @Bean
    GoogleHealthApiClient googleHealthApiClient(
            RestClient.Builder restClientBuilder,
            GoogleHealthHttp http,
            GoogleHealthProperties properties
    ) {
        return new GoogleHealthApiClient(restClient(restClientBuilder), http, properties.apiBaseUri());
    }

    @Bean
    GoogleHealthOAuthService googleHealthOAuthService(
            GoogleHealthProperties properties,
            GoogleHealthOAuthClient oauthClient,
            GoogleHealthApiClient apiClient,
            GoogleHealthTokenCipher cipher,
            OAuthStateRepository stateRepository,
            ProviderConnectionRepository connectionRepository
    ) {
        return new GoogleHealthOAuthService(properties, oauthClient, apiClient, cipher, stateRepository,
                connectionRepository, new SecureRandom(), Clock.systemUTC());
    }

    @Bean
    GoogleHealthConnectionService googleHealthConnectionService(
            ProviderConnectionRepository connectionRepository,
            GoogleHealthOAuthClient oauthClient,
            GoogleHealthTokenCipher cipher
    ) {
        return new GoogleHealthConnectionService(connectionRepository, oauthClient, cipher, Clock.systemUTC());
    }

    @Bean
    GoogleHealthLatestReadingsWriter googleHealthLatestReadingsWriter(SensorReadingWriteRepository repository) {
        return new GoogleHealthLatestReadingsWriter(repository);
    }

    @Bean
    GoogleHealthSyncService googleHealthSyncService(
            GoogleHealthProperties properties,
            GoogleHealthConnectionService connectionService,
            GoogleHealthApiClient apiClient,
            ProviderConnectionRepository connectionRepository,
            HealthSampleRepository sampleRepository,
            DailyMetricRepository dailyRepository,
            HealthSessionRepository sessionRepository,
            GoogleHealthLatestReadingsWriter latestReadingsWriter
    ) {
        return new GoogleHealthSyncService(properties, connectionService, apiClient, connectionRepository,
                sampleRepository, dailyRepository, sessionRepository, latestReadingsWriter, Clock.systemUTC());
    }

    @Bean
    GoogleHealthDataDeletionService googleHealthDataDeletionService(
            GoogleHealthProperties properties,
            ProviderConnectionRepository connectionRepository,
            HealthSampleRepository sampleRepository,
            DailyMetricRepository dailyRepository,
            HealthSessionRepository sessionRepository,
            GoogleHealthLatestReadingsWriter latestReadingsWriter
    ) {
        return new GoogleHealthDataDeletionService(properties, connectionRepository, sampleRepository, dailyRepository,
                sessionRepository, latestReadingsWriter, Clock.systemUTC());
    }

    private static RestClient restClient(RestClient.Builder builder) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return builder.clone().requestFactory(requestFactory).build();
    }
}
