package com.repocare.backend.sensor.googlehealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GoogleHealthClientsTests {

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final List<Duration> sleeps = new ArrayList<>();
    private final GoogleHealthHttp http = new GoogleHealthHttp(new ObjectMapper(), sleeps::add);
    private final GoogleHealthProperties properties = GoogleHealthTestSupport.properties();
    private final RestClient restClient = builder.build();
    private final GoogleHealthOAuthClient oauthClient = new GoogleHealthOAuthClient(restClient, http, properties);
    private final GoogleHealthApiClient apiClient = new GoogleHealthApiClient(restClient, http, properties.apiBaseUri());

    @Test
    void codeExchangePostsFormWithVerifierAndParsesTokens() {
        server.expect(requestTo("https://oauth2.example.com/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().formDataContains(Map.of(
                        "grant_type", "authorization_code",
                        "code", "auth-code",
                        "code_verifier", "verifier",
                        "client_id", properties.clientId(),
                        "redirect_uri", properties.redirectUri())))
                .andRespond(withSuccess("""
                        {"access_token":"at","refresh_token":"rt","expires_in":3599,
                         "scope":"https://www.googleapis.com/auth/googlehealth.sleep.readonly","token_type":"Bearer"}
                        """, MediaType.APPLICATION_JSON));

        GoogleHealthOAuthClient.Tokens tokens = oauthClient.exchangeCode("auth-code", "verifier");

        assertThat(tokens.accessToken()).isEqualTo("at");
        assertThat(tokens.refreshToken()).isEqualTo("rt");
        assertThat(tokens.scope()).endsWith("sleep.readonly");
        assertThat(tokens.toString()).doesNotContain("rt").doesNotContain("at\"");
        server.verify();
    }

    @Test
    void invalidGrantIsReportedAndNotRetried() {
        server.expect(ExpectedCount.once(), requestTo("https://oauth2.example.com/token"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"invalid_grant\",\"error_description\":\"Token has been expired or revoked.\"}"));

        assertThatThrownBy(() -> oauthClient.refresh("rt"))
                .isInstanceOfSatisfying(GoogleHealthApiException.class, exception -> {
                    assertThat(exception.isInvalidGrant()).isTrue();
                    assertThat(exception.getMessage()).doesNotContain("expired or revoked");
                });
        assertThat(sleeps).isEmpty();
        server.verify();
    }

    @Test
    void identityUsesBearerTokenAndReturnsHealthUserId() {
        server.expect(requestTo("https://health.example.com/v4/users/me/identity"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(withSuccess("""
                        {"name":"users/me/identity","legacyUserId":"A1B2C3","healthUserId":"111111256096816351"}
                        """, MediaType.APPLICATION_JSON));

        var identity = apiClient.identity("access-1");

        assertThat(identity.healthUserId()).isEqualTo("111111256096816351");
        assertThat(identity.legacyUserId()).isEqualTo("A1B2C3");
    }

    @Test
    void accountNotLinkedReasonIsExtractedFromErrorDetails() {
        server.expect(requestTo("https://health.example.com/v4/users/me/identity"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body("""
                        {"error":{"code":400,"status":"FAILED_PRECONDITION",
                          "details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"ACCOUNT_NOT_LINKED"}]}}
                        """));

        assertThatThrownBy(() -> apiClient.identity("access-1"))
                .isInstanceOfSatisfying(GoogleHealthApiException.class,
                        exception -> assertThat(exception.isAccountNotLinked()).isTrue());
    }

    /** Error body returned by the live API (2026-11-12) for a camelCase filter prefix. */
    @Test
    void rejectedFilterIsClassifiedAsInvalidFilterAndNotRetried() {
        server.expect(ExpectedCount.once(), request -> { })
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body("""
                        {"error":{"code":400,"message":"Invalid data point filter: INVALID_DATA_POINT_FILTER_DATA_TYPE_RESTRICTION.",
                          "status":"INVALID_ARGUMENT",
                          "details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"INVALID_DATA_POINT_FILTER",
                            "domain":"health.googleapis.com",
                            "metadata":{"detailedReasons":"INVALID_DATA_POINT_FILTER_DATA_TYPE_RESTRICTION"}}]}}
                        """));

        assertThatThrownBy(() -> apiClient.listDataPoints("token", "heart-rate", "f", "google-wearables", false, 10,
                new GoogleHealthApiClient.CallCounter(10)))
                .isInstanceOfSatisfying(GoogleHealthApiException.class, exception -> {
                    assertThat(exception.isInvalidFilter()).isTrue();
                    assertThat(exception.isInvalidArgument()).isTrue();
                });
        assertThat(sleeps).isEmpty();
        server.verify();
    }

    @Test
    void transientFailuresAreRetriedWithBackoffAndRetryAfter() {
        server.expect(requestTo("https://health.example.com/v4/users/me/identity"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        HttpHeaders retryAfter = new HttpHeaders();
        retryAfter.add("Retry-After", "2");
        server.expect(requestTo("https://health.example.com/v4/users/me/identity"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(retryAfter));
        server.expect(requestTo("https://health.example.com/v4/users/me/identity"))
                .andRespond(withSuccess("{\"healthUserId\":\"h1\"}", MediaType.APPLICATION_JSON));

        assertThat(apiClient.identity("access-1").healthUserId()).isEqualTo("h1");
        assertThat(sleeps).hasSize(2);
        assertThat(sleeps.get(1)).isEqualTo(Duration.ofSeconds(2));
        server.verify();
    }

    @Test
    void retriesStopAfterThreeAttempts() {
        server.expect(ExpectedCount.times(3), requestTo("https://health.example.com/v4/users/me/identity"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> apiClient.identity("access-1"))
                .isInstanceOfSatisfying(GoogleHealthApiException.class,
                        exception -> assertThat(exception.httpStatus()).isEqualTo(500));
        server.verify();
    }

    @Test
    void queryParametersAreStrictlyEncoded() {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("filter", "steps.interval.start_time >= \"2026-11-01T00:00:00Z\"");
        query.put("dataSourceFamily", "users/me/dataSourceFamilies/google-wearables");
        server.expect(request -> {
            URI uri = request.getURI();
            assertThat(uri.getRawQuery()).doesNotContain(" ").doesNotContain("\"");
            assertThat(uri.getQuery()).contains("steps.interval.start_time >= \"2026-11-01T00:00:00Z\"");
        }).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        apiClient.get("token", "/users/me/dataTypes/steps/dataPoints", query, "list");
        server.verify();
    }

    @Test
    void dailyRollUpSendsCivilDatesWithoutLeadingZerosAndFamily() {
        server.expect(requestTo("https://health.example.com/v4/users/me/dataTypes/steps/dataPoints:dailyRollUp"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"range":{"start":{"date":{"year":2026,"month":11,"day":2}},
                                  "end":{"date":{"year":2026,"month":11,"day":13}}},
                         "windowSizeDays":1,"pageSize":90,
                         "dataSourceFamily":"users/me/dataSourceFamilies/google-wearables"}
                        """, true))
                .andRespond(withSuccess("{\"rollupDataPoints\":[{\"steps\":{\"countSum\":\"10\"}}]}",
                        MediaType.APPLICATION_JSON));

        var points = apiClient.dailyRollUp("token", "steps", java.time.LocalDate.parse("2026-11-02"),
                java.time.LocalDate.parse("2026-11-13"), "google-wearables", 90,
                new GoogleHealthApiClient.CallCounter(10));

        assertThat(points).hasSize(1);
        server.verify();
    }

    @Test
    void listFollowsPageTokensAndCountsCalls() {
        server.expect(request -> assertThat(request.getURI().getQuery()).doesNotContain("pageToken"))
                .andRespond(withSuccess("{\"dataPoints\":[{\"a\":1}],\"nextPageToken\":\"p2\"}",
                        MediaType.APPLICATION_JSON));
        server.expect(request -> assertThat(request.getURI().getQuery()).contains("pageToken=p2"))
                .andRespond(withSuccess("{\"dataPoints\":[{\"a\":2}]}", MediaType.APPLICATION_JSON));
        var calls = new GoogleHealthApiClient.CallCounter(10);

        var points = apiClient.listDataPoints("token", "heart-rate", "f", "google-wearables", false, 10000, calls);

        assertThat(points).hasSize(2);
        assertThat(calls.count()).isEqualTo(2);
        server.verify();
    }

    @Test
    void callBudgetStopsRequestsBeforeTheQuotaIsReached() {
        var calls = new GoogleHealthApiClient.CallCounter(0);

        assertThatThrownBy(() -> apiClient.listDataPoints("token", "steps", "f", null, false, 10, calls))
                .isInstanceOfSatisfying(GoogleHealthApiException.class,
                        exception -> assertThat(exception.reason()).isEqualTo(GoogleHealthApiClient.CALL_BUDGET_EXHAUSTED));
        server.verify();
    }

    @Test
    void pairedDevicesParsesBatteryAndLastSync() {
        server.expect(requestTo("https://health.example.com/v4/users/me/pairedDevices"))
                .andRespond(withSuccess("""
                        {"pairedDevices":[{"name":"Charge 6","deviceType":"TRACKER","batteryLevel":64,
                          "lastSyncTime":"2026-11-12T09:30:00Z"}]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(apiClient.pairedDevices("token")).singleElement().satisfies(device -> {
            assertThat(device.displayName()).isEqualTo("Charge 6");
            assertThat(device.batteryLevel()).isEqualTo(64);
            assertThat(device.lastSyncTime()).isEqualTo(Instant.parse("2026-11-12T09:30:00Z"));
        });
    }
}
