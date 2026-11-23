package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.OAuthStateDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.sensor.medtronic.MedtronicSessionCodec.SessionEnvelope;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemoryConnections;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemoryStates;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.MutableClock;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import com.repocare.backend.sensor.medtronic.dto.ConnectMedtronicRequest;
import com.repocare.backend.sensor.medtronic.dto.ConnectMedtronicResponse;
import java.security.SecureRandom;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MedtronicOAuthServiceTests {

    private final MedtronicSessionCodec codec = MedtronicTestSupport.codec();
    private final InMemoryStates states = new InMemoryStates();
    private final InMemoryConnections connections = new InMemoryConnections();
    private final MutableClock clock = new MutableClock(MedtronicTestSupport.NOW);
    private CareLinkBridgeClient bridge;
    private MedtronicOAuthService service;

    @BeforeEach
    void setUp() {
        bridge = mock(CareLinkBridgeClient.class);
        when(bridge.authorizeUrl(anyString(), anyString(), anyString())).thenAnswer(invocation ->
                new CareLinkBridgeClient.AuthorizeUrl(
                        "https://carelink-login.minimed.eu/authorize?state=" + invocation.getArgument(1),
                        "com.medtronic.carepartner"));
        service = new MedtronicOAuthService(MedtronicTestSupport.properties(), bridge, codec, states, connections,
                new SecureRandom(), clock);
    }

    /** Starts an authorization and returns the raw state the bridge was given (as the redirect would carry it). */
    private String start(String uid, String username) {
        service.startAuthorization(uid, new ConnectMedtronicRequest(username, null, null));
        ArgumentCaptor<String> state = ArgumentCaptor.forClass(String.class);
        verify(bridge, org.mockito.Mockito.atLeastOnce()).authorizeUrl(anyString(), state.capture(), anyString());
        return state.getValue();
    }

    private void exchangeReturns(String marker) {
        when(bridge.exchange(anyString(), anyString(), anyString())).thenReturn(MedtronicTestSupport.session(marker));
    }

    private SessionEnvelope storedSession(String uid) {
        return codec.openSession(uid, connections.get(uid).encryptedSession());
    }

    // ---- start: Spring owns state and PKCE ----------------------------------------------------------------------

    @Test
    void startStoresOnlyTheStateHashAndSealedSecrets() {
        ConnectMedtronicResponse response = service.startAuthorization("uid-a",
                new ConnectMedtronicRequest("carelink.user", null, null));

        ArgumentCaptor<String> challenge = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> state = ArgumentCaptor.forClass(String.class);
        verify(bridge).authorizeUrl(challenge.capture(), state.capture(), eq("EU"));
        assertThat(state.getValue()).matches("[A-Za-z0-9_-]{43}");
        assertThat(challenge.getValue()).matches("[A-Za-z0-9_-]{43}");

        OAuthStateDocument stored = states.states.get(MedtronicOAuthService.sha256Hex(state.getValue()));
        assertThat(stored).isNotNull();
        assertThat(states.states).doesNotContainKey(state.getValue());
        assertThat(stored.uid()).isEqualTo("uid-a");
        assertThat(stored.provider()).isEqualTo("MEDTRONIC");
        assertThat(stored.expiresAt()).isEqualTo(MedtronicTestSupport.NOW.plus(Duration.ofMinutes(10)));

        // The bridge got only the challenge; the verifier that hashes to it stays sealed in the backend.
        String verifier = codec.openVerifier("uid-a", stored.encryptedCodeVerifier());
        assertThat(verifier).matches("[A-Za-z0-9_-]{64}");
        assertThat(MedtronicOAuthService.s256(verifier)).isEqualTo(challenge.getValue());
        assertThat(codec.openContext("uid-a", stored.encryptedContext()).username()).isEqualTo("carelink.user");
        assertThat(stored.toString()).doesNotContain("carelink.user", verifier);

        assertThat(response.expiresAt()).isEqualTo(stored.expiresAt());
        assertThat(response.redirectScheme()).isEqualTo("com.medtronic.carepartner");
        assertThat(response.authorizationUrl()).doesNotContain(verifier);
    }

    @Test
    void regionAndCountryCanBeOverriddenPerUser() {
        service.startAuthorization("uid-a", new ConnectMedtronicRequest("u", "US", "us"));
        verify(bridge).authorizeUrl(anyString(), anyString(), eq("US"));
        OAuthStateDocument stored = states.states.values().iterator().next();
        assertThat(codec.openContext("uid-a", stored.encryptedContext()).countryCode()).isEqualTo("us");
    }

    @Test
    void aBridgeFailureWhileStartingLeavesNoUsableState() {
        when(bridge.authorizeUrl(anyString(), anyString(), anyString()))
                .thenThrow(CareLinkBridgeException.unavailable());

        assertThatThrownBy(() -> service.startAuthorization("uid-a", new ConnectMedtronicRequest("u", null, null)))
                .isInstanceOf(CareLinkBridgeException.class);
        assertThat(states.states).isEmpty();
    }

    // ---- completion: user-bound, single-use, unexpired -----------------------------------------------------------

    @Test
    void completionExchangesWithTheStoredVerifierAndStoresTheCompleteSession() {
        String state = start("uid-a", "carelink.user");
        OAuthStateDocument stored = states.states.values().iterator().next();
        String verifier = codec.openVerifier("uid-a", stored.encryptedCodeVerifier());
        exchangeReturns("A");

        service.completeAuthorization("uid-a", state, "syn-code");

        verify(bridge).exchange("syn-code", verifier, "EU");
        ProviderConnectionDocument connection = connections.get("uid-a");
        assertThat(connection.status()).isEqualTo(ProviderConnectionDocument.STATUS_CONNECTED);
        assertThat(connection.encryptedRefreshToken()).isNull();
        assertThat(connection.providerUserId()).isNull();
        SessionEnvelope envelope = storedSession("uid-a");
        assertThat(envelope.session()).usingRecursiveComparison().isEqualTo(MedtronicTestSupport.session("A"));
        assertThat(envelope.username()).isEqualTo("carelink.user");
        assertThat(states.states).isEmpty();
    }

    @Test
    void anExpiredStateIsRejectedWithoutContactingCareLink() {
        String state = start("uid-a", "u");
        clock.advance(Duration.ofMinutes(10));

        assertThatThrownBy(() -> service.completeAuthorization("uid-a", state, "code"))
                .isInstanceOfSatisfying(MedtronicAuthorizationException.class,
                        e -> assertThat(e.reason()).isEqualTo(MedtronicAuthorizationException.INVALID_STATE));
        verify(bridge, never()).exchange(anyString(), anyString(), anyString());
        assertThat(connections.get("uid-a")).isNull();
    }

    @Test
    void aStateCannotBeReplayed() {
        String state = start("uid-a", "u");
        exchangeReturns("A");
        service.completeAuthorization("uid-a", state, "code");

        assertThatThrownBy(() -> service.completeAuthorization("uid-a", state, "code"))
                .isInstanceOfSatisfying(MedtronicAuthorizationException.class,
                        e -> assertThat(e.reason()).isEqualTo(MedtronicAuthorizationException.INVALID_STATE));
        verify(bridge, org.mockito.Mockito.times(1)).exchange(anyString(), anyString(), anyString());
    }

    @Test
    void anotherUsersStateCanNeverConnectTheCaller() {
        String stateOfA = start("uid-a", "user.a");
        exchangeReturns("A");

        assertThatThrownBy(() -> service.completeAuthorization("uid-b", stateOfA, "code"))
                .isInstanceOfSatisfying(MedtronicAuthorizationException.class,
                        e -> assertThat(e.reason()).isEqualTo(MedtronicAuthorizationException.INVALID_STATE));
        verify(bridge, never()).exchange(anyString(), anyString(), anyString());
        assertThat(connections.get("uid-b")).isNull();
        assertThat(connections.get("uid-a")).isNull();
    }

    @Test
    void unknownBlankOrForeignProviderStatesAreRejected() {
        assertThatThrownBy(() -> service.completeAuthorization("uid-a", "x".repeat(43), "code"))
                .isInstanceOf(MedtronicAuthorizationException.class);
        assertThatThrownBy(() -> service.completeAuthorization("uid-a", "", "code"))
                .isInstanceOf(MedtronicAuthorizationException.class);
        assertThatThrownBy(() -> service.completeAuthorization("uid-a", "x".repeat(43), null))
                .isInstanceOf(MedtronicAuthorizationException.class);

        String googleState = "g".repeat(43);
        states.save(new OAuthStateDocument(MedtronicOAuthService.sha256Hex(googleState), "uid-a", "GOOGLE_HEALTH",
                null, MedtronicTestSupport.NOW, MedtronicTestSupport.NOW.plusSeconds(600)));
        assertThatThrownBy(() -> service.completeAuthorization("uid-a", googleState, "code"))
                .isInstanceOf(MedtronicAuthorizationException.class);
        verify(bridge, never()).exchange(anyString(), anyString(), anyString());
    }

    @Test
    void aStateWhoseSealedSecretsWereCopiedFromAnotherUserIsUseless() {
        String state = start("uid-a", "user.a");
        OAuthStateDocument original = states.states.values().iterator().next();
        // Attacker rewrites the uid on A's state document to B: the sealed verifier is bound to A and won't open.
        states.save(new OAuthStateDocument(original.stateHash(), "uid-b", original.provider(),
                original.encryptedCodeVerifier(), original.createdAt(), original.expiresAt(),
                original.encryptedContext()));

        assertThatThrownBy(() -> service.completeAuthorization("uid-b", state, "code"))
                .isInstanceOfSatisfying(MedtronicAuthorizationException.class,
                        e -> assertThat(e.reason()).isEqualTo(MedtronicAuthorizationException.INVALID_STATE));
        verify(bridge, never()).exchange(anyString(), anyString(), anyString());
        assertThat(connections.get("uid-b")).isNull();
    }

    // ---- reconnect lifecycle ------------------------------------------------------------------------------------

    private EncryptedValue connectWith(String uid, String marker) {
        String state = start(uid, "carelink.user");
        exchangeReturns(marker);
        service.completeAuthorization(uid, state, "code-" + marker);
        return connections.get(uid).encryptedSession();
    }

    @Test
    void startingAReconnectDoesNotTouchTheExistingConnection() {
        EncryptedValue before = connectWith("uid-a", "OLD");
        ProviderConnectionDocument snapshot = connections.get("uid-a");

        start("uid-a", "carelink.user");   // abandoned: never completed

        assertThat(connections.get("uid-a")).isEqualTo(snapshot);
        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(before);
    }

    @Test
    void aSuccessfulReconnectReplacesTheSession() {
        connectWith("uid-a", "OLD");

        connectWith("uid-a", "NEW");

        assertThat(storedSession("uid-a").session().refreshToken()).isEqualTo("refresh-NEW");
        assertThat(connections.get("uid-a").status()).isEqualTo(ProviderConnectionDocument.STATUS_CONNECTED);
    }

    @Test
    void aRejectedReconnectKeepsTheValidPreviousSession() {
        EncryptedValue before = connectWith("uid-a", "OLD");
        String state = start("uid-a", "carelink.user");
        when(bridge.exchange(anyString(), anyString(), anyString())).thenThrow(new CareLinkBridgeException(
                CareLinkBridgeException.Kind.CARELINK, 502, CareLinkBridgeException.CODE_AUTH_CODE_REJECTED, false,
                false, null));

        assertThatThrownBy(() -> service.completeAuthorization("uid-a", state, "stale-code"))
                .isInstanceOfSatisfying(MedtronicAuthorizationException.class,
                        e -> assertThat(e.reason()).isEqualTo(MedtronicAuthorizationException.CODE_REJECTED));
        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(before);
        assertThat(connections.get("uid-a").status()).isEqualTo(ProviderConnectionDocument.STATUS_CONNECTED);
    }

    @Test
    void aReconnectThatFailsUpstreamKeepsTheValidPreviousSession() {
        EncryptedValue before = connectWith("uid-a", "OLD");
        String state = start("uid-a", "carelink.user");
        when(bridge.exchange(anyString(), anyString(), anyString())).thenThrow(CareLinkBridgeException.unavailable());

        assertThatThrownBy(() -> service.completeAuthorization("uid-a", state, "code"))
                .isInstanceOf(CareLinkBridgeException.class);
        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(before);
    }

    @Test
    void anExpiredReconnectKeepsTheValidPreviousSession() {
        EncryptedValue before = connectWith("uid-a", "OLD");
        String state = start("uid-a", "carelink.user");
        clock.advance(Duration.ofMinutes(11));

        assertThatThrownBy(() -> service.completeAuthorization("uid-a", state, "code"))
                .isInstanceOf(MedtronicAuthorizationException.class);
        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(before);
    }

    @Test
    void reconnectingFromNeedsReauthRestoresTheConnection() {
        connectWith("uid-a", "OLD");
        connections.markNotConnected("uid-a", "MEDTRONIC", ProviderConnectionDocument.STATUS_NEEDS_REAUTH,
                "CARELINK_REAUTH_REQUIRED", clock.instant());

        connectWith("uid-a", "NEW");

        assertThat(connections.get("uid-a").status()).isEqualTo(ProviderConnectionDocument.STATUS_CONNECTED);
        assertThat(connections.get("uid-a").statusReason()).isNull();
        assertThat(storedSession("uid-a").session().accessToken()).isEqualTo("access-NEW");
    }

    @Test
    void twoUsersConnectIndependently() {
        String stateA = start("uid-a", "user.a");
        String stateB = start("uid-b", "user.b");
        when(bridge.exchange(eq("code-a"), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("A"));
        when(bridge.exchange(eq("code-b"), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("B"));

        service.completeAuthorization("uid-b", stateB, "code-b");
        service.completeAuthorization("uid-a", stateA, "code-a");

        assertThat(storedSession("uid-a").username()).isEqualTo("user.a");
        assertThat(storedSession("uid-a").session().accessToken()).isEqualTo("access-A");
        assertThat(storedSession("uid-b").username()).isEqualTo("user.b");
        assertThat(storedSession("uid-b").session().accessToken()).isEqualTo("access-B");
    }
}
