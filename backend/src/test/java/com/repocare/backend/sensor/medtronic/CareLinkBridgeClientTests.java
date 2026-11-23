package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSyncResult;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CareLinkBridgeClientTests {

    private static final String BASE = "http://127.0.0.1:4100";
    private static final String SESSION_JSON = """
            {"access_token":"access-A","refresh_token":"refresh-A","client_id":"synthetic-client",
             "token_url":"https://carelink-login.minimed.eu/oauth/token","scope":"openid","audience":"aud"}""";

    private MockRestServiceServer server;
    private CareLinkBridgeClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(BASE)
                .defaultHeader(CareLinkBridgeClient.TOKEN_HEADER, MedtronicTestSupport.BRIDGE_TOKEN);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CareLinkBridgeClient(builder.build(), MedtronicTestSupport.objectMapper());
    }

    // ---- request shape & internal authentication ---------------------------------------------------------------

    @Test
    void authorizeUrlSendsTheSecretAndForwardsChallengeAndState() {
        server.expect(requestTo(BASE + "/carelink/authorize-url"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(CareLinkBridgeClient.TOKEN_HEADER, MedtronicTestSupport.BRIDGE_TOKEN))
                .andExpect(headerDoesNotExist("Authorization"))
                .andExpect(jsonPath("$.challenge").value("c".repeat(43)))
                .andExpect(jsonPath("$.state").value("s".repeat(43)))
                .andExpect(jsonPath("$.region").value("EU"))
                .andRespond(withSuccess("""
                        {"authorizeUrl":"https://carelink-login.minimed.eu/authorize?state=x","redirectScheme":"com.medtronic.carepartner"}""",
                        MediaType.APPLICATION_JSON));

        CareLinkBridgeClient.AuthorizeUrl result = client.authorizeUrl("c".repeat(43), "s".repeat(43), "EU");

        assertThat(result.authorizeUrl()).startsWith("https://carelink-login.minimed.eu/authorize");
        assertThat(result.redirectScheme()).isEqualTo("com.medtronic.carepartner");
        server.verify();
    }

    @Test
    void exchangeReturnsTheCompleteSession() {
        server.expect(requestTo(BASE + "/carelink/exchange"))
                .andExpect(jsonPath("$.code").value("syn-code"))
                .andExpect(jsonPath("$.verifier").value("v".repeat(64)))
                .andRespond(withSuccess("{\"session\":" + SESSION_JSON + "}", MediaType.APPLICATION_JSON));

        CareLinkSession session = client.exchange("syn-code", "v".repeat(64), "EU");

        assertThat(session.isComplete()).isTrue();
        assertThat(session.refreshToken()).isEqualTo("refresh-A");
        assertThat(session.audience()).isEqualTo("aud");
    }

    @Test
    void syncSendsSnakeCaseSessionAndOmitsAbsentOptionalFields() {
        CareLinkSession withoutOptional = new CareLinkSession("access-A", "refresh-A", "client",
                "https://carelink-login.minimed.eu/oauth/token", null, null);
        server.expect(requestTo(BASE + "/carelink/sync"))
                .andExpect(jsonPath("$.username").value("carelink.user"))
                .andExpect(jsonPath("$.session.access_token").value("access-A"))
                .andExpect(jsonPath("$.session.refresh_token").value("refresh-A"))
                .andExpect(jsonPath("$.session.token_url").exists())
                .andExpect(jsonPath("$.session.scope").doesNotExist())
                .andExpect(jsonPath("$.sgvLimit").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andRespond(withSuccess("""
                        {"readings":[{"source":"medtronic_carelink","sgv":120,"direction":"Flat",
                          "recordedAt":"2026-11-21T09:55:00.000Z","sourceRecordId":"sg-1795168500000"}],
                         "readingCount":1,"session":null,"sessionRefreshed":false,"deviceFamily":"NGP_BLE",
                         "sensorState":"OK","lastDeviceUpdateAt":"2026-11-21T09:59:00.000Z","upstreamStale":false,
                         "fetchedAt":"2026-11-21T10:00:00.000Z"}""", MediaType.APPLICATION_JSON));

        CareLinkSyncResult result = client.sync("carelink.user", withoutOptional, "EU", "sa", null);

        assertThat(result.readings()).hasSize(1);
        assertThat(result.readings().get(0).sgv()).isEqualTo(120);
        assertThat(result.readings().get(0).recordedAt()).isEqualTo(Instant.parse("2026-11-21T09:55:00Z"));
        assertThat(result.sessionRefreshed()).isFalse();
        assertThat(result.session()).isNull();
    }

    @Test
    void syncReturnsTheRefreshedSession() {
        server.expect(requestTo(BASE + "/carelink/sync")).andRespond(withSuccess(
                "{\"readings\":[],\"sessionRefreshed\":true,\"session\":" + SESSION_JSON + ",\"upstreamStale\":false}",
                MediaType.APPLICATION_JSON));

        CareLinkSyncResult result = client.sync("u", MedtronicTestSupport.session("old"), "EU", "sa", 288);

        assertThat(result.sessionRefreshed()).isTrue();
        assertThat(result.session().refreshToken()).isEqualTo("refresh-A");
    }

    @Test
    void aRefreshedFlagWithoutACompleteSessionIsMalformed() {
        server.expect(requestTo(BASE + "/carelink/sync")).andRespond(withSuccess(
                "{\"readings\":[],\"sessionRefreshed\":true,\"session\":{\"access_token\":\"only\"}}",
                MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.sync("u", MedtronicTestSupport.session("old"), "EU", "sa", null))
                .isInstanceOfSatisfying(CareLinkBridgeException.class,
                        e -> assertThat(e.kind()).isEqualTo(CareLinkBridgeException.Kind.MALFORMED_RESPONSE));
    }

    @Test
    void refreshReturnsTheUpdatedSession() {
        server.expect(requestTo(BASE + "/carelink/refresh"))
                .andExpect(jsonPath("$.session.refresh_token").value("refresh-old"))
                .andRespond(withSuccess("{\"session\":" + SESSION_JSON + "}", MediaType.APPLICATION_JSON));

        assertThat(client.refresh(MedtronicTestSupport.session("old")).refreshToken()).isEqualTo("refresh-A");
    }

    // ---- failure classification --------------------------------------------------------------------------------

    @Test
    void bridge401IsAMisconfigurationNotAReauth() {
        server.expect(requestTo(BASE + "/carelink/refresh")).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"code\":\"BRIDGE_UNAUTHORIZED\",\"message\":\"x\"}}"));

        assertThatThrownBy(() -> client.refresh(MedtronicTestSupport.session("A")))
                .isInstanceOfSatisfying(CareLinkBridgeException.class, e -> {
                    assertThat(e.kind()).isEqualTo(CareLinkBridgeException.Kind.BRIDGE_AUTH_REJECTED);
                    assertThat(e.requiresReauth()).isFalse();
                    assertThat(e.retryable()).isFalse();
                });
    }

    @Test
    void bridgeValidationErrorIsBadRequest() {
        server.expect(requestTo(BASE + "/carelink/sync")).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"code\":\"BRIDGE_INVALID_REQUEST\",\"issues\":[\"username: is required\"]}}"));

        assertThatThrownBy(() -> client.sync("u", MedtronicTestSupport.session("A"), "EU", "sa", null))
                .isInstanceOfSatisfying(CareLinkBridgeException.class, e -> {
                    assertThat(e.kind()).isEqualTo(CareLinkBridgeException.Kind.BAD_REQUEST);
                    assertThat(e.code()).isEqualTo("BRIDGE_INVALID_REQUEST");
                });
    }

    @Test
    void careLinkReauthIsFlagged() {
        server.expect(requestTo(BASE + "/carelink/sync")).andRespond(withStatus(HttpStatus.BAD_GATEWAY)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"error":{"code":"CARELINK_REAUTH_REQUIRED","message":"m","retryable":false,"requiresReauth":true},
                         "sessionRefreshed":false,"session":null}"""));

        assertThatThrownBy(() -> client.sync("u", MedtronicTestSupport.session("A"), "EU", "sa", null))
                .isInstanceOfSatisfying(CareLinkBridgeException.class, e -> {
                    assertThat(e.kind()).isEqualTo(CareLinkBridgeException.Kind.CARELINK);
                    assertThat(e.requiresReauth()).isTrue();
                    assertThat(e.refreshedSession()).isNull();
                });
    }

    @Test
    void aFailureAfterRefreshStillCarriesTheNewSession() {
        server.expect(requestTo(BASE + "/carelink/sync")).andRespond(withStatus(HttpStatus.BAD_GATEWAY)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"code\":\"CARELINK_BAD_RESPONSE\",\"retryable\":true,\"requiresReauth\":false},"
                        + "\"sessionRefreshed\":true,\"session\":" + SESSION_JSON + "}"));

        assertThatThrownBy(() -> client.sync("u", MedtronicTestSupport.session("old"), "EU", "sa", null))
                .isInstanceOfSatisfying(CareLinkBridgeException.class, e -> {
                    assertThat(e.retryable()).isTrue();
                    assertThat(e.refreshedSession().refreshToken()).isEqualTo("refresh-A");
                    assertThat(e.getMessage()).doesNotContain("refresh-A", "access-A");
                });
    }

    @Test
    void authCodeRejectionIsRecognised() {
        server.expect(requestTo(BASE + "/carelink/exchange")).andRespond(withStatus(HttpStatus.BAD_GATEWAY)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"code\":\"CARELINK_AUTH_CODE_REJECTED\",\"retryable\":false,\"requiresReauth\":false},"
                        + "\"sessionRefreshed\":false,\"session\":null}"));

        assertThatThrownBy(() -> client.exchange("c", "v".repeat(64), "EU"))
                .isInstanceOfSatisfying(CareLinkBridgeException.class,
                        e -> assertThat(e.isAuthCodeRejected()).isTrue());
    }

    @Test
    void aNonJson5xxIsUnavailable() {
        server.expect(requestTo(BASE + "/carelink/refresh"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("<html>proxy error</html>"));

        assertThatThrownBy(() -> client.refresh(MedtronicTestSupport.session("A")))
                .isInstanceOfSatisfying(CareLinkBridgeException.class,
                        e -> assertThat(e.kind()).isEqualTo(CareLinkBridgeException.Kind.UNAVAILABLE));
    }

    @Test
    void aSocketTimeoutIsUnavailableAndRetryable() {
        server.expect(requestTo(BASE + "/carelink/sync")).andRespond(request -> {
            throw new SocketTimeoutException("Read timed out");
        });

        assertThatThrownBy(() -> client.sync("u", MedtronicTestSupport.session("A"), "EU", "sa", null))
                .isInstanceOfSatisfying(CareLinkBridgeException.class, e -> {
                    assertThat(e.kind()).isEqualTo(CareLinkBridgeException.Kind.UNAVAILABLE);
                    assertThat(e.retryable()).isTrue();
                    assertThat(e.requiresReauth()).isFalse();
                });
    }

    @Test
    void anIncompleteExchangeSessionIsRejected() {
        server.expect(requestTo(BASE + "/carelink/exchange"))
                .andRespond(withSuccess("{\"session\":{\"access_token\":\"a\"}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.exchange("c", "v".repeat(64), "EU"))
                .isInstanceOfSatisfying(CareLinkBridgeException.class,
                        e -> assertThat(e.kind()).isEqualTo(CareLinkBridgeException.Kind.MALFORMED_RESPONSE));
    }

    // ---- production wiring over a real loopback socket ---------------------------------------------------------

    @Test
    void productionClientSendsTheSecretAndEnforcesTheReadTimeout() throws Exception {
        AtomicReference<String> seenToken = new AtomicReference<>();
        AtomicReference<String> seenContentType = new AtomicReference<>();
        HttpServer stub = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        stub.createContext("/carelink/refresh", exchange -> {
            seenToken.set(exchange.getRequestHeaders().getFirst(CareLinkBridgeClient.TOKEN_HEADER));
            seenContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            byte[] body = ("{\"session\":" + SESSION_JSON + "}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        stub.createContext("/carelink/sync", exchange -> {
            try {
                Thread.sleep(3_000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        stub.start();
        try {
            String url = "http://127.0.0.1:" + stub.getAddress().getPort();
            MedtronicProperties properties = new MedtronicProperties(true, url, MedtronicTestSupport.BRIDGE_TOKEN,
                    MedtronicTestSupport.KEY_ONE, "m1", "EU", "sa", null, Duration.ofSeconds(2),
                    Duration.ofMillis(500), false);
            CareLinkBridgeClient real = new CareLinkBridgeClient(
                    MedtronicConfiguration.bridgeRestClient(RestClient.builder(), properties),
                    MedtronicTestSupport.objectMapper());

            assertThat(real.refresh(MedtronicTestSupport.session("old")).refreshToken()).isEqualTo("refresh-A");
            assertThat(seenToken.get()).isEqualTo(MedtronicTestSupport.BRIDGE_TOKEN);
            assertThat(seenContentType.get()).startsWith("application/json");

            long started = System.nanoTime();
            assertThatThrownBy(() -> real.sync("u", MedtronicTestSupport.session("A"), "EU", "sa", null))
                    .isInstanceOfSatisfying(CareLinkBridgeException.class,
                            e -> assertThat(e.kind()).isEqualTo(CareLinkBridgeException.Kind.UNAVAILABLE));
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(2_500));
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void anUnreachableBridgeIsUnavailable() {
        MedtronicProperties properties = new MedtronicProperties(true, "http://127.0.0.1:1",
                MedtronicTestSupport.BRIDGE_TOKEN, MedtronicTestSupport.KEY_ONE, "m1", "EU", "sa", null,
                Duration.ofSeconds(1), Duration.ofSeconds(1), false);
        CareLinkBridgeClient real = new CareLinkBridgeClient(
                MedtronicConfiguration.bridgeRestClient(RestClient.builder(), properties),
                MedtronicTestSupport.objectMapper());

        assertThatThrownBy(() -> real.refresh(MedtronicTestSupport.session("A")))
                .isInstanceOfSatisfying(CareLinkBridgeException.class,
                        e -> assertThat(e.kind()).isEqualTo(CareLinkBridgeException.Kind.UNAVAILABLE));
    }

    @Test
    void theSessionSerializesToExactlyTheBridgeSchema() throws Exception {
        // The bridge rejects unknown session keys, so nothing beyond these six may ever be sent.
        var json = MedtronicTestSupport.objectMapper().valueToTree(MedtronicTestSupport.session("A"));
        java.util.List<String> keys = new java.util.ArrayList<>();
        json.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder("access_token", "refresh_token", "client_id", "token_url",
                "scope", "audience");
    }

    @Test
    void theAuthorizeUrlRecordNeverPrintsTheState() {
        assertThat(new CareLinkBridgeClient.AuthorizeUrl("https://x/authorize?state=secret", "s").toString())
                .doesNotContain("secret");
    }
}
