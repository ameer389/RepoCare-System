package com.repocare.backend.ai;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@Profile("!test")
class AnthropicVisionConfiguration {

    @Bean
    VisionProvider visionProvider(
            RestClient.Builder restClientBuilder,
            @Value("${ANTHROPIC_API_KEY:}") String apiKey,
            @Value("${MEAL_AI_MODEL:claude-sonnet-4-6}") String model) {

        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "ANTHROPIC_API_KEY must be configured in the environment.");
        }

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();

        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(30));

        RestClient restClient = restClientBuilder.clone()
                .baseUrl("https://api.anthropic.com")
                .defaultHeader("x-api-key", apiKey)
                .defaultHeader("anthropic-version", "2023-06-01")
                .requestFactory(requestFactory)
                .build();

        return new AnthropicVisionProvider(
                restClient,
                new AiTokenUsageTracker(), model);
    }
}