package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.sensor.medtronic.MedtronicConnectionService.FetchResult;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemoryConnections;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.MutableClock;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkReading;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSyncResult;
import com.repocare.backend.sensor.medtronic.dto.MedtronicStatusResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MedtronicConnectionServiceTests {

    private final MedtronicSessionCodec codec = MedtronicTestSupport.codec();
    private final InMemoryConnections connections = new InMemoryConnections();
    private final MutableClock clock = new MutableClock(MedtronicTestSupport.NOW);
    private CareLinkBridgeClient bridge;
    private MedtronicConnectionService service;

    private static final CareLinkReading READING = new CareLinkReading("medtronic_carelink", 120, "Flat",
            Instant.parse("2026-11-21T09:55:00Z"), "sg-1795168500000");

    @BeforeEach
    void setUp() {
        bridge = mock(CareLinkBridgeClient.class);
        service = new MedtronicConnectionService(connections, bridge, codec, clock);
    }

    private EncryptedValue connect(String uid, String username, String marker) {
        EncryptedValue sealed = codec.sealSession(uid,
                MedtronicTestSupport.envelope(username, MedtronicTestSupport.session(marker)));
        connections.put(MedtronicTestSupport.connected(uid, sealed));
        return sealed;
    }

    private CareLinkSession stored(String uid) {
        return codec.openSession(uid, connections.get(uid).encryptedSession()).session();
    }

    private static CareLinkSyncResult result(CareLinkSession refreshed) {
        return new CareLinkSyncResult(List.of(READING), refreshed, refreshed != null, "NGP_BLE", "OK",
                Instant.parse("2026-11-21T09:59:00Z"), false, MedtronicTestSupport.NOW);
    }

    private static CareLinkBridgeException careLink(String code, boolean retryable, boolean reauth,
            CareLinkSession refreshed) {
        return new CareLinkBridgeException(CareLinkBridgeException.Kind.CARELINK, 502, code, retryable, reauth,
                refreshed);
    }

    // ---- status ---------------------------------------------------------------------------------------------

    @Test
    void statusReportsWhetherThisBackendSyncsAutomatically() {
        connect("uid-a", "user", "A");

        assertThat(service.status("uid-a").automaticSync()).isFalse();
        assertThat(service.status("uid-new").automaticSync()).isFalse();

        var scheduled = new MedtronicConnectionService(connections, bridge, codec, clock, true);
        assertThat(scheduled.status("uid-a").automaticSync()).isTrue();
        assertThat(scheduled.status("uid-a").status()).isEqualTo("CONNECTED");
        // Not-connected users see it too, so the app can explain what connecting will do.
        assertThat(scheduled.status("uid-new").automaticSync()).isTrue();
    }

    @Test
    void statusOfANewUserIsNotConnected() {
        assertThat(service.status("uid-a").status()).isEqualTo("NOT_CONNECTED");
    }

    @Test
    void statusNeverExposesTheUsernameOrTokens() {
        connect("uid-a", "carelink.user", "A");
        MedtronicStatusResponse status = service.status("uid-a");

        assertThat(status.status()).isEqualTo("CONNECTED");
        assertThat(status.toString()).doesNotContain("carelink.user", "access-A", "refresh-A");
    }

    @Test
    void connectedWithoutASessionIsReportedAsNeedsReauth() {
        connections.put(MedtronicTestSupport.connected("uid-a", null));
        assertThat(service.status("uid-a").status()).isEqualTo("NEEDS_REAUTH");
    }

    // ---- disconnect -----------------------------------------------------------------------------------------

    @Test
    void disconnectDeletesTheSessionAndKeepsEverythingElse() {
        connect("uid-a", "carelink.user", "A");
        ProviderConnectionDocument before = connections.get("uid-a");
        connections.put(new ProviderConnectionDocument(before.uid(), before.provider(), before.status(), null, null,
                null, null, null, Map.of("blood-glucose", new MetricSyncState("HAS_DATA", "CGM",
                MedtronicTestSupport.NOW, null, null, null, 288L)), MedtronicTestSupport.NOW, "SUCCESS", null, null,
                before.connectedAt(), null, before.createdAt(), before.updatedAt(), before.encryptedSession()));

        MedtronicStatusResponse status = service.disconnect("uid-a");

        ProviderConnectionDocument after = connections.get("uid-a");
        assertThat(status.status()).isEqualTo("DISCONNECTED");
        assertThat(status.statusReason()).isEqualTo("USER_DISCONNECTED");
        assertThat(after.encryptedSession()).isNull();
        // Sync checkpoints and last-sync facts survive: disconnect is not a data deletion.
        assertThat(after.metrics()).containsKey("blood-glucose");
        assertThat(after.lastSyncAt()).isEqualTo(MedtronicTestSupport.NOW);
        assertThat(after.disconnectedAt()).isEqualTo(MedtronicTestSupport.NOW);
        verifyNoInteractions(bridge);
    }

    @Test
    void disconnectIsIdempotentAndScopedToTheCaller() {
        connect("uid-b", "user.b", "B");

        assertThat(service.disconnect("uid-a").status()).isEqualTo("NOT_CONNECTED");
        service.disconnect("uid-a");

        assertThat(connections.get("uid-a")).isNull();
        assertThat(connections.get("uid-b").status()).isEqualTo("CONNECTED");
        assertThat(connections.get("uid-b").encryptedSession()).isNotNull();
    }

    // ---- using the session ----------------------------------------------------------------------------------

    @Test
    void aSyncWithoutRefreshDoesNotRewriteTheSession() {
        EncryptedValue sealed = connect("uid-a", "carelink.user", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenReturn(result(null));

        FetchResult fetched = service.fetchLatestReadings("uid-a", 288);

        assertThat(fetched.readings()).containsExactly(READING);
        assertThat(fetched.toString()).doesNotContain("access-A", "refresh-A");
        verify(bridge).sync(eq("carelink.user"), any(), eq("EU"), eq("sa"), eq(288));
        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(sealed);
    }

    @Test
    void aRotatedRefreshTokenIsPersistedImmediately() {
        connect("uid-a", "carelink.user", "OLD");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenReturn(result(MedtronicTestSupport.session("NEW")));

        service.fetchLatestReadings("uid-a", null);

        assertThat(stored("uid-a").refreshToken()).isEqualTo("refresh-NEW");
        assertThat(stored("uid-a").accessToken()).isEqualTo("access-NEW");
        assertThat(codec.openSession("uid-a", connections.get("uid-a").encryptedSession()).username())
                .isEqualTo("carelink.user");
    }

    @Test
    void aRefreshedSessionIsPersistedEvenWhenTheCallFails() {
        connect("uid-a", "carelink.user", "OLD");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenThrow(
                careLink("CARELINK_BAD_RESPONSE", true, false, MedtronicTestSupport.session("NEW")));

        assertThatThrownBy(() -> service.fetchLatestReadings("uid-a", null)).isInstanceOf(CareLinkBridgeException.class);

        assertThat(stored("uid-a").refreshToken()).isEqualTo("refresh-NEW");
        assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
    }

    @Test
    void refreshSessionPersistsTheNewSession() {
        connect("uid-a", "carelink.user", "OLD");
        when(bridge.refresh(any())).thenReturn(MedtronicTestSupport.session("NEW"));

        service.refreshSession("uid-a");

        assertThat(stored("uid-a").refreshToken()).isEqualTo("refresh-NEW");
    }

    @Test
    void onlyCareLinksReauthSignalMovesToNeedsReauth() {
        connect("uid-a", "carelink.user", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenThrow(careLink(CareLinkBridgeException.CODE_REAUTH_REQUIRED, false, true, null));

        assertThatThrownBy(() -> service.fetchLatestReadings("uid-a", null)).isInstanceOf(CareLinkBridgeException.class);

        ProviderConnectionDocument after = connections.get("uid-a");
        assertThat(after.status()).isEqualTo("NEEDS_REAUTH");
        assertThat(after.statusReason()).isEqualTo("CARELINK_REAUTH_REQUIRED");
        assertThat(after.encryptedSession()).isNull();

        // ...and from then on the bridge is not called again until the user reconnects (no retry loop).
        assertThatThrownBy(() -> service.fetchLatestReadings("uid-a", null))
                .isInstanceOfSatisfying(MedtronicConflictException.class,
                        e -> assertThat(e.reason()).isEqualTo("NEEDS_REAUTH"));
        verify(bridge, org.mockito.Mockito.times(1)).sync(anyString(), any(), anyString(), anyString(), any());
    }

    @Test
    void outagesTimeoutsAndBadRequestsNeverDropTheSession() {
        EncryptedValue sealed = connect("uid-a", "carelink.user", "A");
        List<CareLinkBridgeException> failures = List.of(
                CareLinkBridgeException.unavailable(),
                CareLinkBridgeException.malformed(200),
                new CareLinkBridgeException(CareLinkBridgeException.Kind.BRIDGE_AUTH_REJECTED, 401,
                        "BRIDGE_UNAUTHORIZED", false, false, null),
                new CareLinkBridgeException(CareLinkBridgeException.Kind.BAD_REQUEST, 400, "BRIDGE_INVALID_REQUEST",
                        false, false, null),
                careLink("CARELINK_RATE_LIMITED", true, false, null),
                careLink("CARELINK_NETWORK_ERROR", true, false, null));
        for (CareLinkBridgeException failure : failures) {
            // doThrow, not when(...): re-stubbing via when() would invoke the previous throwing stub.
            org.mockito.Mockito.doThrow(failure).when(bridge).sync(anyString(), any(), anyString(), anyString(), any());

            assertThatThrownBy(() -> service.fetchLatestReadings("uid-a", null)).isSameAs(failure);

            assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
            assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(sealed);
        }
    }

    @Test
    void aRefreshFinishingAfterDisconnectCannotRestoreAccess() {
        connect("uid-a", "carelink.user", "OLD");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            service.disconnect("uid-a");    // the user disconnects while the bridge call is in flight
            return result(MedtronicTestSupport.session("NEW"));
        });

        service.fetchLatestReadings("uid-a", null);

        assertThat(connections.get("uid-a").status()).isEqualTo("DISCONNECTED");
        assertThat(connections.get("uid-a").encryptedSession()).isNull();
    }

    @Test
    void aRefreshFinishingAfterAReconnectCannotOverwriteTheNewerSession() {
        connect("uid-a", "carelink.user", "OLD");
        EncryptedValue[] newer = new EncryptedValue[1];
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            newer[0] = connect("uid-a", "carelink.user", "RECONNECTED");
            return result(MedtronicTestSupport.session("STALE-REFRESH"));
        });

        service.fetchLatestReadings("uid-a", null);

        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(newer[0]);
        assertThat(stored("uid-a").refreshToken()).isEqualTo("refresh-RECONNECTED");
    }

    @Test
    void aReauthSignalForAnOldSessionDoesNotBreakANewerReconnect() {
        connect("uid-a", "carelink.user", "OLD");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            connect("uid-a", "carelink.user", "RECONNECTED");
            throw careLink(CareLinkBridgeException.CODE_REAUTH_REQUIRED, false, true, null);
        });

        assertThatThrownBy(() -> service.fetchLatestReadings("uid-a", null)).isInstanceOf(CareLinkBridgeException.class);

        assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
        assertThat(stored("uid-a").refreshToken()).isEqualTo("refresh-RECONNECTED");
    }

    @Test
    void notConnectedOrReauthUsersNeverReachTheBridge() {
        assertThatThrownBy(() -> service.fetchLatestReadings("uid-a", null))
                .isInstanceOfSatisfying(MedtronicConflictException.class,
                        e -> assertThat(e.reason()).isEqualTo("NOT_CONNECTED"));
        connect("uid-b", "user.b", "B");
        service.disconnect("uid-b");
        assertThatThrownBy(() -> service.refreshSession("uid-b"))
                .isInstanceOfSatisfying(MedtronicConflictException.class,
                        e -> assertThat(e.reason()).isEqualTo("NOT_CONNECTED"));
        verifyNoInteractions(bridge);
    }

    @Test
    void anUnreadableSessionIsReportedButNeverDeleted() {
        // B's ciphertext copied into A's document: bound to B, so it cannot be opened for A.
        EncryptedValue foreign = codec.sealSession("uid-b",
                MedtronicTestSupport.envelope("user.b", MedtronicTestSupport.session("B")));
        connections.put(MedtronicTestSupport.connected("uid-a", foreign));

        assertThatThrownBy(() -> service.fetchLatestReadings("uid-a", null))
                .isInstanceOfSatisfying(MedtronicConflictException.class,
                        e -> assertThat(e.reason()).isEqualTo("SESSION_UNREADABLE"));
        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(foreign);
        verifyNoInteractions(bridge);
    }

    @Test
    void aSessionSealedWithARetiredKeyIsReSealedWithTheActiveKey() {
        MedtronicSessionCodec old = MedtronicTestSupport.codec(MedtronicTestSupport.KEY_ONE, "m1");
        MedtronicSessionCodec rotated = MedtronicTestSupport.codec(
                MedtronicTestSupport.KEY_ONE + "," + MedtronicTestSupport.KEY_TWO, "m2");
        connections.put(MedtronicTestSupport.connected("uid-a",
                old.sealSession("uid-a", MedtronicTestSupport.envelope("carelink.user",
                        MedtronicTestSupport.session("A")))));
        MedtronicConnectionService rotatingService = new MedtronicConnectionService(connections, bridge, rotated,
                clock);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenReturn(result(null));

        rotatingService.fetchLatestReadings("uid-a", null);

        assertThat(connections.get("uid-a").encryptedSession().keyId()).isEqualTo("m2");
        assertThat(rotated.openSession("uid-a", connections.get("uid-a").encryptedSession()).session().refreshToken())
                .isEqualTo("refresh-A");
    }

    @Test
    void eachUserIsSyncedWithOnlyTheirOwnSessionAndUsername() {
        connect("uid-a", "user.a", "A");
        connect("uid-b", "user.b", "B");
        when(bridge.sync(eq("user.a"), any(), anyString(), anyString(), any()))
                .thenReturn(result(MedtronicTestSupport.session("A2")));
        when(bridge.sync(eq("user.b"), any(), anyString(), anyString(), any())).thenReturn(result(null));

        service.fetchLatestReadings("uid-a", null);
        service.fetchLatestReadings("uid-b", null);

        verify(bridge).sync(eq("user.a"), eq(MedtronicTestSupport.session("A")), anyString(), anyString(), any());
        verify(bridge).sync(eq("user.b"), eq(MedtronicTestSupport.session("B")), anyString(), anyString(), any());
        assertThat(stored("uid-a").refreshToken()).isEqualTo("refresh-A2");
        assertThat(stored("uid-b").refreshToken()).isEqualTo("refresh-B");
    }
}
