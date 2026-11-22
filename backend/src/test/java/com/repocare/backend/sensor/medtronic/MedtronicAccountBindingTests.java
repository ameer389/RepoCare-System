package com.repocare.backend.sensor.medtronic;

import static com.repocare.backend.sensor.medtronic.MedtronicAccountBindingInterceptor.EXPECTED_UID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.OAuthStateDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Account binding (X-RepoCare-Expected-Uid): a request started for account A must never act on account B, even when
 * it carries B's perfectly valid Firebase token. Real controllers, services, interceptor and Firebase filter; only the
 * token verifier, the bridge and Firestore (in-memory repositories) are replaced.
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
class MedtronicAccountBindingTests {

    private static final String BASE = "/api/v1/devices/medtronic";
    private static final String TOKEN_A = "Bearer token-a";
    private static final String TOKEN_B = "Bearer token-b";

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
    private MockMvc mockMvc;

    @Autowired
    private MedtronicTestSupport.InMemoryStates states;

    @Autowired
    private MedtronicTestSupport.InMemoryConnections connections;

    @Autowired
    private MedtronicTestSupport.InMemorySamples samples;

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
        when(bridge.authorizeUrl(anyString(), anyString(), anyString())).thenAnswer(invocation ->
                new CareLinkBridgeClient.AuthorizeUrl(
                        "https://carelink-login.minimed.eu/authorize?state=" + invocation.getArgument(1),
                        "com.medtronic.carepartner"));
        when(bridge.exchange(anyString(), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("B"));
    }

    // ---- helpers ---------------------------------------------------------------------------------------------

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String token,
            String expectedUid) {
        request.header("Authorization", token);
        if (expectedUid != null) {
            request.header(EXPECTED_UID_HEADER, expectedUid);
        }
        return request;
    }

    private String startConnect(String token, String uid) throws Exception {
        String body = mockMvc.perform(as(post(BASE + "/connect"), token, uid)
                        .contentType("application/json").content("{\"careLinkUsername\":\"carelink.user\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return body.replaceAll("(?s).*state=([A-Za-z0-9_-]+).*", "$1");
    }

    // Every Medtronic route, with a body that would otherwise be valid.
    private static List<MockHttpServletRequestBuilder> everyRoute(String pendingState) {
        return List.of(
                post(BASE + "/connect").contentType("application/json").content("{\"careLinkUsername\":\"u\"}"),
                post(BASE + "/connect/complete").contentType("application/json")
                        .content("{\"state\":\"" + pendingState + "\",\"code\":\"code-b\"}"),
                delete(BASE + "/connection"),
                post(BASE + "/sync"),
                get(BASE + "/status"),
                get(BASE + "/glucose/latest"),
                get(BASE + "/glucose").param("period", "24h"));
    }

    private record Snapshot(Map<String, OAuthStateDocument> states, Map<String, ProviderConnectionDocument> connections,
            Map<String, HealthSampleBucketDocument> buckets) {
    }

    private Snapshot snapshot() {
        return new Snapshot(new HashMap<>(states.states), new HashMap<>(connections.connections),
                new TreeMap<>(samples.buckets));
    }

    /** B is connected and has a pending (unfinished) reconnect state of its own. */
    private String connectBAndStartAnotherAttempt() throws Exception {
        String first = startConnect(TOKEN_B, "uid-b");
        mockMvc.perform(as(post(BASE + "/connect/complete"), TOKEN_B, "uid-b").contentType("application/json")
                        .content("{\"state\":\"" + first + "\",\"code\":\"code-b\"}"))
                .andExpect(status().isOk());
        String pending = startConnect(TOKEN_B, "uid-b");
        clearInvocations(bridge);
        return pending;
    }

    // ---- tests -----------------------------------------------------------------------------------------------

    @Test
    void aRequestStartedForAWithBsValidTokenDoesNothingOnAnyRoute() throws Exception {
        String pendingStateOfB = connectBAndStartAnotherAttempt();
        Snapshot before = snapshot();
        assertThat(before.connections()).containsKey("uid-b_MEDTRONIC");

        for (MockHttpServletRequestBuilder request : everyRoute(pendingStateOfB)) {
            mockMvc.perform(as(request, TOKEN_B, "uid-a"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.errors[0].message").value("ACCOUNT_MISMATCH"))
                    .andExpect(content().string(not(containsString("uid-a"))))
                    .andExpect(content().string(not(containsString("uid-b"))));
        }

        // No CareLink call, no Firestore write: B is still connected, its pending state is unconsumed.
        verifyNoInteractions(bridge);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(states.states).hasSize(1);
        assertThat(connections.get("uid-b").status()).isEqualTo("CONNECTED");
    }

    @Test
    void aMissingOrMalformedExpectedUidIsRejectedBeforeAnyOperation() throws Exception {
        String pendingStateOfB = connectBAndStartAnotherAttempt();
        Snapshot before = snapshot();

        for (String header : new String[] {null, "", " ", "uid b", "uid-b\t", "u".repeat(129), "uid-é"}) {
            for (MockHttpServletRequestBuilder request : everyRoute(pendingStateOfB)) {
                mockMvc.perform(as(request, TOKEN_B, header))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.errors[0].message").value("EXPECTED_UID_REQUIRED"));
            }
        }

        verifyNoInteractions(bridge);
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void theHeaderNeverGrantsAccessToAnotherAccount() throws Exception {
        connectBAndStartAnotherAttempt();

        // A claims to be B: refused, and A's token never reaches B's data.
        for (MockHttpServletRequestBuilder request : everyRoute("s".repeat(43))) {
            mockMvc.perform(as(request, TOKEN_A, "uid-b")).andExpect(status().isConflict());
        }
        // With a consistent header A sees only A's own (absent) connection.
        mockMvc.perform(as(get(BASE + "/status"), TOKEN_A, "uid-a"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("NOT_CONNECTED"))
                // The scheduler is off in this context, and the status says so.
                .andExpect(jsonPath("$.data.automaticSync").value(false));
        verifyNoInteractions(bridge);
    }

    @Test
    void theHeaderCannotAuthenticate() throws Exception {
        for (MockHttpServletRequestBuilder request : everyRoute("s".repeat(43))) {
            mockMvc.perform(request.header(EXPECTED_UID_HEADER, "uid-a")).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(bridge);
        assertThat(states.states).isEmpty();
    }

    @Test
    void theBindingIsCheckedBeforeTheRequestBodyIsEvenRead() throws Exception {
        // An invalid body would be 422; the mismatch wins because the controller never runs.
        mockMvc.perform(as(post(BASE + "/connect"), TOKEN_B, "uid-a").contentType("application/json").content("{}"))
                .andExpect(status().isConflict());
        mockMvc.perform(as(post(BASE + "/connect/complete"), TOKEN_B, "uid-a").contentType("application/json")
                        .content("not json"))
                .andExpect(status().isConflict());
        verifyNoInteractions(bridge);
        assertThat(states.states).isEmpty();
    }

    @Test
    void aMatchingHeaderWorksNormally() throws Exception {
        String state = startConnect(TOKEN_A, "uid-a");
        mockMvc.perform(as(post(BASE + "/connect/complete"), TOKEN_A, "uid-a").contentType("application/json")
                        .content("{\"state\":\"" + state + "\",\"code\":\"code-a\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONNECTED"));
        assertThat(connections.get("uid-a")).isNotNull();
        assertThat(connections.get("uid-b")).isNull();
    }

    @Autowired
    private org.springframework.context.ApplicationContext context;

    @Test
    void theEmulatorCaptureIsOffByDefault() {
        assertThat(context.getBeanProvider(
                com.repocare.backend.sensor.medtronic.capture.MedtronicEmulatorCapture.class).getIfAvailable())
                .isNull();
    }

    @Test
    void otherRoutesAreUnaffected() throws Exception {
        // A non-Medtronic route without the header is never answered with the Medtronic binding error.
        mockMvc.perform(get("/api/v1/devices/google-health/status").header("Authorization", TOKEN_A))
                .andExpect(content().string(not(containsString("EXPECTED_UID_REQUIRED"))))
                .andExpect(content().string(not(containsString("ACCOUNT_MISMATCH"))));
    }
}
