package com.repocare.backend.sensor.medtronic;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * Medtronic CareLink integration settings. Secrets come from environment variables only (see {@code application.yml}).
 *
 * <p>The keys are independent of Google Health's: rotating or revoking one provider's keys never affects the other.
 *
 * @param manualCompletionEnabled exposes {@code POST .../connect/complete}, which accepts a captured authorization code
 *                                for a state this user started. Off by default: no end-user client can capture
 *                                CareLink's native redirect, so the route exists only for local demo/dev setups
 *                                until the Milestone 6 emulator capture calls the service directly.
 * @param manualSyncMinInterval   minimum time between two sync attempts for one user (default 60 s)
 */
@ConfigurationProperties(prefix = "repocare.medtronic")
public record MedtronicProperties(
        boolean enabled,
        String bridgeUrl,
        String bridgeToken,
        String tokenKeys,
        String tokenActiveKeyId,
        String region,
        String countryCode,
        Duration stateTtl,
        Duration bridgeConnectTimeout,
        Duration bridgeReadTimeout,
        boolean manualCompletionEnabled,
        Duration manualSyncMinInterval
) {

    public MedtronicProperties(boolean enabled, String bridgeUrl, String bridgeToken, String tokenKeys,
            String tokenActiveKeyId, String region, String countryCode, Duration stateTtl,
            Duration bridgeConnectTimeout, Duration bridgeReadTimeout, boolean manualCompletionEnabled) {
        this(enabled, bridgeUrl, bridgeToken, tokenKeys, tokenActiveKeyId, region, countryCode, stateTtl,
                bridgeConnectTimeout, bridgeReadTimeout, manualCompletionEnabled, null);
    }

    static final int MIN_BRIDGE_TOKEN_LENGTH = 32;
    private static final Set<String> LOOPBACK_HOSTS = Set.of("127.0.0.1", "localhost", "[::1]", "::1");

    /**
     * The binding constructor. Explicit because the record also has a convenience constructor: without this, Spring
     * Boot cannot choose and the application fails to start even with Medtronic disabled.
     */
    @ConstructorBinding
    public MedtronicProperties {
        bridgeUrl = defaultIfBlank(bridgeUrl, "http://127.0.0.1:4100");
        region = defaultIfBlank(region, "EU").toUpperCase(Locale.ROOT);
        countryCode = defaultIfBlank(countryCode, "sa").toLowerCase(Locale.ROOT);
        stateTtl = durationOrDefault(stateTtl, Duration.ofMinutes(10));
        bridgeConnectTimeout = durationOrDefault(bridgeConnectTimeout, Duration.ofSeconds(5));
        // Must exceed the bridge's own upstream deadline (90 s by default) so the bridge can always return a
        // session it refreshed before failing; see shared/api-contracts/carelink-bridge.md.
        bridgeReadTimeout = durationOrDefault(bridgeReadTimeout, Duration.ofSeconds(100));
        // CareLink limits request rates; a manual sync faster than this is refused with 429 + Retry-After.
        manualSyncMinInterval = durationOrDefault(manualSyncMinInterval, Duration.ofSeconds(60));
    }

    /** Fails fast with the names (never the values) of missing or unsafe settings when the integration is enabled. */
    public void validateForUse() {
        List<String> problems = new ArrayList<>();
        if (bridgeToken == null || bridgeToken.isBlank()) {
            problems.add("REPOCARE_MEDTRONIC_BRIDGE_TOKEN is missing");
        } else if (bridgeToken.length() < MIN_BRIDGE_TOKEN_LENGTH) {
            problems.add("REPOCARE_MEDTRONIC_BRIDGE_TOKEN must be at least " + MIN_BRIDGE_TOKEN_LENGTH + " characters");
        }
        if (tokenKeys == null || tokenKeys.isBlank()) {
            problems.add("REPOCARE_MEDTRONIC_TOKEN_KEYS is missing");
        }
        if (tokenActiveKeyId == null || tokenActiveKeyId.isBlank()) {
            problems.add("REPOCARE_MEDTRONIC_TOKEN_ACTIVE_KEY_ID is missing");
        }
        if (!"EU".equals(region) && !"US".equals(region)) {
            problems.add("REPOCARE_MEDTRONIC_REGION must be EU or US");
        }
        if (!countryCode.matches("[a-z]{2}")) {
            problems.add("REPOCARE_MEDTRONIC_COUNTRY_CODE must be a 2-letter code");
        }
        String bridgeProblem = bridgeUrlProblem(bridgeUrl);
        if (bridgeProblem != null) {
            problems.add(bridgeProblem);
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Medtronic is enabled but misconfigured: " + String.join("; ", problems));
        }
    }

    /**
     * The bridge carries CareLink tokens. Plain HTTP is accepted only to a loopback address (local development);
     * anything else must be HTTPS.
     */
    static String bridgeUrlProblem(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException exception) {
            return "REPOCARE_MEDTRONIC_BRIDGE_URL is not a valid URL";
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (uri.getHost() == null || !(scheme.equals("http") || scheme.equals("https"))) {
            return "REPOCARE_MEDTRONIC_BRIDGE_URL must be an http(s) URL";
        }
        if (uri.getUserInfo() != null) {
            return "REPOCARE_MEDTRONIC_BRIDGE_URL must not contain credentials";
        }
        if (scheme.equals("http") && !LOOPBACK_HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT))) {
            return "REPOCARE_MEDTRONIC_BRIDGE_URL must use https unless it points at a loopback address";
        }
        return null;
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static Duration durationOrDefault(Duration value, Duration fallback) {
        return value == null || value.isZero() || value.isNegative() ? fallback : value;
    }

    @Override
    public String toString() {
        return "MedtronicProperties[enabled=" + enabled + ", bridgeUrl=" + bridgeUrl + ", region=" + region
                + ", countryCode=" + countryCode + ", manualCompletionEnabled=" + manualCompletionEnabled
                + ", secrets=redacted]";
    }
}
