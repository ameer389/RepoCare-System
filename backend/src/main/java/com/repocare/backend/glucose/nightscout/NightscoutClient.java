package com.repocare.backend.glucose.nightscout;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.glucose.nightscout.NightscoutException.Kind;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Read-only Nightscout API client (API v3, with the documented v2 token exchange).
 *
 * <ul>
 *   <li>{@link #exchangeToken}: {@code GET /api/v2/authorization/request/{accessKey}} returns a short-lived JWT; all
 *       API v3 reads then send it as {@code Authorization: Bearer}. The access key is in that one path only, on the
 *       backend's HTTPS hop, and never logged.</li>
 *   <li>{@link #checkApi}: {@code GET /api/v3/version} (public) must report API version 3.</li>
 *   <li>{@link #checkPermissions}: {@code GET /api/v3/status} lists the key's permissions per collection; entries and
 *       treatments must be readable, and NO collection may be writable (a read-only key is required).</li>
 *   <li>{@link #history}: {@code GET /api/v3/{collection}/history/{lastModified}?limit=n} returns documents whose
 *       server modification time is STRICTLY greater than {@code lastModified} (epoch ms), oldest change first,
 *       including deleted documents ({@code isValid = false}).</li>
 * </ul>
 */
public class NightscoutClient {

    public static final String ENTRIES = "entries";
    public static final String TREATMENTS = "treatments";

    private static final Pattern ACCESS_KEY = Pattern.compile("[A-Za-z0-9_-]{8,180}");
    private static final Pattern JWT = Pattern.compile("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");
    private static final int MAX_JWT = 8192;

    private final NightscoutTransport transport;
    private final ObjectMapper json;

    public NightscoutClient(NightscoutTransport transport, ObjectMapper json) {
        this.transport = transport;
        this.json = json;
    }

    /** Rejects anything that is not a subject token by itself ({@link Kind#INVALID_ACCESS_KEY}). */
    public static void checkAccessKeyFormat(String accessKey) {
        if (accessKey == null || !ACCESS_KEY.matcher(accessKey).matches()) {
            throw new NightscoutException(Kind.INVALID_ACCESS_KEY);
        }
    }

    public String exchangeToken(NightscoutSite site, String accessKey) {
        checkAccessKeyFormat(accessKey);
        JsonNode body = object(call(site, "/api/v2/authorization/request/" + accessKey, null));
        String token = body.path("token").asText("");
        if (token.length() > MAX_JWT || !JWT.matcher(token).matches()) {
            throw new NightscoutException(Kind.UPSTREAM_UNAVAILABLE);
        }
        return token;
    }

    public void checkApi(NightscoutSite site) {
        NightscoutTransport.Response response = send(site, "/api/v3/version", null);
        if (response.status() == 404) {
            throw new NightscoutException(Kind.UNSUPPORTED_SERVER);
        }
        JsonNode result = envelope(object(checked(response))).path("result");
        String apiVersion = result.path("apiVersion").asText("");
        if (!apiVersion.startsWith("3.")) {
            throw new NightscoutException(Kind.UNSUPPORTED_SERVER);
        }
    }

    public void checkPermissions(NightscoutSite site, String jwt) {
        JsonNode permissions = envelope(object(call(site, "/api/v3/status", jwt))).path("result").path("apiPermissions");
        if (!permissions.isObject()) {
            throw new NightscoutException(Kind.UNSUPPORTED_SERVER);
        }
        for (Map.Entry<String, JsonNode> entry : (Iterable<Map.Entry<String, JsonNode>>) permissions::fields) {
            String value = entry.getValue().asText("").toLowerCase(Locale.ROOT);
            if (value.contains("c") || value.contains("u") || value.contains("d")) {
                throw new NightscoutException(Kind.ACCESS_KEY_NOT_READ_ONLY);
            }
        }
        if (!permissions.path(ENTRIES).asText("").contains("r")
                || !permissions.path(TREATMENTS).asText("").contains("r")) {
            throw new NightscoutException(Kind.PERMISSION_MISSING);
        }
    }

    /** One history page, in the order Nightscout returned it. */
    public List<JsonNode> history(NightscoutSite site, String jwt, String collection, long lastModifiedMillis,
            int limit) {
        if (!ENTRIES.equals(collection) && !TREATMENTS.equals(collection)) {
            throw new IllegalArgumentException("Unsupported collection.");
        }
        JsonNode result = envelope(object(call(site, "/api/v3/" + collection + "/history/"
                + Math.max(0, lastModifiedMillis) + "?limit=" + limit, jwt))).path("result");
        if (!result.isArray() || result.size() > limit) {
            throw new NightscoutException(Kind.UPSTREAM_UNAVAILABLE);
        }
        List<JsonNode> rows = new ArrayList<>(result.size());
        for (JsonNode row : result) {
            if (!row.isObject()) {
                throw new NightscoutException(Kind.UPSTREAM_UNAVAILABLE);
            }
            rows.add(row);
        }
        return rows;
    }

    private NightscoutTransport.Response call(NightscoutSite site, String path, String jwt) {
        return checked(send(site, path, jwt));
    }

    private NightscoutTransport.Response send(NightscoutSite site, String path, String jwt) {
        try {
            return transport.get(site, path, jwt);
        } catch (NightscoutTransport.TransportFailure failure) {
            throw new NightscoutException(Kind.UPSTREAM_UNAVAILABLE);
        }
    }

    private static NightscoutTransport.Response checked(NightscoutTransport.Response response) {
        int status = response.status();
        if (status == 200) {
            return response;
        }
        if (status == 401 || status == 403) {
            throw new NightscoutException(Kind.ACCESS_KEY_REJECTED);
        }
        if (status == 429) {
            Long seconds = response.retryAfterSeconds();
            throw new NightscoutException(Kind.RATE_LIMITED, seconds == null ? null : Duration.ofSeconds(seconds));
        }
        // 3xx is never followed (it could point anywhere); 404, 5xx and everything else are upstream failures.
        throw new NightscoutException(Kind.UPSTREAM_UNAVAILABLE);
    }

    private JsonNode object(NightscoutTransport.Response response) {
        try {
            JsonNode node = json.readTree(response.body());
            if (node == null || !node.isObject()) {
                throw new NightscoutException(Kind.UPSTREAM_UNAVAILABLE);
            }
            return node;
        } catch (IOException invalid) {
            throw new NightscoutException(Kind.UPSTREAM_UNAVAILABLE);
        }
    }

    /** API v3 bodies carry {@code status: 200}; anything else is unexpected. */
    private static JsonNode envelope(JsonNode body) {
        if (body.path("status").asInt(-1) != 200) {
            throw new NightscoutException(Kind.UPSTREAM_UNAVAILABLE);
        }
        return body;
    }
}
