package com.repocare.backend.sensor.googlehealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.OAuthStateDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.web.util.UriComponentsBuilder;

class GoogleHealthOAuthServiceTests {

    private static final Instant NOW = Instant.parse("2026-11-12T10:00:00Z");
    private static final String ALL_SCOPES = String.join(" ", GoogleHealthScopes.REQUESTED);

    private final GoogleHealthProperties properties = GoogleHealthTestSupport.properties();
    private final GoogleHealthOAuthClient oauthClient = mock(GoogleHealthOAuthClient.class);
    private final GoogleHealthApiClient apiClient = mock(GoogleHealthApiClient.class);
    private final GoogleHealthTokenCipher cipher = GoogleHealthTestSupport.cipher();
    private final InMemoryOAuthStateRepository states = new InMemoryOAuthStateRepository();
    private final InMemoryProviderConnectionRepository connections = new InMemoryProviderConnectionRepository();
    private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private GoogleHealthOAuthService service() {
        return new GoogleHealthOAuthService(properties, oauthClient, apiClient, cipher, states, connections,
                new SecureRandom(), clock);
    }

    @Test
    void authorizationUrlRequestsOfflineReadOnlyScopesWithStateAndPkce() {
        var response = service().startAuthorization("uid-1");

        Map<String, String> query = query(response.authorizationUrl());
        assertThat(response.authorizationUrl()).startsWith(properties.authorizationUri());
        assertThat(query).containsEntry("client_id", properties.clientId())
                .containsEntry("redirect_uri", properties.redirectUri())
                .containsEntry("response_type", "code")
                .containsEntry("scope", ALL_SCOPES)
                .containsEntry("access_type", "offline")
                .containsEntry("prompt", "consent")
                .containsEntry("code_challenge_method", "S256");
        assertThat(query.get("scope")).doesNotContain("writeonly");
        assertThat(response.expiresAt()).isEqualTo(NOW.plusSeconds(600));

        // Only the hash of the state is stored, bound to the user, with an encrypted verifier.
        String state = query.get("state");
        OAuthStateDocument stored = states.states.get(GoogleHealthOAuthService.sha256Hex(state));
        assertThat(stored).isNotNull();
        assertThat(states.states).doesNotContainKey(state);
        assertThat(stored.uid()).isEqualTo("uid-1");
        assertThat(stored.encryptedCodeVerifier()).isNotNull();
    }

    @Test
    void connectRejectsUsersWhoAreAlreadyConnected() {
        connections.put(connected("uid-1", "health-1"));

        assertThatThrownBy(() -> service().startAuthorization("uid-1"))
                .isInstanceOf(GoogleHealthConflictException.class)
                .hasMessage("Google Health is already connected.");
    }

    @Test
    void callbackStoresEncryptedRefreshTokenAndLinksAccount() {
        String state = state(service().startAuthorization("uid-1").authorizationUrl());
        when(oauthClient.exchangeCode(eq("auth-code"), anyString()))
                .thenReturn(new GoogleHealthOAuthClient.Tokens("access", "refresh-secret", 3599, ALL_SCOPES));
        when(apiClient.identity("access")).thenReturn(new GoogleHealthApiClient.Identity("health-1", "ABC123"));

        URI redirect = service().completeAuthorization("auth-code", state, null);

        assertThat(redirect).hasToString("repocare://devices/google-health?result=connected");
        ProviderConnectionDocument saved = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
        assertThat(saved.status()).isEqualTo("CONNECTED");
        assertThat(saved.providerUserId()).isEqualTo("health-1");
        assertThat(saved.grantedScopes()).containsExactlyElementsOf(GoogleHealthScopes.REQUESTED);
        assertThat(saved.encryptedRefreshToken().ciphertext()).doesNotContain("refresh-secret");
        assertThat(cipher.decrypt(saved.encryptedRefreshToken(),
                GoogleHealthOAuthService.refreshTokenAssociatedData("uid-1"))).isEqualTo("refresh-secret");
        assertThat(connections.links).containsEntry("GOOGLE_HEALTH_health-1", "uid-1");
        verify(oauthClient, never()).revoke(anyString());
    }

    @Test
    void stateIsSingleUse() {
        String state = state(service().startAuthorization("uid-1").authorizationUrl());
        when(oauthClient.exchangeCode(any(), any()))
                .thenReturn(new GoogleHealthOAuthClient.Tokens("access", "refresh", 3599, ALL_SCOPES));
        when(apiClient.identity("access")).thenReturn(new GoogleHealthApiClient.Identity("health-1", null));
        service().completeAuthorization("code", state, null);

        URI replay = service().completeAuthorization("code", state, null);

        assertThat(replay).hasToString("repocare://devices/google-health?result=invalid_state");
    }

    @Test
    void unknownOrExpiredStateNeverReachesGoogle() {
        String state = state(service().startAuthorization("uid-1").authorizationUrl());
        clock = Clock.fixed(NOW.plusSeconds(601), ZoneOffset.UTC);

        assertThat(service().completeAuthorization("code", state, null))
                .hasToString("repocare://devices/google-health?result=invalid_state");
        assertThat(service().completeAuthorization("code", "forged", null))
                .hasToString("repocare://devices/google-health?result=invalid_state");
        verifyNoInteractions(oauthClient, apiClient);
    }

    // ---- GH-2 (mitigation): short, single-use, uid-bound state -------------------------------------------------------

    @Test
    void stateLifetimeIsCappedAtTenMinutesEvenWhenConfiguredLonger() {
        GoogleHealthProperties base = GoogleHealthTestSupport.properties();
        GoogleHealthProperties configuredLonger = new GoogleHealthProperties(true, base.clientId(), base.clientSecret(),
                base.redirectUri(), base.appRedirectUri(), base.tokenKeys(), base.tokenActiveKeyId(), true, 30, 7,
                base.syncMinInterval(), base.manualSyncMinInterval(), base.syncTimeBudget(), false,
                base.authorizationUri(), base.tokenUri(), base.revokeUri(), base.apiBaseUri(), Duration.ofHours(1));
        GoogleHealthProperties configuredShorter = new GoogleHealthProperties(true, base.clientId(),
                base.clientSecret(), base.redirectUri(), base.appRedirectUri(), base.tokenKeys(),
                base.tokenActiveKeyId(), true, 30, 7, base.syncMinInterval(), base.manualSyncMinInterval(),
                base.syncTimeBudget(), false, base.authorizationUri(), base.tokenUri(), base.revokeUri(),
                base.apiBaseUri(), Duration.ofMinutes(5));

        assertThat(configuredLonger.stateTtl()).isEqualTo(Duration.ofMinutes(10));
        assertThat(configuredShorter.stateTtl()).isEqualTo(Duration.ofMinutes(5));
        var response = new GoogleHealthOAuthService(configuredLonger, oauthClient, apiClient, cipher, states,
                connections, new SecureRandom(), clock).startAuthorization("uid-1");
        assertThat(response.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
        assertThat(states.states.values()).singleElement()
                .satisfies(stored -> assertThat(stored.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10))));
    }

    @Test
    void stateIsBoundToTheUidThatStartedTheFlowAndOnlyThatUidIsConnected() {
        String stateOfA = state(service().startAuthorization("uid-a").authorizationUrl());
        service().startAuthorization("uid-b");
        when(oauthClient.exchangeCode(eq("code"), anyString()))
                .thenReturn(new GoogleHealthOAuthClient.Tokens("access", "refresh", 3599, ALL_SCOPES));
        when(apiClient.identity("access")).thenReturn(new GoogleHealthApiClient.Identity("health-1", null));

        service().completeAuthorization("code", stateOfA, null);

        assertThat(connections.find("uid-a", "GOOGLE_HEALTH")).hasValueSatisfying(
                connection -> assertThat(connection.status()).isEqualTo("CONNECTED"));
        assertThat(connections.find("uid-b", "GOOGLE_HEALTH")).isEmpty();
        // B's own state is untouched and still pending.
        assertThat(states.states).hasSize(1);
        assertThat(states.states.values()).singleElement()
                .satisfies(remaining -> assertThat(remaining.uid()).isEqualTo("uid-b"));
    }

    @Test
    void anExpiredStateIsAlsoConsumedSoItCanNeverBeRetried() {
        String state = state(service().startAuthorization("uid-1").authorizationUrl());
        clock = Clock.fixed(NOW.plus(Duration.ofMinutes(10)), ZoneOffset.UTC);

        assertThat(service().completeAuthorization("code", state, null))
                .hasToString("repocare://devices/google-health?result=invalid_state");
        assertThat(states.states).isEmpty();
        verifyNoInteractions(oauthClient, apiClient);
    }

    @Test
    void userDenialIsReportedWithoutTokenExchange() {
        String state = state(service().startAuthorization("uid-1").authorizationUrl());

        URI redirect = service().completeAuthorization(null, state, "access_denied");

        assertThat(redirect).hasToString("repocare://devices/google-health?result=denied");
        verifyNoInteractions(oauthClient);
    }

    @Test
    void unlinkedGoogleAccountIsRevokedAndNotStored() {
        String state = state(service().startAuthorization("uid-1").authorizationUrl());
        when(oauthClient.exchangeCode(any(), any()))
                .thenReturn(new GoogleHealthOAuthClient.Tokens("access", "refresh", 3599, ALL_SCOPES));
        when(apiClient.identity("access")).thenThrow(new GoogleHealthApiException(400, "ACCOUNT_NOT_LINKED"));

        URI redirect = service().completeAuthorization("code", state, null);

        assertThat(redirect).hasToString("repocare://devices/google-health?result=account_not_linked");
        assertThat(connections.connections).isEmpty();
        verify(oauthClient).revoke("refresh");
    }

    /**
     * Regression: revoking would remove the Google account's whole grant to the project and break the other
     * user's connection, so the tokens are discarded without revocation.
     */
    @Test
    void googleAccountLinkedToAnotherUserIsRejectedWithoutRevokingTheSharedGrant() {
        connections.links.put("GOOGLE_HEALTH_health-1", "uid-other");
        String state = state(service().startAuthorization("uid-1").authorizationUrl());
        when(oauthClient.exchangeCode(any(), any()))
                .thenReturn(new GoogleHealthOAuthClient.Tokens("access", "refresh", 3599, ALL_SCOPES));
        when(apiClient.identity("access")).thenReturn(new GoogleHealthApiClient.Identity("health-1", null));

        URI redirect = service().completeAuthorization("code", state, null);

        assertThat(redirect).hasToString("repocare://devices/google-health?result=already_linked");
        assertThat(connections.find("uid-1", "GOOGLE_HEALTH")).isEmpty();
        assertThat(connections.links).containsEntry("GOOGLE_HEALTH_health-1", "uid-other");
        verify(oauthClient, never()).revoke(anyString());
    }

    @Test
    void consentWithoutAnyHealthScopeIsRejected() {
        String state = state(service().startAuthorization("uid-1").authorizationUrl());
        when(oauthClient.exchangeCode(any(), any()))
                .thenReturn(new GoogleHealthOAuthClient.Tokens("access", "refresh", 3599, "openid email"));

        URI redirect = service().completeAuthorization("code", state, null);

        assertThat(redirect).hasToString("repocare://devices/google-health?result=insufficient_scope");
        assertThat(connections.connections).isEmpty();
        verifyNoInteractions(apiClient);
    }

    @Test
    void partialConsentKeepsOnlyGrantedScopes() {
        String state = state(service().startAuthorization("uid-1").authorizationUrl());
        when(oauthClient.exchangeCode(any(), any()))
                .thenReturn(new GoogleHealthOAuthClient.Tokens("access", "refresh", 3599, GoogleHealthScopes.SLEEP));
        when(apiClient.identity("access")).thenReturn(new GoogleHealthApiClient.Identity("health-1", null));

        service().completeAuthorization("code", state, null);

        assertThat(connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().grantedScopes())
                .containsExactly(GoogleHealthScopes.SLEEP);
    }

    @Test
    void tokenExchangeFailureRedirectsWithErrorAndStoresNothing() {
        String state = state(service().startAuthorization("uid-1").authorizationUrl());
        when(oauthClient.exchangeCode(any(), any())).thenThrow(new GoogleHealthApiException(400, "invalid_grant"));

        URI redirect = service().completeAuthorization("code", state, null);

        assertThat(redirect).hasToString("repocare://devices/google-health?result=error");
        assertThat(connections.connections).isEmpty();
    }

    private static ProviderConnectionDocument connected(String uid, String healthUserId) {
        return new ProviderConnectionDocument(uid, "GOOGLE_HEALTH", "CONNECTED", healthUserId, null,
                GoogleHealthScopes.REQUESTED,
                GoogleHealthTestSupport.cipher().encrypt("refresh", GoogleHealthOAuthService.refreshTokenAssociatedData(uid)),
                null, null, null, null, null, null, NOW, null, NOW, NOW);
    }

    private static String state(String url) {
        return query(url).get("state");
    }

    private static Map<String, String> query(String url) {
        return UriComponentsBuilder.fromUriString(url).build().getQueryParams().toSingleValueMap().entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> java.net.URLDecoder.decode(
                        entry.getValue(), java.nio.charset.StandardCharsets.UTF_8)));
    }
}
