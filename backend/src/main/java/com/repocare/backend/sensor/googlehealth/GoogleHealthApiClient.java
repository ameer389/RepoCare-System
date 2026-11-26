package com.repocare.backend.sensor.googlehealth;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Read-only calls to the Google Health API v4 ({@code https://health.googleapis.com/v4}).
 */
public class GoogleHealthApiClient {

    /** Safety cap on pages per request window; windows are sized so this is never reached in practice. */
    static final int MAX_PAGES = 50;
    public static final String CALL_BUDGET_EXHAUSTED = "CALL_BUDGET_EXHAUSTED";
    /** The current chunk reached its time limit (GH-3): not a failure, the metric resumes on the next sync. */
    public static final String TIME_BUDGET_EXHAUSTED = "TIME_BUDGET_EXHAUSTED";

    private final RestClient restClient;
    private final GoogleHealthHttp http;
    private final String apiBaseUri;

    GoogleHealthApiClient(RestClient restClient, GoogleHealthHttp http, String apiBaseUri) {
        this.restClient = restClient;
        this.http = http;
        this.apiBaseUri = apiBaseUri.endsWith("/") ? apiBaseUri.substring(0, apiBaseUri.length() - 1) : apiBaseUri;
    }

    /** {@code GET /users/me/identity}. Fails with {@code ACCOUNT_NOT_LINKED} if Google Health is not set up. */
    public Identity identity(String accessToken) {
        JsonNode body = get(accessToken, "/users/me/identity", Map.of(), "identity");
        String healthUserId = body.path("healthUserId").asText("");
        if (healthUserId.isBlank()) {
            throw new GoogleHealthApiException(502, "MISSING_HEALTH_USER_ID");
        }
        String legacyUserId = body.path("legacyUserId").asText("");
        return new Identity(healthUserId, legacyUserId.isBlank() ? null : legacyUserId);
    }

    /** {@code GET /users/me/pairedDevices}: wearables with battery and last device sync. */
    public List<PairedDevice> pairedDevices(String accessToken) {
        JsonNode body = get(accessToken, "/users/me/pairedDevices", Map.of(), "paired devices");
        List<PairedDevice> devices = new ArrayList<>();
        for (JsonNode device : body.path("pairedDevices")) {
            JsonNode battery = device.path("batteryLevel");
            devices.add(new PairedDevice(
                    textOrNull(device.path("name")),
                    textOrNull(device.path("deviceType")),
                    battery.isMissingNode() || battery.isNull() ? null : battery.asInt(),
                    instantOrNull(device.path("lastSyncTime").asText(""))));
        }
        return devices;
    }

    /**
     * {@code GET /users/me/dataTypes/{dataType}/dataPoints} (raw records) or {@code :reconcile} (merged, de-duplicated),
     * following {@code nextPageToken}. {@code sourceFamily} is a family name such as {@code google-wearables}, or null.
     */
    public List<JsonNode> listDataPoints(
            String accessToken,
            String dataType,
            String filter,
            String sourceFamily,
            boolean reconcile,
            int pageSize,
            CallCounter calls
    ) {
        String path = "/users/me/dataTypes/" + dataType + "/dataPoints" + (reconcile ? ":reconcile" : "");
        List<JsonNode> points = new ArrayList<>();
        String pageToken = null;
        int pages = 0;
        do {
            Map<String, String> query = new LinkedHashMap<>();
            query.put("filter", filter);
            query.put("pageSize", Integer.toString(pageSize));
            query.put("pageToken", pageToken);
            query.put("dataSourceFamily", familyResource(sourceFamily));
            calls.increment();
            JsonNode body = get(accessToken, path, query, reconcile ? "reconcile " + dataType : "list " + dataType,
                    calls.deadline());
            body.path("dataPoints").forEach(points::add);
            pageToken = textOrNull(body.path("nextPageToken"));
            pages++;
        } while (pageToken != null && pages < MAX_PAGES);
        if (pageToken != null) {
            throw new GoogleHealthApiException(507, "PAGE_LIMIT_EXCEEDED");
        }
        return points;
    }

    /**
     * {@code POST /users/me/dataTypes/{dataType}/dataPoints:dailyRollUp} over civil dates {@code [start, end)}.
     */
    public List<JsonNode> dailyRollUp(
            String accessToken,
            String dataType,
            LocalDate start,
            LocalDate endExclusive,
            String sourceFamily,
            int pageSize,
            CallCounter calls
    ) {
        String path = "/users/me/dataTypes/" + dataType + "/dataPoints:dailyRollUp";
        List<JsonNode> points = new ArrayList<>();
        String pageToken = null;
        int pages = 0;
        do {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("range", Map.of("start", civilDate(start), "end", civilDate(endExclusive)));
            body.put("windowSizeDays", 1);
            body.put("pageSize", pageSize);
            if (pageToken != null) {
                body.put("pageToken", pageToken);
            }
            String family = familyResource(sourceFamily);
            if (family != null) {
                body.put("dataSourceFamily", family);
            }
            calls.increment();
            JsonNode response = post(accessToken, path, body, "dailyRollUp " + dataType, calls.deadline());
            response.path("rollupDataPoints").forEach(points::add);
            pageToken = textOrNull(response.path("nextPageToken"));
            pages++;
        } while (pageToken != null && pages < MAX_PAGES);
        return points;
    }

    private static Map<String, Object> civilDate(LocalDate date) {
        // google.type.Date: no leading zeros (numbers, not strings).
        return Map.of("date", Map.of("year", date.getYear(), "month", date.getMonthValue(), "day", date.getDayOfMonth()));
    }

    private static String familyResource(String sourceFamily) {
        return sourceFamily == null ? null : "users/me/dataSourceFamilies/" + sourceFamily;
    }

    JsonNode get(String accessToken, String path, Map<String, String> query, String operation) {
        return get(accessToken, path, query, operation, null);
    }

    JsonNode get(String accessToken, String path, Map<String, String> query, String operation, Instant deadline) {
        URI uri = uri(path, query);
        String body = http.execute(operation, () -> restClient.get()
                .uri(uri)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(String.class), deadline);
        return http.readTree(body);
    }

    JsonNode post(String accessToken, String path, Object requestBody, String operation, Instant deadline) {
        URI uri = uri(path, Map.of());
        String body = http.execute(operation, () -> restClient.post()
                .uri(uri)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .body(String.class), deadline);
        return http.readTree(body);
    }

    private URI uri(String path, Map<String, String> query) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(apiBaseUri + path);
        Map<String, String> variables = new LinkedHashMap<>();
        int index = 0;
        for (Map.Entry<String, String> entry : query.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            String variable = "q" + index++;
            builder.queryParam(entry.getKey(), "{" + variable + "}");
            variables.put(variable, entry.getValue());
        }
        // Template variables are strictly encoded, so filters with quotes, spaces, and operators are safe.
        return builder.encode().buildAndExpand(variables).toUri();
    }

    /** GH-6: paired-device metadata is optional; an unreadable time is {@code null}, never a failed sync. */
    static Instant instantOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private static String textOrNull(JsonNode node) {
        String value = node.asText("");
        return value.isBlank() ? null : value;
    }

    public record Identity(String healthUserId, String legacyUserId) {
    }

    /**
     * Counts API calls in one synchronization so it stays well under the 300 requests/user/minute quota, and carries
     * the current chunk's time limit (GH-3): no page is requested, and no retry started, at or after it.
     */
    public static final class CallCounter {

        private final int limit;
        private final Clock clock;
        private int count;
        private Instant deadline;

        public CallCounter(int limit) {
            this(limit, Clock.systemUTC());
        }

        public CallCounter(int limit, Clock clock) {
            this.limit = limit;
            this.clock = clock;
        }

        void increment() {
            if (count >= limit) {
                throw new GoogleHealthApiException(429, CALL_BUDGET_EXHAUSTED);
            }
            if (deadline != null && !clock.instant().isBefore(deadline)) {
                throw new GoogleHealthApiException(429, TIME_BUDGET_EXHAUSTED);
            }
            count++;
        }

        /** Sets the time limit for the calls that follow; {@code null} removes it. */
        public void limitUntil(Instant deadline) {
            this.deadline = deadline;
        }

        public Instant deadline() {
            return deadline;
        }

        public int count() {
            return count;
        }

        public boolean exhausted() {
            return count >= limit;
        }
    }

    public record PairedDevice(String displayName, String deviceType, Integer batteryLevel, Instant lastSyncTime) {
    }
}
