package com.repocare.backend.sensor.googlehealth;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.time.Instant;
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
            String lastSync = device.path("lastSyncTime").asText("");
            devices.add(new PairedDevice(
                    textOrNull(device.path("name")),
                    textOrNull(device.path("deviceType")),
                    battery.isMissingNode() || battery.isNull() ? null : battery.asInt(),
                    lastSync.isBlank() ? null : Instant.parse(lastSync)));
        }
        return devices;
    }

    JsonNode get(String accessToken, String path, Map<String, String> query, String operation) {
        URI uri = uri(path, query);
        String body = http.execute(operation, () -> restClient.get()
                .uri(uri)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(String.class));
        return http.readTree(body);
    }

    JsonNode post(String accessToken, String path, Object requestBody, String operation) {
        URI uri = uri(path, Map.of());
        String body = http.execute(operation, () -> restClient.post()
                .uri(uri)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .body(String.class));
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

    private static String textOrNull(JsonNode node) {
        String value = node.asText("");
        return value.isBlank() ? null : value;
    }

    public record Identity(String healthUserId, String legacyUserId) {
    }


    public record PairedDevice(String displayName, String deviceType, Integer batteryLevel, Instant lastSyncTime) {
    }
}
