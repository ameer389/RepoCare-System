package com.repocare.backend.sensor.medtronic;

import static com.repocare.backend.sensor.medtronic.MedtronicAccountBindingInterceptor.EXPECTED_UID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.capture.CdpRedirectSource;
import com.repocare.backend.sensor.medtronic.capture.MedtronicEmulatorCapture;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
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

/**
 * Server-side emulator capture, end to end inside the backend: real controllers, binding interceptor, OAuth service
 * (state ownership, expiry, single use, PKCE), cipher and capture. Only the Chrome DevTools source, the bridge, the
 * token verifier and Firestore are replaced. The manual completion route is OFF here.
 */
@SpringBootTest(properties = {
        "repocare.medtronic.enabled=true",
        "repocare.medtronic.emulator-capture.enabled=true",
        "repocare.medtronic.bridge-token=" + MedtronicTestSupport.BRIDGE_TOKEN,
        "repocare.medtronic.token-keys=" + MedtronicTestSupport.KEY_ONE,
        "repocare.medtronic.token-active-key-id=m1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MedtronicEmulatorCaptureFlowTests {

    private static final String BASE = "/api/v1/devices/medtronic";

    @TestConfiguration
    static class Fakes {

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

        @Bean
        FakeChrome fakeChrome() {
            return new FakeChrome();
        }
    }

    /** Stands in for Chrome in the emulator: every live watch sees every navigation. */
    static final class FakeChrome implements CdpRedirectSource {

        final List<Consumer<String>> live = new CopyOnWriteArrayList<>();

        @Override
        public void prepare() {
        }

        @Override
        public void open(String url) {
            throw new AssertionError("the app opens the page itself; the backend must not");
        }

        @Override
        public Watch watch(Consumer<String> onRedirect) {
            live.add(onRedirect);
            return () -> live.remove(onRedirect);
        }

        void navigate(String url) {
            live.forEach(watch -> watch.accept(url));
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MedtronicTestSupport.InMemoryStates states;

    @Autowired
    private MedtronicTestSupport.InMemoryConnections connections;

    @Autowired
    private FakeChrome chrome;

    @Autowired
    private MedtronicEmulatorCapture capture;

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
        chrome.live.clear();
        when(tokenVerifier.verify("token-a"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-a", "a@example.com", "A", true));
        when(tokenVerifier.verify("token-b"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-b", "b@example.com", "B", true));
        when(bridge.authorizeUrl(anyString(), anyString(), anyString())).thenAnswer(invocation ->
                new CareLinkBridgeClient.AuthorizeUrl(
                        "https://carelink-login.minimed.eu/authorize?client_id=x&state=" + invocation.getArgument(1),
                        "com.medtronic.carepartner"));
        when(bridge.exchange(anyString(), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("A"));
    }

    private String connect(String token, String uid) throws Exception {
        String body = mockMvc.perform(post(BASE + "/connect").header("Authorization", "Bearer " + token)
                        .header(EXPECTED_UID_HEADER, uid)
                        .contentType("application/json").content("{\"careLinkUsername\":\"carelink.user\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return body.replaceAll("(?s).*state=([A-Za-z0-9_-]+).*", "$1");
    }

    private static String redirect(String state, String code) {
        return "com.medtronic.carepartner:/sso?code=" + code + "&state=" + state;
    }

    private void awaitConnected(String uid) {
        await().atMost(Duration.ofSeconds(5)).until(() -> connections.get(uid) != null
                && "CONNECTED".equals(connections.get(uid).status()));
    }

    @Test
    void theCapturedRedirectConnectsTheUserWhoStartedTheSignIn() throws Exception {
        String state = connect("token-a", "uid-a");

        chrome.navigate(redirect(state, "real-code"));

        awaitConnected("uid-a");
        // PKCE: the code is exchanged together with the verifier only the backend holds.
        verify(bridge).exchange(eq("real-code"), anyString(), eq("EU"));
        assertThat(codec.openSession("uid-a", connections.get("uid-a").encryptedSession()).username())
                .isEqualTo("carelink.user");
        assertThat(connections.get("uid-b")).isNull();
        assertThat(states.states).isEmpty(); // single use: the state is gone
        mockMvc.perform(get(BASE + "/status").header("Authorization", "Bearer token-a")
                        .header(EXPECTED_UID_HEADER, "uid-a"))
                .andExpect(jsonPath("$.data.status").value("CONNECTED"));
    }

    @Test
    void aReplayedRedirectIsNotExchangedTwice() throws Exception {
        String state = connect("token-a", "uid-a");
        chrome.navigate(redirect(state, "code-1"));
        awaitConnected("uid-a");

        chrome.navigate(redirect(state, "code-1"));
        capture.begin("uid-a", "https://carelink-login.minimed.eu/authorize?state=" + state,
                java.time.Instant.now().plusSeconds(60));
        chrome.navigate(redirect(state, "code-1"));

        verify(bridge, after(500).times(1)).exchange(anyString(), anyString(), anyString());
    }

    @Test
    void oneUsersRedirectNeverCompletesAnotherUsersSignIn() throws Exception {
        String stateA = connect("token-a", "uid-a");
        String stateB = connect("token-b", "uid-b");

        chrome.navigate(redirect(stateB, "code-b"));
        awaitConnected("uid-b");
        verify(bridge, timeout(2000)).exchange(eq("code-b"), anyString(), eq("EU"));
        assertThat(connections.get("uid-a")).isNull();

        chrome.navigate(redirect(stateA, "code-a"));
        awaitConnected("uid-a");
    }

    @Test
    void aStateOwnedByAnotherUserIsRejectedEvenIfTheCaptureWereMisrouted() throws Exception {
        String stateA = connect("token-a", "uid-a");

        // Force the worst case: A's own watch is gone and B's capture is handed A's state.
        // The OAuth service still refuses it, because the state belongs to uid-a.
        capture.cancel("uid-a");
        capture.begin("uid-b", "https://carelink-login.minimed.eu/authorize?state=" + stateA,
                java.time.Instant.now().plusSeconds(60));
        chrome.navigate(redirect(stateA, "code-a"));

        verify(bridge, after(500).never()).exchange(anyString(), anyString(), anyString());
        assertThat(connections.get("uid-b")).isNull();
        assertThat(connections.get("uid-a")).isNull();
    }

    @Test
    void anUnrelatedRedirectOrAnErrorConnectsNobody() throws Exception {
        String state = connect("token-a", "uid-a");

        chrome.navigate(redirect("someone-elses-state", "code-x"));
        chrome.navigate("com.medtronic.carepartner:/sso?error=access_denied&state=" + state);
        chrome.navigate(redirect(state, "late-code"));

        verify(bridge, after(500).never()).exchange(anyString(), anyString(), anyString());
        assertThat(connections.get("uid-a")).isNull();
    }

    @Test
    void theManualCompletionRouteStaysOff() throws Exception {
        String state = connect("token-a", "uid-a");
        mockMvc.perform(post(BASE + "/connect/complete").header("Authorization", "Bearer token-a")
                        .header(EXPECTED_UID_HEADER, "uid-a").contentType("application/json")
                        .content("{\"state\":\"" + state + "\",\"code\":\"c\"}"))
                .andExpect(status().isNotFound());
        verify(bridge, never()).exchange(anyString(), anyString(), anyString());
    }
}
