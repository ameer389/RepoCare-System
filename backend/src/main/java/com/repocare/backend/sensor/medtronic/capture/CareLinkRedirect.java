package com.repocare.backend.sensor.medtronic.capture;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The redirect CareLink sends at the end of sign-in: {@code com.medtronic.carepartner:/sso?code=...&state=...}.
 * Holds the authorization code, so it is never logged; {@link #toString()} is redacted.
 */
record CareLinkRedirect(String code, String state, boolean error) {

    static final String SCHEME = "com.medtronic.carepartner";
    private static final String PREFIX = SCHEME + ":/sso";
    private static final int MAX_LENGTH = 8192;
    private static final int MAX_VALUE_LENGTH = 2048;

    static boolean looksLikeRedirect(String url) {
        return url != null && url.startsWith(PREFIX);
    }

    /** The redirect's code and state, an error redirect, or empty when the URL is not a usable redirect. */
    static Optional<CareLinkRedirect> parse(String url) {
        if (!looksLikeRedirect(url) || url.length() > MAX_LENGTH) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
        if (!SCHEME.equals(uri.getScheme()) || !"/sso".equals(uri.getPath())) {
            return Optional.empty();
        }
        Map<String, String> query = query(uri.getRawQuery());
        if (query == null) {
            return Optional.empty();
        }
        String state = query.get("state");
        if (state == null || state.isEmpty() || state.length() > MAX_VALUE_LENGTH) {
            return Optional.empty();
        }
        if (query.containsKey("error")) {
            return Optional.of(new CareLinkRedirect(null, state, true));
        }
        String code = query.get("code");
        if (code == null || code.isEmpty() || code.length() > MAX_VALUE_LENGTH) {
            return Optional.empty();
        }
        return Optional.of(new CareLinkRedirect(code, state, false));
    }

    /** The {@code state} query parameter of the sign-in page URL this flow opened. */
    static Optional<String> stateOf(String authorizationUrl) {
        try {
            Map<String, String> query = query(URI.create(authorizationUrl).getRawQuery());
            return Optional.ofNullable(query == null ? null : query.get("state")).filter(s -> !s.isEmpty());
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    // Null when a parameter repeats: an ambiguous redirect is not trusted.
    private static Map<String, String> query(String raw) {
        Map<String, String> values = new HashMap<>();
        if (raw == null) {
            return values;
        }
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String key = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
            String value = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            if (values.put(key, value) != null) {
                return null;
            }
        }
        return values;
    }

    @Override
    public String toString() {
        return "CareLinkRedirect[redacted, error=" + error + "]";
    }
}
