package com.repocare.backend.ai;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.web.client.RestClient;

/** Test-classpath access to the production Anthropic provider and its aggregate usage counters. */
public final class LiveAnthropicProviderAccess {

    private LiveAnthropicProviderAccess() { }

    public static Handle create(String apiKey) {
        return create(apiKey, 8);
    }

    public static Handle createOneCallCanary(String apiKey) {
        return create(apiKey, 1);
    }

    public static Handle createThreeCallEvaluation(String apiKey) {
        return create(apiKey, 3);
    }

    private static Handle create(String apiKey, int maximumRequests) {
        AtomicInteger requests = new AtomicInteger();
        RestClient.Builder builder = RestClient.builder().requestInterceptor((request, body, execution) -> {
            claimRequest(requests, maximumRequests);
            return execution.execute(request, body);
        });
        AiProvider provider = new AnthropicAiConfiguration().aiProvider(builder, apiKey);
        try {
            Field field = AnthropicAiProvider.class.getDeclaredField("tokenUsageTracker");
            field.setAccessible(true);
            AiTokenUsageTracker usage = (AiTokenUsageTracker) field.get(provider);
            return new Handle(provider, usage, requests);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to observe intent-evaluation token usage.", exception);
        }
    }

    public static AiProvider createForOfflineTest(RestClient.Builder builder) {
        return new AnthropicAiProvider(builder.build(), new AiTokenUsageTracker());
    }

    public static Handle createCappedForOfflineTest(RestClient.Builder builder, int maximumRequests) {
        AtomicInteger requests = new AtomicInteger();
        builder.requestInterceptor((request, body, execution) -> {
            claimRequest(requests, maximumRequests);
            return execution.execute(request, body);
        });
        AiTokenUsageTracker usage = new AiTokenUsageTracker();
        return new Handle(new AnthropicAiProvider(builder.build(), usage), usage, requests);
    }

    public record Handle(AiProvider provider, AiTokenUsageTracker usage, AtomicInteger requests) {
        public long inputTokens() { return usage.inputTokens(); }
        public long outputTokens() { return usage.outputTokens(); }
        public int httpRequests() { return requests.get(); }
    }

    static void claimRequest(AtomicInteger requests) {
        claimRequest(requests, 8);
    }

    static void claimRequest(AtomicInteger requests, int maximumRequests) {
        while (true) {
            int current = requests.get();
            if (current >= maximumRequests) throw new IllegalStateException("Live intent HTTP request cap exceeded.");
            if (requests.compareAndSet(current, current + 1)) return;
        }
    }
}
