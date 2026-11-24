package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.repository.OAuthStateRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerificationException;
import com.repocare.backend.security.FirebaseTokenVerifier;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Real controllers, services, cipher and Firebase filter; only the token verifier, the bridge and Firestore are
 * replaced (Firestore by in-memory repositories). Manual completion is enabled here to exercise the full flow.
 */
@SpringBootTest(properties = {
        "repocare.medtronic.enabled=true",
        "repocare.medtronic.manual-completion-enabled=true",
        "repocare.medtronic.bridge-token=" + MedtronicTestSupport.BRIDGE_TOKEN,
        "repocare.medtronic.token-keys=" + MedtronicTestSupport.KEY_ONE,
        "repocare.medtronic.token-active-key-id=m1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MedtronicHttpBoundaryTests {

    private static final String BASE = "/api/v1/devices/medtronic";
    private static final String TOKEN_A = "Bearer token-a";
    private static final String TOKEN_B = "Bearer token-b";

    // Authorization plus the expected-account header the app sends for the same user.
    static org.springframework.test.web.servlet.request.RequestPostProcessor account(String token) {
        return request -> {
            request.addHeader("Authorization", token);
            String uid = switch (token) {
                case TOKEN_A -> "uid-a";
                case TOKEN_B -> "uid-b";
                default -> null;
            };
            if (uid != null) {
                request.addHeader(MedtronicAccountBindingInterceptor.EXPECTED_UID_HEADER, uid);
            }
            return request;
        };
    }

    @TestConfiguration
    static class InMemoryRepositories {

        @Bean
        @Primary
        MedtronicTestSupport.InMemoryStates inMemoryStates() {
            return new MedtronicTestSupport.InMemoryStates();
        }

        @Bean
        @Primary
        MedtronicTestSupport.InMemoryConnections inMemoryConnections() {
            return new MedtronicTestSupport.InMemoryConnections();
        }

        @Bean
        @Primary
        MedtronicTestSupport.InMemorySamples inMemorySamples(MedtronicTestSupport.InMemoryConnections connections) {
            return new MedtronicTestSupport.InMemorySamples(connections);
        }
    }

    @Autowired
    private MedtronicTestSupport.InMemorySamples samples;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MedtronicTestSupport.InMemoryStates states;

    @Autowired
    private MedtronicTestSupport.InMemoryConnections connections;

    @Autowired
    private OAuthStateRepository injectedStates;

    @Autowired
    private ProviderConnectionRepository injectedConnections;

    @Autowired
    private MedtronicSessionCodec codec;

    @MockitoBean(name = "aiChatProvider")
    private AiProvider aiProvider;

    @MockitoBean
    private RetrievalManager retrievalManager;

    @MockitoBean
    private FirebaseTokenVerifier tokenVerifier;

    @MockitoBean
    private Firestore firestore;

    @MockitoBean
    private ReportFileStorage reportFileStorage;

    @MockitoBean
    private CareLinkBridgeClient bridge;

    @BeforeEach
    void setUp() {
        states.states.clear();
        connections.connections.clear();
        connections.schedules.clear();
        samples.buckets.clear();
        when(tokenVerifier.verify("token-a"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-a", "a@example.com", "A", true));
        when(tokenVerifier.verify("token-b"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-b", "b@example.com", "B", true));
        when(tokenVerifier.verify("bad-token")).thenThrow(new FirebaseTokenVerificationException("invalid"));
        when(bridge.authorizeUrl(anyString(), anyString(), anyString())).thenAnswer(invocation ->
                new CareLinkBridgeClient.AuthorizeUrl(
                        "https://carelink-login.minimed.eu/authorize?state=" + invocation.getArgument(1),
                        "com.medtronic.carepartner"));
        when(bridge.exchange(anyString(), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("A"));
    }

    private String connect(String token, String username) throws Exception {
        String body = mockMvc.perform(post(BASE + "/connect").with(account(token))
                        .contentType("application/json")
                        .content("{\"careLinkUsername\":\"" + username + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return body.replaceAll("(?s).*state=([A-Za-z0-9_-]+).*", "$1");
    }

    private org.springframework.test.web.servlet.ResultActions complete(String token, String state, String code)
            throws Exception {
        return mockMvc.perform(post(BASE + "/connect/complete").with(account(token))
                .contentType("application/json")
                .content("{\"state\":\"" + state + "\",\"code\":\"" + code + "\"}"));
    }

    @Test
    void theInMemoryRepositoriesBackTheRealServices() {
        assertThat(injectedStates).isSameAs(states);
        assertThat(injectedConnections).isSameAs(connections);
    }

    // ---- Firebase authentication -----------------------------------------------------------------------------

    @Test
    void everyRouteRequiresAValidFirebaseToken() throws Exception {
        for (String token : new String[] {null, "Bearer bad-token", "Basic abc"}) {
            var connect = post(BASE + "/connect").contentType("application/json").content("{\"careLinkUsername\":\"u\"}");
            var complete = post(BASE + "/connect/complete").contentType("application/json")
                    .content("{\"state\":\"" + "s".repeat(43) + "\",\"code\":\"c\"}");
            var statusReq = get(BASE + "/status");
            var disconnect = delete(BASE + "/connection");
            if (token != null) {
                connect.with(account(token));
                complete.with(account(token));
                statusReq.with(account(token));
                disconnect.with(account(token));
            }
            mockMvc.perform(connect).andExpect(status().isUnauthorized());
            mockMvc.perform(complete).andExpect(status().isUnauthorized());
            mockMvc.perform(statusReq).andExpect(status().isUnauthorized());
            mockMvc.perform(disconnect).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(bridge);
        assertThat(states.states).isEmpty();
    }

    // ---- connect + complete ----------------------------------------------------------------------------------

    @Test
    void fullConnectFlowStoresTheSessionForTheAuthenticatedUserOnly() throws Exception {
        String state = connect(TOKEN_A, "carelink.user");

        complete(TOKEN_A, state, "syn-code")
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.status").value("CONNECTED"))
                .andExpect(content().string(not(containsString("carelink.user"))))
                .andExpect(content().string(not(containsString("access-A"))))
                .andExpect(content().string(not(containsString("refresh-A"))));

        assertThat(codec.openSession("uid-a", connections.get("uid-a").encryptedSession()).username())
                .isEqualTo("carelink.user");
        assertThat(connections.get("uid-b")).isNull();
        verify(bridge).exchange(eq("syn-code"), anyString(), eq("EU"));
    }

    @Test
    void theUidComesFromTheTokenNeverFromTheBody() throws Exception {
        mockMvc.perform(post(BASE + "/connect").with(account(TOKEN_A)).contentType("application/json")
                        .content("{\"careLinkUsername\":\"u\",\"uid\":\"uid-b\"}"))
                .andExpect(status().isOk());

        assertThat(states.states.values()).singleElement()
                .satisfies(s -> assertThat(s.uid()).isEqualTo("uid-a"));
    }

    @Test
    void connectResponseCarriesTheLoginUrlButNoVerifierOrUsername() throws Exception {
        mockMvc.perform(post(BASE + "/connect").with(account(TOKEN_A)).contentType("application/json")
                        .content("{\"careLinkUsername\":\"carelink.user\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.authorizationUrl").value(org.hamcrest.Matchers.startsWith(
                        "https://carelink-login.minimed.eu/authorize")))
                .andExpect(jsonPath("$.data.redirectScheme").value("com.medtronic.carepartner"))
                .andExpect(jsonPath("$.data.expiresAt").exists())
                .andExpect(content().string(not(containsString("carelink.user"))));
        ArgumentCaptor<String> challenge = ArgumentCaptor.forClass(String.class);
        verify(bridge).authorizeUrl(challenge.capture(), anyString(), eq("EU"));
        String verifier = codec.openVerifier("uid-a", states.states.values().iterator().next().encryptedCodeVerifier());
        assertThat(challenge.getValue()).isNotEqualTo(verifier);
    }

    @Test
    void anotherUsersStateIsRejected() throws Exception {
        String stateOfA = connect(TOKEN_A, "user.a");

        complete(TOKEN_B, stateOfA, "code")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("INVALID_STATE"));
        verify(bridge, never()).exchange(anyString(), anyString(), anyString());
        assertThat(connections.connections).isEmpty();
    }

    @Test
    void aReplayedStateIsRejected() throws Exception {
        String state = connect(TOKEN_A, "u");
        complete(TOKEN_A, state, "code").andExpect(status().isOk());

        complete(TOKEN_A, state, "code")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("INVALID_STATE"));
    }

    @Test
    void aRejectedCodeIsA400AndChangesNothing() throws Exception {
        when(bridge.exchange(anyString(), anyString(), anyString())).thenThrow(new CareLinkBridgeException(
                CareLinkBridgeException.Kind.CARELINK, 502, CareLinkBridgeException.CODE_AUTH_CODE_REJECTED, false,
                false, null));
        String state = connect(TOKEN_A, "u");

        complete(TOKEN_A, state, "expired-code")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("CODE_REJECTED"));
        assertThat(connections.connections).isEmpty();
    }

    @Test
    void requestValidation() throws Exception {
        mockMvc.perform(post(BASE + "/connect").with(account(TOKEN_A)).contentType("application/json")
                .content("{}")).andExpect(status().isUnprocessableEntity());
        mockMvc.perform(post(BASE + "/connect").with(account(TOKEN_A)).contentType("application/json")
                .content("{\"careLinkUsername\":\" padded \"}")).andExpect(status().isUnprocessableEntity());
        mockMvc.perform(post(BASE + "/connect").with(account(TOKEN_A)).contentType("application/json")
                .content("{\"careLinkUsername\":\"u\",\"region\":\"APAC\"}")).andExpect(status().isUnprocessableEntity());
        mockMvc.perform(post(BASE + "/connect").with(account(TOKEN_A)).contentType("application/json")
                        .content("{\"careLinkUsername\":\"u\",\"password\":\"hunter2\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(not(containsString("hunter2"))));
        complete(TOKEN_A, "short", "code").andExpect(status().isUnprocessableEntity());
        complete(TOKEN_A, "s".repeat(43), "has space").andExpect(status().isUnprocessableEntity());
        verifyNoInteractions(bridge);
    }

    // ---- status + disconnect ---------------------------------------------------------------------------------

    @Test
    void statusAndDisconnectAreScopedToTheCaller() throws Exception {
        complete(TOKEN_A, connect(TOKEN_A, "user.a"), "code-a").andExpect(status().isOk());
        complete(TOKEN_B, connect(TOKEN_B, "user.b"), "code-b").andExpect(status().isOk());

        mockMvc.perform(delete(BASE + "/connection").with(account(TOKEN_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISCONNECTED"));

        mockMvc.perform(get(BASE + "/status").with(account(TOKEN_A)))
                .andExpect(jsonPath("$.data.status").value("DISCONNECTED"));
        mockMvc.perform(get(BASE + "/status").with(account(TOKEN_B)))
                .andExpect(jsonPath("$.data.status").value("CONNECTED"))
                .andExpect(content().string(not(containsString("user.b"))));
        assertThat(connections.get("uid-a").encryptedSession()).isNull();
        assertThat(connections.get("uid-b").encryptedSession()).isNotNull();
    }

    @Test
    void statusOfAnUnknownUserIsNotConnected() throws Exception {
        mockMvc.perform(get(BASE + "/status").with(account(TOKEN_A)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.status").value("NOT_CONNECTED"));
    }

    // ---- bridge failures -------------------------------------------------------------------------------------

    @Test
    void aBridgeOutageIsA503WithASafeMessage() throws Exception {
        when(bridge.authorizeUrl(anyString(), anyString(), anyString())).thenThrow(CareLinkBridgeException.unavailable());

        mockMvc.perform(post(BASE + "/connect").with(account(TOKEN_A)).contentType("application/json")
                        .content("{\"careLinkUsername\":\"u\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Medtronic is temporarily unavailable. Please try again later."))
                .andExpect(content().string(not(containsString(MedtronicTestSupport.BRIDGE_TOKEN))))
                .andExpect(content().string(not(containsString("127.0.0.1"))));
        assertThat(states.states).isEmpty();
    }

    @Test
    void aBridgeMisconfigurationIsA502NotAUserError() throws Exception {
        when(bridge.authorizeUrl(anyString(), anyString(), anyString())).thenThrow(new CareLinkBridgeException(
                CareLinkBridgeException.Kind.BRIDGE_AUTH_REJECTED, 401, "BRIDGE_UNAUTHORIZED", false, false, null));

        mockMvc.perform(post(BASE + "/connect").with(account(TOKEN_A)).contentType("application/json")
                        .content("{\"careLinkUsername\":\"u\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(content().string(not(containsString("BRIDGE_UNAUTHORIZED"))));
    }

    // ---- M3: sync + glucose reads ------------------------------------------------------------------------------

    private void connectAndSync(String token, String username, int sgv) throws Exception {
        complete(token, connect(token, username), "code-" + username).andExpect(status().isOk());
        java.time.Instant at = java.time.Instant.now().minusSeconds(300).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        when(bridge.sync(eq(username), org.mockito.ArgumentMatchers.any(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any())).thenReturn(new com.repocare.backend.sensor.medtronic.bridge
                .CareLinkSyncResult(java.util.List.of(new com.repocare.backend.sensor.medtronic.bridge.CareLinkReading(
                        "medtronic_carelink", sgv, "Flat", at, "sg-" + at.toEpochMilli())), null, false, "NGP_BLE",
                        "OK", null, false, at));
        mockMvc.perform(post(BASE + "/sync").with(account(token)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.result").value("SUCCESS"))
                .andExpect(jsonPath("$.data.added").value(1));
    }

    @Test
    void glucoseRoutesRequireAFirebaseToken() throws Exception {
        mockMvc.perform(post(BASE + "/sync")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE + "/glucose/latest")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE + "/glucose").param("period", "3h")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE + "/glucose/latest").header("Authorization", "Bearer bad-token"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(bridge);
    }

    @Test
    void syncedReadingsAreReadableOnlyByTheirOwner() throws Exception {
        connectAndSync(TOKEN_A, "user.a", 123);
        connectAndSync(TOKEN_B, "user.b", 234);

        mockMvc.perform(get(BASE + "/glucose/latest").with(account(TOKEN_A)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.source").value("MEDTRONIC"))
                .andExpect(jsonPath("$.data.reading.value").value(123.0))
                .andExpect(jsonPath("$.data.reading.unit").value("mg/dL"))
                .andExpect(jsonPath("$.data.reading.direction").value("Flat"))
                .andExpect(jsonPath("$.data.stale").value(false))
                .andExpect(bodyWithoutTimestampsLacks("234"))
                .andExpect(content().string(not(containsString("user.a"))))
                .andExpect(content().string(not(containsString("access-A"))));
        mockMvc.perform(get(BASE + "/glucose").param("period", "3h").with(account(TOKEN_B)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.period").value("3h"))
                .andExpect(jsonPath("$.data.readings.length()").value(1))
                .andExpect(jsonPath("$.data.readings[0].value").value(234.0))
                .andExpect(jsonPath("$.data.statistics.count").value(1))
                .andExpect(bodyWithoutTimestampsLacks("123"));
    }

    /**
     * The other user's reading must not appear anywhere in the body. ISO-8601 timestamps are masked first: their
     * sub-second digits can contain any whole number (for example "…47.935234Z" contains "234"), and readings are
     * whole mg/dL values, so an "unusual" reading cannot avoid that collision.
     */
    private static org.springframework.test.web.servlet.ResultMatcher bodyWithoutTimestampsLacks(String otherUsersReading) {
        return result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsString()
                        .replaceAll("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?Z", "<timestamp>"))
                .doesNotContain(otherUsersReading);
    }

    @Test
    void anUnsupportedPeriodIs422() throws Exception {
        mockMvc.perform(get(BASE + "/glucose").param("period", "7d").with(account(TOKEN_A)))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void aRepeatedManualSyncIs429WithRetryAfter() throws Exception {
        connectAndSync(TOKEN_A, "user.a", 123);

        mockMvc.perform(post(BASE + "/sync").with(account(TOKEN_A)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void syncWithoutAConnectionIs409() throws Exception {
        mockMvc.perform(post(BASE + "/sync").with(account(TOKEN_A)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].message").value("NOT_CONNECTED"));
        verifyNoInteractions(bridge);
    }

    @Test
    void medtronicReadsWorkWhileGoogleHealthIsDisabled() throws Exception {
        // This context runs with the Google Health flag at its default (off): the generic reads do not exist...
        mockMvc.perform(get("/api/v1/sensor-readings/samples").param("dataType", "blood-glucose")
                        .param("source", "MEDTRONIC").with(account(TOKEN_A)))
                .andExpect(status().isNotFound());
        // ...but Medtronic's own read routes do.
        mockMvc.perform(get(BASE + "/glucose/latest").with(account(TOKEN_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reading").doesNotExist())
                .andExpect(jsonPath("$.data.stale").value(true));
    }

    @Test
    void anUpstreamFailureDuringReconnectKeepsTheExistingConnection() throws Exception {
        complete(TOKEN_A, connect(TOKEN_A, "user.a"), "code-a").andExpect(status().isOk());
        var before = connections.get("uid-a").encryptedSession();
        when(bridge.exchange(anyString(), anyString(), anyString())).thenThrow(CareLinkBridgeException.unavailable());

        complete(TOKEN_A, connect(TOKEN_A, "user.a"), "code-2").andExpect(status().isServiceUnavailable());

        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(before);
        mockMvc.perform(get(BASE + "/status").with(account(TOKEN_A)))
                .andExpect(jsonPath("$.data.status").value("CONNECTED"));
    }
}
