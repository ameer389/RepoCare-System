package com.repocare.backend.sensor.medtronic.bridge;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Typed client for the internal CareLink Bridge API ({@code shared/api-contracts/carelink-bridge.md}).
 *
 * <p>Authenticates with the shared secret in {@code X-Bridge-Token} — never with a Firebase token, which the bridge
 * neither needs nor accepts. Does not retry: the bridge already retries CareLink with a status-aware policy, and a
 * second retry layer could refresh (and rotate) tokens twice. Bodies are never logged.
 */
public class CareLinkBridgeClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(CareLinkBridgeClient.class);
    public static final String TOKEN_HEADER = "X-Bridge-Token";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    /** {@code restClient} must already carry the bridge base URL, timeouts and the {@value #TOKEN_HEADER} header. */
    public CareLinkBridgeClient(RestClient restClient, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    public AuthorizeUrl authorizeUrl(String challenge, String state, String region) {
        return post("authorize-url", "/carelink/authorize-url", new AuthorizeUrlRequest(challenge, state, region),
                AuthorizeUrl.class);
    }

    public CareLinkSession exchange(String code, String verifier, String region) {
        SessionResponse response = post("exchange", "/carelink/exchange",
                new ExchangeRequest(code, verifier, region), SessionResponse.class);
        return requireComplete(response == null ? null : response.session());
    }

    public CareLinkSyncResult sync(String username, CareLinkSession session, String region, String countryCode,
            Integer sgvLimit) {
        CareLinkSyncResult result = post("sync", "/carelink/sync",
                new SyncRequest(username, session, region, countryCode, sgvLimit), CareLinkSyncResult.class);
        if (result == null || (result.sessionRefreshed() && (result.session() == null || !result.session().isComplete()))) {
            throw CareLinkBridgeException.malformed(200);
        }
        return result;
    }

    public CareLinkSession refresh(CareLinkSession session) {
        SessionResponse response = post("refresh", "/carelink/refresh", new RefreshRequest(session),
                SessionResponse.class);
        return requireComplete(response == null ? null : response.session());
    }

    private <T> T post(String operation, String path, Object body, Class<T> responseType) {
        return call(operation, () -> restClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(responseType));
    }

    private <T> T call(String operation, Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException exception) {
            CareLinkBridgeException failure = classify(exception);
            LOGGER.warn("CareLink bridge {} failed: kind={} status={} code={}", operation, failure.kind(),
                    failure.httpStatus(), failure.code());
            throw failure;
        } catch (ResourceAccessException exception) {
            // Connection refused, DNS, or read timeout. Never echo the cause: it can contain the URL.
            LOGGER.warn("CareLink bridge {} unavailable: {}", operation, exception.getClass().getSimpleName());
            throw CareLinkBridgeException.unavailable();
        } catch (RestClientException exception) {
            LOGGER.warn("CareLink bridge {} returned an unreadable response", operation);
            throw CareLinkBridgeException.malformed(0);
        }
    }

    private CareLinkBridgeException classify(RestClientResponseException exception) {
        int status = exception.getStatusCode().value();
        JsonNode body;
        try {
            body = objectMapper.readTree(exception.getResponseBodyAsString());
        } catch (Exception ignored) {
            body = null;
        }
        JsonNode error = body == null ? null : body.path("error");
        String code = error != null && error.path("code").isTextual() ? error.path("code").asText() : "HTTP_" + status;

        if (status == 401) {
            return new CareLinkBridgeException(CareLinkBridgeException.Kind.BRIDGE_AUTH_REJECTED, status, code,
                    false, false, null);
        }
        if (status >= 400 && status < 500) {
            return new CareLinkBridgeException(CareLinkBridgeException.Kind.BAD_REQUEST, status, code, false, false,
                    null);
        }
        if (error == null || !code.startsWith("CARELINK_")) {
            return status >= 500 ? CareLinkBridgeException.unavailable() : CareLinkBridgeException.malformed(status);
        }
        CareLinkSession refreshed = null;
        JsonNode session = body.path("session");
        if (body.path("sessionRefreshed").asBoolean(false) && session.isObject()) {
            try {
                CareLinkSession candidate = objectMapper.treeToValue(session, CareLinkSession.class);
                refreshed = candidate != null && candidate.isComplete() ? candidate : null;
            } catch (Exception ignored) {
                refreshed = null;
            }
        }
        return new CareLinkBridgeException(CareLinkBridgeException.Kind.CARELINK, status, code,
                error.path("retryable").asBoolean(false), error.path("requiresReauth").asBoolean(false), refreshed);
    }

    private static CareLinkSession requireComplete(CareLinkSession session) {
        if (session == null || !session.isComplete()) {
            throw CareLinkBridgeException.malformed(200);
        }
        return session;
    }

    // ---- wire types ------------------------------------------------------------------------------------------

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record AuthorizeUrlRequest(String challenge, String state, String region) {

        @Override
        public String toString() {
            return "AuthorizeUrlRequest[redacted]";
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ExchangeRequest(String code, String verifier, String region) {

        @Override
        public String toString() {
            return "ExchangeRequest[redacted]";
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SyncRequest(String username, CareLinkSession session, String region, String countryCode, Integer sgvLimit) {

        @Override
        public String toString() {
            return "SyncRequest[redacted]";
        }
    }

    record RefreshRequest(CareLinkSession session) {

        @Override
        public String toString() {
            return "RefreshRequest[redacted]";
        }
    }

    record SessionResponse(CareLinkSession session) {
    }

    /** The Medtronic login URL (contains the OAuth state — never log it) and the native redirect scheme. */
    public record AuthorizeUrl(String authorizeUrl, String redirectScheme) {

        @Override
        public String toString() {
            return "AuthorizeUrl[redacted]";
        }
    }
}
