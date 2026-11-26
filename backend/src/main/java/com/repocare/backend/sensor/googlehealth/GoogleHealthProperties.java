package com.repocare.backend.sensor.googlehealth;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Google Health integration settings. Secrets come from environment variables only (see {@code application.yml}).
 */
@ConfigurationProperties(prefix = "repocare.google-health")
public record GoogleHealthProperties(
        boolean enabled,
        String clientId,
        String clientSecret,
        String redirectUri,
        String appRedirectUri,
        String tokenKeys,
        String tokenActiveKeyId,
        boolean pkceEnabled,
        Integer backfillDays,
        Integer sampleBackfillDays,
        Duration syncMinInterval,
        Duration manualSyncMinInterval,
        Duration syncTimeBudget,
        boolean latestReadingsEnabled,
        String authorizationUri,
        String tokenUri,
        String revokeUri,
        String apiBaseUri,
        Duration stateTtl
) {

    public GoogleHealthProperties {
        appRedirectUri = defaultIfBlank(appRedirectUri, "repocare://devices/google-health");
        backfillDays = positiveOrDefault(backfillDays, 30);
        sampleBackfillDays = positiveOrDefault(sampleBackfillDays, 7);
        syncMinInterval = durationOrDefault(syncMinInterval, Duration.ofMinutes(15));
        manualSyncMinInterval = durationOrDefault(manualSyncMinInterval, Duration.ofSeconds(60));
        syncTimeBudget = durationOrDefault(syncTimeBudget, Duration.ofSeconds(20));
        authorizationUri = defaultIfBlank(authorizationUri, "https://accounts.google.com/o/oauth2/v2/auth");
        tokenUri = defaultIfBlank(tokenUri, "https://oauth2.googleapis.com/token");
        revokeUri = defaultIfBlank(revokeUri, "https://oauth2.googleapis.com/revoke");
        apiBaseUri = defaultIfBlank(apiBaseUri, "https://health.googleapis.com/v4");
        // GH-2: the OAuth state lives at most 10 minutes; configuration can shorten it but never lengthen it.
        stateTtl = durationOrDefault(stateTtl, MAX_STATE_TTL);
        if (stateTtl.compareTo(MAX_STATE_TTL) > 0) {
            stateTtl = MAX_STATE_TTL;
        }
    }

    /** Longest OAuth {@code state} lifetime (single use, bound to the uid that started the flow). */
    public static final Duration MAX_STATE_TTL = Duration.ofMinutes(10);

    /** Fails fast with the names of missing settings when the integration is enabled. */
    public void validateForUse() {
        List<String> missing = new ArrayList<>();
        requireText(clientId, "REPOCARE_GOOGLE_HEALTH_CLIENT_ID", missing);
        requireText(clientSecret, "REPOCARE_GOOGLE_HEALTH_CLIENT_SECRET", missing);
        requireText(redirectUri, "REPOCARE_GOOGLE_HEALTH_REDIRECT_URI", missing);
        requireText(tokenKeys, "REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS", missing);
        requireText(tokenActiveKeyId, "REPOCARE_GOOGLE_HEALTH_TOKEN_ACTIVE_KEY_ID", missing);
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Google Health is enabled but these environment variables are missing: " + String.join(", ", missing));
        }
    }

    private static void requireText(String value, String name, List<String> missing) {
        if (value == null || value.isBlank()) {
            missing.add(name);
        }
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static Integer positiveOrDefault(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static Duration durationOrDefault(Duration value, Duration fallback) {
        return value == null || value.isZero() || value.isNegative() ? fallback : value;
    }
}
