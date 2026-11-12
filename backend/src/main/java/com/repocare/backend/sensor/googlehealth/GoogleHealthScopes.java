package com.repocare.backend.sensor.googlehealth;

import java.util.Arrays;
import java.util.List;

/**
 * The three core read-only scopes approved for v1 (design G3).
 */
public final class GoogleHealthScopes {

    public static final String PROVIDER = "GOOGLE_HEALTH";

    private static final String PREFIX = "https://www.googleapis.com/auth/googlehealth.";

    public static final String ACTIVITY_AND_FITNESS = PREFIX + "activity_and_fitness.readonly";
    public static final String HEALTH_METRICS = PREFIX + "health_metrics_and_measurements.readonly";
    public static final String SLEEP = PREFIX + "sleep.readonly";

    public static final List<String> REQUESTED = List.of(ACTIVITY_AND_FITNESS, HEALTH_METRICS, SLEEP);

    private GoogleHealthScopes() {
    }

    /** Returns the requested scopes the user actually granted, in request order. */
    public static List<String> grantedFrom(String scopeParameter) {
        if (scopeParameter == null || scopeParameter.isBlank()) {
            return List.of();
        }
        List<String> granted = Arrays.asList(scopeParameter.trim().split("\\s+"));
        return REQUESTED.stream().filter(granted::contains).toList();
    }
}
