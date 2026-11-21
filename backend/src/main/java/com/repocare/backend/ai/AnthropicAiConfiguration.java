package com.repocare.backend.ai;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@Profile("!test")
class AnthropicAiConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(30);
    // Headroom for concise chat explanations across languages; other consumers keep the shared default.
    static final int CHAT_MAX_TOKENS = 1024;
    static final int FULL_REPORT_MAX_TOKENS = 16_384;

    @Bean
    @Primary
    AiProvider aiProvider(
            RestClient.Builder restClientBuilder,
            @Value("${ANTHROPIC_API_KEY:}") String apiKey) {
        return provider(restClientBuilder, apiKey, AnthropicAiProvider.DEFAULT_MAX_TOKENS);
    }

    @Bean
    AiProvider aiChatProvider(
            RestClient.Builder restClientBuilder,
            @Value("${ANTHROPIC_API_KEY:}") String apiKey) {
        return provider(restClientBuilder, apiKey, CHAT_MAX_TOKENS);
    }

    @Bean
    AiProvider aiFullReportProvider(
            RestClient.Builder restClientBuilder,
            @Value("${ANTHROPIC_API_KEY:}") String apiKey) {
        return provider(restClientBuilder, apiKey, FULL_REPORT_MAX_TOKENS);
    }

    private AiProvider provider(RestClient.Builder restClientBuilder, String apiKey, int maxTokens) {
        validateApiKey(apiKey);

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);

        RestClient restClient = restClientBuilder
                .baseUrl("https://api.anthropic.com")
                .defaultHeader("x-api-key", apiKey)
                .defaultHeader("anthropic-version", "2023-06-01")
                .requestFactory(requestFactory)
                .build();
        return new AnthropicAiProvider(restClient, new AiTokenUsageTracker(), maxTokens);
    }

    void validateApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("ANTHROPIC_API_KEY must be configured in the environment.");
        }
    }
}
