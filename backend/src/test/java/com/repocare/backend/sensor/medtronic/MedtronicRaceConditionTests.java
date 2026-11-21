package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemoryConnections;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemoryStates;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.MutableClock;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSyncResult;
import com.repocare.backend.sensor.medtronic.dto.ConnectMedtronicRequest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Stale operations must never override newer user decisions. Covers owner-scoped state consumption, superseded
 * completions, and the atomic NEEDS_REAUTH transition, including genuinely concurrent threads.
 */
class MedtronicRaceConditionTests {

    private static final Duration WAIT = Duration.ofSeconds(10);

    private final MedtronicSessionCodec codec = MedtronicTestSupport.codec();
    private final InMemoryStates states = new InMemoryStates();
    private final InMemoryConnections connections = new InMemoryConnections();
    private final MutableClock clock = new MutableClock(MedtronicTestSupport.NOW);
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private CareLinkBridgeClient bridge;
    private MedtronicOAuthService oauth;
    private MedtronicConnectionService connectionService;

    @BeforeEach
    void setUp() {
        bridge = mock(CareLinkBridgeClient.class);
        when(bridge.authorizeUrl(anyString(), anyString(), anyString())).thenAnswer(invocation ->
                new CareLinkBridgeClient.AuthorizeUrl(
                        "https://carelink-login.minimed.eu/authorize?state=" + invocation.getArgument(1),
                        "com.medtronic.carepartner"));
        oauth = new MedtronicOAuthService(MedtronicTestSupport.properties(), bridge, codec, states, connections,
                new SecureRandom(), clock);
        connectionService = new MedtronicConnectionService(connections, bridge, codec, clock);
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private String start(String uid) {
        oauth.startAuthorization(uid, new ConnectMedtronicRequest("carelink.user", null, null));
        ArgumentCaptor<String> state = ArgumentCaptor.forClass(String.class);
        verify(bridge, org.mockito.Mockito.atLeastOnce()).authorizeUrl(anyString(), state.capture(), anyString());
        return state.getValue();
    }

    private CareLinkSession stored(String uid) {
        return codec.openSession(uid, connections.get(uid).encryptedSession()).session();
    }

    private EncryptedValue putConnected(String uid, String marker) {
        EncryptedValue sealed = codec.sealSession(uid,
                MedtronicTestSupport.envelope("carelink.user", MedtronicTestSupport.session(marker)));
        connections.put(MedtronicTestSupport.connected(uid, sealed));
        return sealed;
    }

    private static CareLinkBridgeException reauth() {
        return new CareLinkBridgeException(CareLinkBridgeException.Kind.CARELINK, 502,
                CareLinkBridgeException.CODE_REAUTH_REQUIRED, false, true, null);
    }

    private static CareLinkSyncResult okResult() {
        return new CareLinkSyncResult(List.of(), null, false, "NGP", "OK", null, false, MedtronicTestSupport.NOW);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(WAIT.toMillis(), TimeUnit.MILLISECONDS)).as("latch").isTrue();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }

    // ==== OAuth state consumption ===============================================================================

    @Test
    void aWrongUserAttemptDoesNotConsumeTheOwnersState() {
        String stateOfA = start("uid-a");
        when(bridge.exchange(anyString(), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("A"));

        assertThatThrownBy(() -> oauth.completeAuthorization("uid-b", stateOfA, "code"))
                .isInstanceOfSatisfying(MedtronicAuthorizationException.class,
                        e -> assertThat(e.reason()).isEqualTo(MedtronicAuthorizationException.INVALID_STATE));
        assertThat(states.states).hasSize(1);

        oauth.completeAuthorization("uid-a", stateOfA, "code");

        assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
        assertThat(connections.get("uid-b")).isNull();
        assertThat(states.states).isEmpty();
    }

    @Test
    void anOwnedExpiredStateIsDeletedAndRejected() {
        String state = start("uid-a");
        clock.advance(Duration.ofMinutes(10));

        assertThatThrownBy(() -> oauth.completeAuthorization("uid-a", state, "code"))
                .isInstanceOf(MedtronicAuthorizationException.class);
        assertThat(states.states).isEmpty();
    }

    @Test
    void aWrongUserCannotBurnAnExpiredStateEither() {
        String state = start("uid-a");
        clock.advance(Duration.ofMinutes(11));

        assertThatThrownBy(() -> oauth.completeAuthorization("uid-b", state, "code"))
                .isInstanceOf(MedtronicAuthorizationException.class);
        assertThat(states.states).hasSize(1);   // only its owner (or expiry) removes it
    }

    @Test
    void concurrentCompletionsOfOneStateSucceedExactlyOnce() throws Exception {
        String state = start("uid-a");
        CountDownLatch go = new CountDownLatch(1);
        when(bridge.exchange(anyString(), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("A"));

        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            results.add(pool.submit(() -> {
                await(go);
                try {
                    oauth.completeAuthorization("uid-a", state, "code");
                    return true;
                } catch (MedtronicAuthorizationException rejected) {
                    return false;
                }
            }));
        }
        go.countDown();

        long successes = 0;
        for (Future<Boolean> result : results) {
            successes += result.get(WAIT.toMillis(), TimeUnit.MILLISECONDS) ? 1 : 0;
        }
        assertThat(successes).isEqualTo(1);
        verify(bridge, times(1)).exchange(anyString(), anyString(), anyString());
    }

    @Test
    void concurrentWrongUserAttemptsNeverBlockTheOwner() throws Exception {
        String stateOfA = start("uid-a");
        CountDownLatch go = new CountDownLatch(1);
        when(bridge.exchange(anyString(), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("A"));

        List<Future<Boolean>> attackers = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            attackers.add(pool.submit(() -> {
                await(go);
                try {
                    oauth.completeAuthorization("uid-b", stateOfA, "code");
                    return true;
                } catch (MedtronicAuthorizationException rejected) {
                    return false;
                }
            }));
        }
        go.countDown();
        for (Future<Boolean> attacker : attackers) {
            assertThat(attacker.get(WAIT.toMillis(), TimeUnit.MILLISECONDS)).isFalse();
        }

        oauth.completeAuthorization("uid-a", stateOfA, "code");
        assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
        assertThat(connections.get("uid-b")).isNull();
    }

    // ==== superseded completions =================================================================================

    @Test
    void aCompletionStartedBeforeADisconnectCannotReconnectTheUser() {
        putConnected("uid-a", "OLD");
        String state = start("uid-a");
        when(bridge.exchange(anyString(), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("LATE"));
        clock.advance(Duration.ofSeconds(5));
        connectionService.disconnect("uid-a");
        clock.advance(Duration.ofSeconds(5));

        assertThatThrownBy(() -> oauth.completeAuthorization("uid-a", state, "code"))
                .isInstanceOfSatisfying(MedtronicAuthorizationException.class,
                        e -> assertThat(e.reason()).isEqualTo(MedtronicAuthorizationException.SUPERSEDED));
        assertThat(connections.get("uid-a").status()).isEqualTo("DISCONNECTED");
        assertThat(connections.get("uid-a").encryptedSession()).isNull();
    }

    @Test
    void anOlderAttemptCannotReplaceANewerReconnect() {
        String older = start("uid-a");
        clock.advance(Duration.ofSeconds(5));
        String newer = start("uid-a");
        when(bridge.exchange(eq("code-new"), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("NEW"));
        when(bridge.exchange(eq("code-old"), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("OLD"));
        clock.advance(Duration.ofSeconds(5));
        oauth.completeAuthorization("uid-a", newer, "code-new");
        clock.advance(Duration.ofSeconds(5));

        assertThatThrownBy(() -> oauth.completeAuthorization("uid-a", older, "code-old"))
                .isInstanceOfSatisfying(MedtronicAuthorizationException.class,
                        e -> assertThat(e.reason()).isEqualTo(MedtronicAuthorizationException.SUPERSEDED));
        assertThat(stored("uid-a").refreshToken()).isEqualTo("refresh-NEW");
    }

    @Test
    void aReconnectStartedWhileConnectedOrBeforeAReauthSignalStillCompletes() {
        putConnected("uid-a", "OLD");                         // connected an hour ago
        String state = start("uid-a");
        clock.advance(Duration.ofSeconds(5));
        // The old session is rejected while the user is signing in again: reauth is not a user decision.
        connections.markNotConnected("uid-a", "MEDTRONIC", ProviderConnectionDocument.STATUS_NEEDS_REAUTH,
                "CARELINK_REAUTH_REQUIRED", clock.instant());
        when(bridge.exchange(anyString(), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("NEW"));

        oauth.completeAuthorization("uid-a", state, "code");

        assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
        assertThat(stored("uid-a").refreshToken()).isEqualTo("refresh-NEW");
    }

    /**
     * Two overlapping attempts: the first to COMPLETE becomes the connection, and the other is rejected as
     * SUPERSEDED, because a reconnect committed after it started. Never both, never a mix.
     */
    @Test
    void overlappingCompletionsKeepExactlyTheFirstCommittedSession() throws Exception {
        for (boolean newerFirst : new boolean[] {true, false}) {
            connections.connections.clear();
            states.states.clear();
            String older = start("uid-a");
            clock.advance(Duration.ofSeconds(1));
            String newer = start("uid-a");
            clock.advance(Duration.ofSeconds(1));
            CountDownLatch firstDone = new CountDownLatch(1);
            when(bridge.exchange(eq("code-old"), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("OLD"));
            when(bridge.exchange(eq("code-new"), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("NEW"));

            Callable<String> completeOlder = () -> {
                if (newerFirst) {
                    await(firstDone);
                }
                try {
                    oauth.completeAuthorization("uid-a", older, "code-old");
                    return "OK";
                } catch (MedtronicAuthorizationException rejected) {
                    return rejected.reason();
                } finally {
                    if (!newerFirst) {
                        firstDone.countDown();
                    }
                }
            };
            Callable<String> completeNewer = () -> {
                if (!newerFirst) {
                    await(firstDone);
                }
                try {
                    oauth.completeAuthorization("uid-a", newer, "code-new");
                    return "OK";
                } catch (MedtronicAuthorizationException rejected) {
                    return rejected.reason();
                } finally {
                    if (newerFirst) {
                        firstDone.countDown();
                    }
                }
            };
            Future<String> olderResult = pool.submit(completeOlder);
            Future<String> newerResult = pool.submit(completeNewer);
            String olderOutcome = olderResult.get(WAIT.toMillis(), TimeUnit.MILLISECONDS);
            String newerOutcome = newerResult.get(WAIT.toMillis(), TimeUnit.MILLISECONDS);

            String winner = newerFirst ? "refresh-NEW" : "refresh-OLD";
            assertThat(stored("uid-a").refreshToken()).as("newerFirst=" + newerFirst).isEqualTo(winner);
            assertThat(newerFirst ? olderOutcome : newerOutcome).isEqualTo(MedtronicAuthorizationException.SUPERSEDED);
            assertThat(newerFirst ? newerOutcome : olderOutcome).isEqualTo("OK");
        }
    }

    // ==== atomic NEEDS_REAUTH ====================================================================================

    @Test
    void aStaleReauthSignalCannotOverrideASessionRotation() {
        putConnected("uid-a", "OLD");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            // Another sync rotated the session meanwhile (compare-and-set on the old one).
            EncryptedValue current = connections.get("uid-a").encryptedSession();
            EncryptedValue rotated = codec.sealSession("uid-a",
                    MedtronicTestSupport.envelope("carelink.user", MedtronicTestSupport.session("ROTATED")));
            assertThat(connections.replaceEncryptedSession("uid-a", "MEDTRONIC", current, rotated, Instant.now()))
                    .isTrue();
            throw reauth();
        });

        assertThatThrownBy(() -> connectionService.fetchLatestReadings("uid-a", null))
                .isInstanceOf(CareLinkBridgeException.class);

        assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
        assertThat(stored("uid-a").refreshToken()).isEqualTo("refresh-ROTATED");
    }

    @Test
    void aStaleReauthSignalCannotOverrideADisconnect() {
        putConnected("uid-a", "OLD");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            connectionService.disconnect("uid-a");
            throw reauth();
        });

        assertThatThrownBy(() -> connectionService.fetchLatestReadings("uid-a", null))
                .isInstanceOf(CareLinkBridgeException.class);

        assertThat(connections.get("uid-a").status()).isEqualTo("DISCONNECTED");
        assertThat(connections.get("uid-a").statusReason()).isEqualTo("USER_DISCONNECTED");
    }

    @Test
    void concurrentReconnectWinsOverAStaleReauthFromAnotherThread() throws Exception {
        putConnected("uid-a", "OLD");
        CountDownLatch inFlight = new CountDownLatch(1);
        CountDownLatch reconnected = new CountDownLatch(1);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            inFlight.countDown();
            await(reconnected);      // the bridge call is still running while the user reconnects
            throw reauth();
        });
        when(bridge.exchange(anyString(), anyString(), anyString())).thenReturn(MedtronicTestSupport.session("NEW"));
        String state = start("uid-a");

        Future<Throwable> sync = pool.submit(() -> {
            try {
                connectionService.fetchLatestReadings("uid-a", null);
                return null;
            } catch (RuntimeException exception) {
                return exception;
            }
        });
        await(inFlight);
        Future<?> reconnect = pool.submit(() -> {
            oauth.completeAuthorization("uid-a", state, "code");
            reconnected.countDown();
        });
        reconnect.get(WAIT.toMillis(), TimeUnit.MILLISECONDS);

        assertThat(sync.get(WAIT.toMillis(), TimeUnit.MILLISECONDS)).isInstanceOf(CareLinkBridgeException.class);
        assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
        assertThat(stored("uid-a").refreshToken()).isEqualTo("refresh-NEW");
    }

    @Test
    void concurrentRefreshesNeverLeaveAStaleOrMissingSession() throws Exception {
        putConnected("uid-a", "S0");
        AtomicInteger counter = new AtomicInteger();
        CountDownLatch bothInFlight = new CountDownLatch(2);
        when(bridge.refresh(any())).thenAnswer(invocation -> {
            int n = counter.incrementAndGet();
            bothInFlight.countDown();
            await(bothInFlight);
            return MedtronicTestSupport.session("R" + n);
        });

        Future<?> first = pool.submit(() -> connectionService.refreshSession("uid-a"));
        Future<?> second = pool.submit(() -> connectionService.refreshSession("uid-a"));
        first.get(WAIT.toMillis(), TimeUnit.MILLISECONDS);
        second.get(WAIT.toMillis(), TimeUnit.MILLISECONDS);

        // Both started from S0; compare-and-set lets exactly one result win and never reverts to S0.
        assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
        assertThat(stored("uid-a").refreshToken()).isIn("refresh-R1", "refresh-R2");
    }

    @Test
    void aGenuineReauthStillMovesToNeedsReauth() {
        putConnected("uid-a", "OLD");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenThrow(reauth());

        assertThatThrownBy(() -> connectionService.fetchLatestReadings("uid-a", null))
                .isInstanceOf(CareLinkBridgeException.class);

        assertThat(connections.get("uid-a").status()).isEqualTo("NEEDS_REAUTH");
        assertThat(connections.get("uid-a").encryptedSession()).isNull();
    }

    @Test
    void anUnrelatedSuccessfulSyncIsUnaffectedByTheseGuards() {
        EncryptedValue sealed = putConnected("uid-a", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenReturn(okResult());

        connectionService.fetchLatestReadings("uid-a", null);

        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(sealed);
    }
}
