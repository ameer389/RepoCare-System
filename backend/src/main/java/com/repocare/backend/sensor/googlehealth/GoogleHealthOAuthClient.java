package com.repocare.backend.sensor.googlehealth;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Google OAuth 2.0 token endpoint calls for the web-server flow: code exchange, refresh, and revocation.
 */
public class GoogleHealthOAuthClient {

    private final RestClient restClient;
    private final GoogleHealthHttp http;
    private final GoogleHealthProperties properties;

    GoogleHealthOAuthClient(RestClient restClient, GoogleHealthHttp http, GoogleHealthProperties properties) {
        this.restClient = restClient;
        this.http = http;
        this.properties = properties;
    }

    public Tokens exchangeCode(String code, String codeVerifier) {
        MultiValueMap<String, String> form = baseForm();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", properties.redirectUri());
        if (codeVerifier != null) {
            form.add("code_verifier", codeVerifier);
        }
        return toTokens(postForm(properties.tokenUri(), form, "token exchange"));
    }

    public Tokens refresh(String refreshToken) {
        MultiValueMap<String, String> form = baseForm();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        return toTokens(postForm(properties.tokenUri(), form, "token refresh"));
    }

    public void revoke(String token) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("token", token);
        postForm(properties.revokeUri(), form, "token revocation");
    }

    private MultiValueMap<String, String> baseForm() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", properties.clientId());
        form.add("client_secret", properties.clientSecret());
        return form;
    }

    private JsonNode postForm(String uri, MultiValueMap<String, String> form, String operation) {
        String body = http.execute(operation, () -> restClient.post()
                .uri(uri)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .body(form)
                .retrieve()
                .body(String.class));
        return http.readTree(body);
    }

    private Tokens toTokens(JsonNode node) {
        String accessToken = node.path("access_token").asText("");
        if (accessToken.isBlank()) {
            throw new GoogleHealthApiException(502, "MISSING_ACCESS_TOKEN");
        }
        String refreshToken = node.path("refresh_token").asText("");
        return new Tokens(
                accessToken,
                refreshToken.isBlank() ? null : refreshToken,
                node.path("expires_in").asLong(0),
                node.path("scope").asText(""));
    }

    /** Short-lived OAuth result. Never logged or persisted unencrypted. */
    public record Tokens(String accessToken, String refreshToken, long expiresInSeconds, String scope) {

        @Override
        public String toString() {
            return "Tokens[redacted]";
        }
    }
}
