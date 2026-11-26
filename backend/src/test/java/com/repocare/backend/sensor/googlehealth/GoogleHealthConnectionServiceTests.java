package com.repocare.backend.sensor.googlehealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GoogleHealthConnectionServiceTests {

    private static final Instant NOW = Instant.parse("2026-11-12T10:00:00Z");

    private final InMemoryProviderConnectionRepository connections = new InMemoryProviderConnectionRepository();
    private final GoogleHealthOAuthClient oauthClient = mock(GoogleHealthOAuthClient.class);
    private final GoogleHealthTokenCipher cipher = GoogleHealthTestSupport.cipher();
    private final GoogleHealthConnectionService service =
            new GoogleHealthConnectionService(connections, oauthClient, cipher, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void statusIsNotConnectedWithoutARecord() {
        var status = service.status("uid-1");

        assertThat(status.status()).isEqualTo("NOT_CONNECTED");
        assertThat(status.metrics()).isEmpty();
        assertThat(status.dataDeletion().status()).isEqualTo("NONE");
    }

    @Test
    void statusExposesShortScopesAndMetricsButNoTokens() {
        connections.put(connected(Map.of("steps", new MetricSyncState("HAS_DATA", "google-wearables",
                NOW, NOW, NOW, null, 10L))));

        var status = service.status("uid-1");

        assertThat(status.status()).isEqualTo("CONNECTED");
        assertThat(status.grantedScopes()).containsExactly(
                "activity_and_fitness.readonly", "health_metrics_and_measurements.readonly", "sleep.readonly");
        assertThat(status.metrics()).singleElement().satisfies(metric -> {
            assertThat(metric.metric()).isEqualTo("steps");
            assertThat(metric.availability()).isEqualTo("HAS_DATA");
        });
        assertThat(status.toString()).doesNotContain("ciphertext").doesNotContain("health-1");
    }

    @Test
    void unsupportedCausedByARejectedFilterIsReportedAsUnknownUntilRetried() {
        connections.put(connected(Map.of(
                "hrv_samples", new MetricSyncState("UNSUPPORTED", "all-sources", null, NOW, null,
                        "INVALID_DATA_POINT_FILTER", 0L),
                "glucose_samples", new MetricSyncState("UNSUPPORTED", null, null, NOW, null, "INVALID_ARGUMENT", 0L))));

        var status = service.status("uid-1");

        assertThat(status.metrics()).extracting("metric", "availability").containsExactly(
                org.assertj.core.groups.Tuple.tuple("glucose_samples", "UNSUPPORTED"),
                org.assertj.core.groups.Tuple.tuple("hrv_samples", "UNKNOWN"));
    }

    @Test
    void disconnectRevokesDeletesTokenReleasesLinkAndKeepsCheckpoints() {
        connections.put(connected(Map.of("steps", new MetricSyncState("HAS_DATA", null, NOW, NOW, NOW, null, 1L))));
        connections.links.put("GOOGLE_HEALTH_health-1", "uid-1");

        var status = service.disconnect("uid-1");

        verify(oauthClient).revoke("refresh-secret");
        assertThat(status.status()).isEqualTo("DISCONNECTED");
        ProviderConnectionDocument stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
        assertThat(stored.encryptedRefreshToken()).isNull();
        assertThat(stored.disconnectedAt()).isEqualTo(NOW);
        assertThat(stored.metrics()).containsKey("steps");
        assertThat(connections.links).isEmpty();
    }

    @Test
    void disconnectStillCompletesLocallyWhenRevocationFails() {
        connections.put(connected(Map.of()));
        doThrow(new GoogleHealthApiException(503, "UNAVAILABLE")).when(oauthClient).revoke("refresh-secret");

        assertThat(service.disconnect("uid-1").status()).isEqualTo("DISCONNECTED");
        assertThat(connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().encryptedRefreshToken()).isNull();
    }

    @Test
    void disconnectWithoutConnectionIsANoOp() {
        assertThat(service.disconnect("uid-1").status()).isEqualTo("NOT_CONNECTED");
        verifyNoInteractions(oauthClient);
    }

    @Test
    void accessGrantRefreshesWithoutPersistingAccessToken() {
        connections.put(connected(Map.of()));
        when(oauthClient.refresh("refresh-secret"))
                .thenReturn(new GoogleHealthOAuthClient.Tokens("access-1", null, 3599, ""));

        var grant = service.accessGrant("uid-1");

        assertThat(grant.accessToken()).isEqualTo("access-1");
        assertThat(grant.toString()).doesNotContain("access-1");
    }

    @Test
    void invalidGrantMovesConnectionToNeedsReauth() {
        connections.put(connected(Map.of()));
        when(oauthClient.refresh("refresh-secret")).thenThrow(new GoogleHealthApiException(400, "invalid_grant"));

        assertThatThrownBy(() -> service.accessGrant("uid-1"))
                .isInstanceOf(GoogleHealthConflictException.class)
                .extracting("reason").isEqualTo("NEEDS_REAUTH");
        ProviderConnectionDocument stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
        assertThat(stored.status()).isEqualTo("NEEDS_REAUTH");
        assertThat(stored.encryptedRefreshToken()).isNull();
        assertThat(service.status("uid-1").status()).isEqualTo("NEEDS_REAUTH");
    }

    // ---- GH-1: only invalid_grant needs a reconnect ------------------------------------------------------------------

    @Test
    void invalidClientFromTheTokenEndpointKeepsTheTokenAndTheConnection() {
        connections.put(connected(Map.of()));
        var tokenBefore = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().encryptedRefreshToken();
        when(oauthClient.refresh("refresh-secret")).thenThrow(new GoogleHealthApiException(401, "invalid_client"));

        assertThatThrownBy(() -> service.accessGrant("uid-1"))
                .isInstanceOfSatisfying(GoogleHealthApiException.class, exception -> {
                    assertThat(exception.httpStatus()).isEqualTo(401);
                    assertThat(exception.reason()).isEqualTo("invalid_client");
                });
        ProviderConnectionDocument stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
        assertThat(stored.status()).isEqualTo("CONNECTED");
        assertThat(stored.encryptedRefreshToken()).isEqualTo(tokenBefore);
        assertThat(service.status("uid-1").status()).isEqualTo("CONNECTED");
    }

    @Test
    void anyOtherTokenEndpointClientErrorAlsoKeepsTheToken() {
        for (var failure : new GoogleHealthApiException[] {new GoogleHealthApiException(401, "HTTP_401"),
                new GoogleHealthApiException(400, "invalid_request"), new GoogleHealthApiException(403, "HTTP_403")}) {
            connections.put(connected(Map.of()));
            doThrow(failure).when(oauthClient).refresh("refresh-secret");

            assertThatThrownBy(() -> service.accessGrant("uid-1")).isSameAs(failure);
            ProviderConnectionDocument stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
            assertThat(stored.status()).isEqualTo("CONNECTED");
            assertThat(stored.encryptedRefreshToken()).isNotNull();
        }
    }

    // ---- GH-4: a decryption failure is never a reconnect -------------------------------------------------------------

    @Test
    void tokenEncryptedWithARemovedKeyIsUnavailableNotNeedsReauthAndIsKept() {
        GoogleHealthTokenCipher withTwoKeys = new GoogleHealthTokenCipher(
                GoogleHealthTestSupport.KEY_ONE + "," + GoogleHealthTestSupport.KEY_TWO, "k2",
                new java.security.SecureRandom());
        var encryptedWithK2 = withTwoKeys.encrypt("refresh-secret",
                GoogleHealthOAuthService.refreshTokenAssociatedData("uid-1"));
        connections.put(connectedWith(encryptedWithK2));

        // The service's cipher only knows k1: k2 was removed from REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS.
        assertThatThrownBy(() -> service.accessGrant("uid-1"))
                .isInstanceOfSatisfying(GoogleHealthTokenKeyUnavailableException.class,
                        exception -> assertThat(exception.keyId()).isEqualTo("k2"));
        ProviderConnectionDocument stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
        assertThat(stored.status()).isEqualTo("CONNECTED");
        assertThat(stored.encryptedRefreshToken()).isEqualTo(encryptedWithK2);
        verifyNoInteractions(oauthClient);

        // Restoring the key recovers the user without a reconnect.
        var restored = new GoogleHealthConnectionService(connections, oauthClient, withTwoKeys,
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(oauthClient.refresh("refresh-secret"))
                .thenReturn(new GoogleHealthOAuthClient.Tokens("access-1", null, 3599, ""));
        assertThat(restored.accessGrant("uid-1").accessToken()).isEqualTo("access-1");
    }

    @Test
    void storedTokenWithoutKeyIdIsUnavailableInsteadOfANullPointer() {
        var valid = cipher.encrypt("refresh-secret", GoogleHealthOAuthService.refreshTokenAssociatedData("uid-1"));
        connections.put(connectedWith(new com.repocare.backend.firebase.document.EncryptedValue(null, valid.iv(),
                valid.ciphertext())));

        assertThatThrownBy(() -> service.accessGrant("uid-1"))
                .isInstanceOfSatisfying(GoogleHealthTokenKeyUnavailableException.class,
                        exception -> assertThat(exception.keyId()).isNull());
        assertThat(connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().status()).isEqualTo("CONNECTED");
    }

    // ---- GH-5: a disconnect during a sync is never undone -------------------------------------------------------------

    @Test
    void rotatedRefreshTokenIsNotWrittenBackAfterADisconnectDuringTheRefresh() {
        connections.put(connected(Map.of()));
        when(oauthClient.refresh("refresh-secret")).thenAnswer(invocation -> {
            // The user disconnects while Google is answering the refresh.
            connections.markNotConnected("uid-1", "GOOGLE_HEALTH", "DISCONNECTED", "USER_DISCONNECTED", NOW);
            return new GoogleHealthOAuthClient.Tokens("access-1", "new-refresh-token", 3599, "");
        });

        service.accessGrant("uid-1");

        ProviderConnectionDocument stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow();
        assertThat(stored.status()).isEqualTo("DISCONNECTED");
        assertThat(stored.encryptedRefreshToken()).isNull();
    }

    @Test
    void rotatedRefreshTokenIsStoredWhileStillConnected() {
        connections.put(connected(Map.of()));
        when(oauthClient.refresh("refresh-secret"))
                .thenReturn(new GoogleHealthOAuthClient.Tokens("access-1", "new-refresh-token", 3599, ""));

        service.accessGrant("uid-1");

        var stored = connections.find("uid-1", "GOOGLE_HEALTH").orElseThrow().encryptedRefreshToken();
        assertThat(cipher.decrypt(stored, GoogleHealthOAuthService.refreshTokenAssociatedData("uid-1")))
                .isEqualTo("new-refresh-token");
    }

    @Test
    void accessGrantRequiresAConnection() {
        assertThatThrownBy(() -> service.accessGrant("uid-1"))
                .isInstanceOf(GoogleHealthConflictException.class)
                .extracting("reason").isEqualTo("NOT_CONNECTED");
    }

    private ProviderConnectionDocument connectedWith(com.repocare.backend.firebase.document.EncryptedValue token) {
        return new ProviderConnectionDocument("uid-1", "GOOGLE_HEALTH", "CONNECTED", "health-1", null,
                GoogleHealthScopes.REQUESTED, token, null, Map.of(), null, null, null, null, NOW, null, NOW, NOW);
    }

    private ProviderConnectionDocument connected(Map<String, MetricSyncState> metrics) {
        return new ProviderConnectionDocument("uid-1", "GOOGLE_HEALTH", "CONNECTED", "health-1", null,
                GoogleHealthScopes.REQUESTED,
                cipher.encrypt("refresh-secret", GoogleHealthOAuthService.refreshTokenAssociatedData("uid-1")),
                null, metrics, null, null, null, null, NOW, null, NOW, NOW);
    }
}
