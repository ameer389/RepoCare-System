package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.SyncSchedule;
import com.repocare.backend.firebase.repository.ProviderSyncLease;
import com.repocare.backend.sensor.medtronic.MedtronicGlucoseService.RunOutcome;
import com.repocare.backend.sensor.medtronic.MedtronicSyncScheduler.TickSummary;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemoryConnections;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemorySamples;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.MutableClock;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkReading;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSyncResult;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Milestone 4: server-owned background sync. No HTTP and no Flutter involved anywhere: the scheduler alone drives
 * every sync here, which is exactly the "app closed" situation.
 */
class MedtronicSchedulerTests {

    private static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");

    private final MedtronicSessionCodec codec = MedtronicTestSupport.codec();
    private final InMemoryConnections connections = new InMemoryConnections();
    private final InMemorySamples samples = new InMemorySamples(connections);
    private final MutableClock clock = new MutableClock(NOW);
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private CareLinkBridgeClient bridge;

    /** Jitter source fixed at the midpoint: every jittered delay is exactly its base value. */
    private static final RandomGenerator NO_JITTER = fixed(0.5);

    private static RandomGenerator fixed(double value) {
        return new RandomGenerator() {
            @Override
            public long nextLong() {
                return 0;
            }

            @Override
            public double nextDouble() {
                return value;
            }
        };
    }

    @BeforeEach
    void setUp() {
        bridge = mock(CareLinkBridgeClient.class);
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    // ---- fixtures -----------------------------------------------------------------------------------------------

    private static MedtronicProperties.Scheduler scheduler(int batch, int concurrency) {
        return new MedtronicProperties.Scheduler(true, Duration.ofSeconds(60), Duration.ofMinutes(5), batch,
                concurrency, Duration.ofMinutes(3), Duration.ofMinutes(60), Duration.ofSeconds(20));
    }

    private static MedtronicProperties properties(MedtronicProperties.Scheduler scheduler) {
        return new MedtronicProperties(true, "http://127.0.0.1:4100", MedtronicTestSupport.BRIDGE_TOKEN,
                MedtronicTestSupport.KEY_ONE, "m1", "EU", "sa", null, null, null, false, null, scheduler);
    }

    private MedtronicGlucoseService service(MedtronicProperties properties, RandomGenerator random) {
        return new MedtronicGlucoseService(new MedtronicConnectionService(connections, bridge, codec, clock),
                connections, samples, properties, clock, random, meters);
    }

    private MedtronicSyncScheduler newScheduler(int batch, int concurrency) {
        MedtronicProperties properties = properties(scheduler(batch, concurrency));
        return new MedtronicSyncScheduler(service(properties, NO_JITTER), connections, properties.scheduler(), clock,
                NO_JITTER);
    }

    private EncryptedValue connectDue(String uid, String marker) {
        EncryptedValue sealed = codec.sealSession(uid,
                MedtronicTestSupport.envelope("user-" + uid, MedtronicTestSupport.session(marker)));
        connections.put(MedtronicTestSupport.connected(uid, sealed));
        connections.scheduleSync(uid, "MEDTRONIC", clock.instant(), clock.instant());
        return sealed;
    }

    private CareLinkReading reading(int minutesAgo, int sgv) {
        Instant at = clock.instant().minus(Duration.ofMinutes(minutesAgo));
        return new CareLinkReading("medtronic_carelink", sgv, null, at, "sg-" + at.toEpochMilli());
    }

    private static CareLinkSyncResult result(List<CareLinkReading> readings, CareLinkSession refreshed) {
        return new CareLinkSyncResult(readings, refreshed, refreshed != null, "NGP_BLE", "OK", null, false, NOW);
    }

    private void bridgeReturnsOneReadingPerUser() {
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation ->
                result(List.of(reading(5, 100 + invocation.<String>getArgument(0).length())), null));
    }

    private SyncSchedule schedule(String uid) {
        return connections.find(uid, "MEDTRONIC").orElseThrow().syncSchedule();
    }

    private long storedCount(String uid) {
        return samples.findBuckets(uid, "MEDTRONIC", "blood-glucose", NOW.minus(Duration.ofDays(2)),
                NOW.plus(Duration.ofDays(1)), false).stream().mapToLong(b -> b.values().size()).sum();
    }

    private static CareLinkBridgeException careLink(String code, boolean retryable, boolean reauth) {
        return new CareLinkBridgeException(CareLinkBridgeException.Kind.CARELINK, 502, code, retryable, reauth, null);
    }

    // ---- scheduling basics --------------------------------------------------------------------------------------

    @Test
    void aDueUserIsSyncedByTheSchedulerAloneAndRescheduledOneIntervalLater() {
        connectDue("uid-a", "A");
        bridgeReturnsOneReadingPerUser();

        TickSummary tick = newScheduler(25, 4).tick();

        assertThat(tick.due()).isEqualTo(1);
        assertThat(tick.outcomes()).containsEntry(RunOutcome.SYNCED, 1);
        assertThat(storedCount("uid-a")).isEqualTo(1);
        assertThat(schedule("uid-a").nextSyncAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        assertThat(schedule("uid-a").failureCount()).isZero();
        assertThat(schedule("uid-a").leaseOwner()).as("lease released").isNull();
        assertThat(connections.get("uid-a").lastSyncResult()).isEqualTo("SUCCESS");
    }

    @Test
    void usersAreNotSyncedBeforeTheyAreDueAndAgainOnceTheyAre() {
        connectDue("uid-a", "A");
        bridgeReturnsOneReadingPerUser();
        MedtronicSyncScheduler scheduler = newScheduler(25, 4);
        scheduler.tick();

        clock.advance(Duration.ofMinutes(4));
        assertThat(scheduler.tick().due()).isZero();
        clock.advance(Duration.ofMinutes(1));
        assertThat(scheduler.tick().outcomes()).containsEntry(RunOutcome.SYNCED, 1);
        verify(bridge, times(2)).sync(anyString(), any(), anyString(), anyString(), any());
    }

    @Test
    void manyUsersAreProcessedInBoundedBatchesOldestDueFirst() {
        for (int i = 0; i < 5; i++) {
            connectDue("uid-" + i, "S" + i);
            clock.advance(Duration.ofSeconds(1));   // uid-0 is the most overdue
        }
        bridgeReturnsOneReadingPerUser();
        MedtronicSyncScheduler scheduler = newScheduler(2, 2);

        TickSummary first = scheduler.tick();
        assertThat(first.due()).isEqualTo(2);
        assertThat(storedCount("uid-0")).isEqualTo(1);
        assertThat(storedCount("uid-1")).isEqualTo(1);
        assertThat(storedCount("uid-4")).isZero();

        assertThat(scheduler.tick().due()).isEqualTo(2);
        assertThat(scheduler.tick().due()).isEqualTo(1);
        assertThat(scheduler.tick().due()).isZero();
        for (int i = 0; i < 5; i++) {
            assertThat(storedCount("uid-" + i)).as("uid-" + i).isEqualTo(1);
        }
    }

    @Test
    void reauthAndDisconnectedUsersAreNeverPickedUp() {
        connectDue("uid-ok", "A");
        connectDue("uid-reauth", "B");
        connectDue("uid-gone", "C");
        connections.markNotConnected("uid-reauth", "MEDTRONIC", "NEEDS_REAUTH", "CARELINK_REAUTH_REQUIRED", NOW);
        connections.markNotConnected("uid-gone", "MEDTRONIC", "DISCONNECTED", "USER_DISCONNECTED", NOW);
        bridgeReturnsOneReadingPerUser();

        TickSummary tick = newScheduler(25, 4).tick();

        assertThat(tick.due()).isEqualTo(1);
        verify(bridge).sync(eq("user-uid-ok"), any(), anyString(), anyString(), any());
        verify(bridge, never()).sync(eq("user-uid-reauth"), any(), anyString(), anyString(), any());
        verify(bridge, never()).sync(eq("user-uid-gone"), any(), anyString(), anyString(), any());
    }

    @Test
    void successJitterSpreadsUsersApart() {
        MedtronicProperties properties = properties(scheduler(25, 4));
        assertThat(service(properties, fixed(0.0)).nextAfterSuccess(NOW)).isEqualTo(NOW.plusSeconds(270));
        assertThat(service(properties, fixed(0.5)).nextAfterSuccess(NOW)).isEqualTo(NOW.plusSeconds(300));
        assertThat(service(properties, fixed(0.9999)).nextAfterSuccess(NOW)).isBetween(NOW.plusSeconds(329),
                NOW.plusSeconds(330));
    }

    // ---- leases: no duplicate syncs -----------------------------------------------------------------------------

    @Test
    void twoSchedulerInstancesCompetingForTheSameUsersSyncEachUserExactlyOnce() throws Exception {
        for (int i = 0; i < 6; i++) {
            connectDue("uid-" + i, "S" + i);
        }
        Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
        CountDownLatch overlap = new CountDownLatch(2);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            calls.computeIfAbsent(invocation.getArgument(0), ignored -> new AtomicInteger()).incrementAndGet();
            overlap.countDown();
            overlap.await(5, TimeUnit.SECONDS);   // keep both instances inside CareLink at the same time
            return result(List.of(reading(5, 120)), null);
        });
        MedtronicSyncScheduler instanceOne = newScheduler(25, 3);
        MedtronicSyncScheduler instanceTwo = newScheduler(25, 3);

        Future<TickSummary> one = pool.submit(instanceOne::tick);
        Future<TickSummary> two = pool.submit(instanceTwo::tick);
        TickSummary a = one.get(20, TimeUnit.SECONDS);
        TickSummary b = two.get(20, TimeUnit.SECONDS);

        assertThat(calls).hasSize(6);
        assertThat(calls.values()).allSatisfy(count -> assertThat(count.get()).isEqualTo(1));
        int synced = a.outcomes().getOrDefault(RunOutcome.SYNCED, 0) + b.outcomes().getOrDefault(RunOutcome.SYNCED, 0);
        assertThat(synced).isEqualTo(6);
        for (int i = 0; i < 6; i++) {
            assertThat(storedCount("uid-" + i)).isEqualTo(1);
        }
    }

    @Test
    void aScheduledSyncSkipsAUserWhoseManualSyncIsRunning() throws Exception {
        connectDue("uid-a", "A");
        CountDownLatch manualInFlight = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            manualInFlight.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return result(List.of(reading(5, 120)), null);
        });
        MedtronicProperties properties = properties(scheduler(25, 4));
        MedtronicGlucoseService manualService = service(properties, NO_JITTER);
        MedtronicSyncScheduler scheduler = new MedtronicSyncScheduler(service(properties, NO_JITTER), connections,
                properties.scheduler(), clock, NO_JITTER);

        Future<?> manual = pool.submit(() -> manualService.sync("uid-a"));
        assertThat(manualInFlight.await(10, TimeUnit.SECONDS)).isTrue();
        TickSummary tick = scheduler.tick();
        release.countDown();
        manual.get(10, TimeUnit.SECONDS);

        assertThat(tick.outcomes()).containsEntry(RunOutcome.SKIPPED_IN_PROGRESS, 1);
        verify(bridge, times(1)).sync(anyString(), any(), anyString(), anyString(), any());
        // The manual sync pushed the next scheduled run out by one interval: no redundant upstream request.
        assertThat(schedule("uid-a").nextSyncAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
    }

    @Test
    void aManualSyncIsRefusedWhileAScheduledSyncIsRunning() throws Exception {
        connectDue("uid-a", "A");
        CountDownLatch scheduledInFlight = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            scheduledInFlight.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return result(List.of(reading(5, 120)), null);
        });
        MedtronicSyncScheduler scheduler = newScheduler(25, 4);
        MedtronicGlucoseService manualService = service(properties(scheduler(25, 4)), NO_JITTER);

        Future<TickSummary> tick = pool.submit(scheduler::tick);
        assertThat(scheduledInFlight.await(10, TimeUnit.SECONDS)).isTrue();
        clock.advance(Duration.ofSeconds(90));
        assertThatThrownBy(() -> manualService.sync("uid-a"))
                .isInstanceOfSatisfying(MedtronicConflictException.class,
                        e -> assertThat(e.reason()).isEqualTo("SYNC_IN_PROGRESS"));
        release.countDown();

        assertThat(tick.get(10, TimeUnit.SECONDS).outcomes()).containsEntry(RunOutcome.SYNCED, 1);
    }

    @Test
    void aCrashedWorkersLeaseBlocksUntilItExpiresThenTheUserIsRecovered() {
        connectDue("uid-a", "A");
        // A worker on another instance took the lease and died without releasing it.
        ProviderSyncLease.Attempt crashed = connections.acquireSyncLease("uid-a", "MEDTRONIC", "dead-instance-1", NOW,
                NOW.plus(Duration.ofMinutes(3)), Duration.ofSeconds(60));
        assertThat(crashed.acquired()).isTrue();
        bridgeReturnsOneReadingPerUser();
        MedtronicSyncScheduler scheduler = newScheduler(25, 4);

        clock.advance(Duration.ofMinutes(2));
        assertThat(scheduler.tick().outcomes()).containsEntry(RunOutcome.SKIPPED_IN_PROGRESS, 1);
        clock.advance(Duration.ofMinutes(2));   // lease expired at +3 min

        TickSummary recovered = scheduler.tick();

        assertThat(recovered.outcomes()).containsEntry(RunOutcome.SYNCED, 1);
        assertThat(schedule("uid-a").leaseToken()).isNull();
        assertThat(storedCount("uid-a")).isEqualTo(1);
    }

    @Test
    void leaseTokensStrictlyIncreaseAndOnlyTheHolderCanRenewOrRelease() {
        connectDue("uid-a", "A");
        ProviderSyncLease.Attempt first = connections.acquireSyncLease("uid-a", "MEDTRONIC", "w1", NOW,
                NOW.plus(Duration.ofMinutes(3)), Duration.ZERO);
        assertThat(connections.acquireSyncLease("uid-a", "MEDTRONIC", "w2", NOW.plusSeconds(10),
                NOW.plus(Duration.ofMinutes(3)), Duration.ZERO).status()).isEqualTo(ProviderSyncLease.Status.HELD);

        Instant later = NOW.plus(Duration.ofMinutes(4));
        ProviderSyncLease.Attempt second = connections.acquireSyncLease("uid-a", "MEDTRONIC", "w2", later,
                later.plus(Duration.ofMinutes(3)), Duration.ZERO);

        assertThat(second.token()).isGreaterThan(first.token());
        assertThat(connections.renewSyncLease("uid-a", "MEDTRONIC", "w1", first.token(), later,
                later.plusSeconds(60))).as("stale worker cannot renew").isFalse();
        connections.releaseSyncLease("uid-a", "MEDTRONIC", "w1", first.token());
        assertThat(schedule("uid-a").leaseOwner()).as("stale worker cannot release").isEqualTo("w2");
        assertThat(connections.renewSyncLease("uid-a", "MEDTRONIC", "w2", second.token(), later,
                later.plusSeconds(60))).isTrue();
    }

    // ---- disconnect / reconnect / session safety ----------------------------------------------------------------

    @Test
    void aDisconnectDuringAScheduledSyncLosesTheLeaseAndWritesNothing() {
        connectDue("uid-a", "A");
        MedtronicConnectionService connectionService = new MedtronicConnectionService(connections, bridge, codec, clock);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            connectionService.disconnect("uid-a");
            return result(List.of(reading(5, 120)), null);
        });

        TickSummary tick = newScheduler(25, 4).tick();

        assertThat(tick.outcomes()).containsEntry(RunOutcome.LOST_LEASE, 1);
        assertThat(storedCount("uid-a")).isZero();
        assertThat(connections.get("uid-a").status()).isEqualTo("DISCONNECTED");
        assertThat(connections.get("uid-a").lastSyncResult()).as("no outcome recorded over the disconnect").isNull();
    }

    @Test
    void aDisconnectThenReconnectDuringASyncKeepsTheNewSessionAndDiscardsTheStaleWork() {
        connectDue("uid-a", "OLD");
        MedtronicConnectionService connectionService = new MedtronicConnectionService(connections, bridge, codec, clock);
        EncryptedValue[] reconnected = new EncryptedValue[1];
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            connectionService.disconnect("uid-a");
            reconnected[0] = connectDue("uid-a", "NEW");
            // The in-flight worker still got a refreshed OLD session back from CareLink.
            return result(List.of(reading(5, 120)), MedtronicTestSupport.session("OLD-REFRESHED"));
        });

        TickSummary tick = newScheduler(25, 4).tick();

        assertThat(tick.outcomes()).containsEntry(RunOutcome.LOST_LEASE, 1);
        assertThat(connections.get("uid-a").encryptedSession()).as("the new connection's session survives")
                .isEqualTo(reconnected[0]);
        assertThat(codec.openSession("uid-a", connections.get("uid-a").encryptedSession()).session().refreshToken())
                .isEqualTo("refresh-NEW");
        assertThat(storedCount("uid-a")).isZero();
    }

    @Test
    void aRefreshedSessionIsPersistedBeforeReadingsAreWritten() {
        connectDue("uid-a", "OLD");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenReturn(result(List.of(reading(5, 120)), MedtronicTestSupport.session("NEW")));

        newScheduler(25, 4).tick();

        assertThat(codec.openSession("uid-a", connections.get("uid-a").encryptedSession()).session().refreshToken())
                .isEqualTo("refresh-NEW");
        assertThat(storedCount("uid-a")).isEqualTo(1);
    }

    @Test
    void aStaleRefreshNeverOverwritesASessionRotatedMeanwhile() {
        EncryptedValue original = connectDue("uid-a", "S0");
        EncryptedValue[] rotated = new EncryptedValue[1];
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            // Another path rotated the stored session while this worker was inside CareLink.
            rotated[0] = codec.sealSession("uid-a",
                    MedtronicTestSupport.envelope("user-uid-a", MedtronicTestSupport.session("S1")));
            assertThat(connections.replaceEncryptedSession("uid-a", "MEDTRONIC", original, rotated[0], NOW)).isTrue();
            return result(List.of(reading(5, 120)), MedtronicTestSupport.session("STALE"));
        });

        TickSummary tick = newScheduler(25, 4).tick();

        // The run must actually finish: a hung sync would otherwise pass this test by timing out silently.
        assertThat(tick.unfinished()).isZero();
        assertThat(tick.outcomes()).containsEntry(RunOutcome.SYNCED, 1);
        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(rotated[0]);
        assertThat(codec.openSession("uid-a", connections.get("uid-a").encryptedSession()).session().refreshToken())
                .isEqualTo("refresh-S1");
    }

    // ---- failure handling and backoff ---------------------------------------------------------------------------

    @Test
    void transientFailuresBackOffExponentiallyUpToTheCapAndSuccessResets() {
        connectDue("uid-a", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenThrow(CareLinkBridgeException.unavailable());
        MedtronicSyncScheduler scheduler = newScheduler(25, 4);
        long[] expectedMinutes = {5, 10, 20, 40, 60, 60};

        for (int attempt = 0; attempt < expectedMinutes.length; attempt++) {
            Instant before = clock.instant();
            TickSummary tick = scheduler.tick();
            assertThat(tick.outcomes()).as("attempt " + attempt).containsEntry(RunOutcome.FAILED, 1);
            SyncSchedule state = schedule("uid-a");
            assertThat(state.failureCount()).isEqualTo(attempt + 1);
            assertThat(state.nextSyncAt()).as("attempt " + attempt)
                    .isEqualTo(before.plus(Duration.ofMinutes(expectedMinutes[attempt])));
            assertThat(connections.get("uid-a").status()).as("an outage never drops the session")
                    .isEqualTo("CONNECTED");
            assertThat(connections.get("uid-a").encryptedSession()).isNotNull();
            clock.advance(Duration.ofMinutes(expectedMinutes[attempt]));
        }

        org.mockito.Mockito.reset(bridge);
        bridgeReturnsOneReadingPerUser();
        Instant before = clock.instant();
        assertThat(scheduler.tick().outcomes()).containsEntry(RunOutcome.SYNCED, 1);
        assertThat(schedule("uid-a").failureCount()).isZero();
        assertThat(schedule("uid-a").nextSyncAt()).isEqualTo(before.plus(Duration.ofMinutes(5)));
    }

    @Test
    void rateLimitsBackOffTwiceAsLongAnd5xxAndTimeoutsAreTransient() {
        MedtronicGlucoseService service = service(properties(scheduler(25, 4)), NO_JITTER);
        assertThat(MedtronicGlucoseService.delayKind(careLink("CARELINK_RATE_LIMITED", true, false)))
                .isEqualTo(MedtronicGlucoseService.DelayKind.RATE_LIMITED);
        assertThat(MedtronicGlucoseService.delayKind(careLink("CARELINK_TEMPORARY_ERROR", true, false)))
                .isEqualTo(MedtronicGlucoseService.DelayKind.TRANSIENT);
        assertThat(MedtronicGlucoseService.delayKind(CareLinkBridgeException.unavailable()))
                .as("timeout / unreachable").isEqualTo(MedtronicGlucoseService.DelayKind.TRANSIENT);
        assertThat(MedtronicGlucoseService.delayKind(new CareLinkBridgeException(
                CareLinkBridgeException.Kind.BRIDGE_AUTH_REJECTED, 401, "BRIDGE_UNAUTHORIZED", false, false, null)))
                .isEqualTo(MedtronicGlucoseService.DelayKind.PERMANENT);

        assertThat(service.nextAfterFailure(NOW, 1, MedtronicGlucoseService.DelayKind.RATE_LIMITED))
                .isEqualTo(NOW.plus(Duration.ofMinutes(10)));
        assertThat(service.nextAfterFailure(NOW, 3, MedtronicGlucoseService.DelayKind.RATE_LIMITED))
                .isEqualTo(NOW.plus(Duration.ofMinutes(40)));
        assertThat(service.nextAfterFailure(NOW, 1, MedtronicGlucoseService.DelayKind.PERMANENT))
                .isEqualTo(NOW.plus(Duration.ofMinutes(60)));
        assertThat(service.nextAfterFailure(NOW, 1_000, MedtronicGlucoseService.DelayKind.TRANSIENT))
                .as("no overflow, still capped").isEqualTo(NOW.plus(Duration.ofMinutes(60)));
    }

    @Test
    void a429IsRecordedAndTheUserIsRetriedLater() {
        connectDue("uid-a", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenThrow(careLink("CARELINK_RATE_LIMITED", true, false));

        TickSummary tick = newScheduler(25, 4).tick();

        assertThat(tick.outcomes()).containsEntry(RunOutcome.FAILED, 1);
        assertThat(connections.get("uid-a").lastSyncResult()).isEqualTo("FAILED_CARELINK_RATE_LIMITED");
        assertThat(schedule("uid-a").nextSyncAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
        assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
    }

    @Test
    void aCareLinkReauthStopsSchedulingWithoutARetryLoop() {
        connectDue("uid-a", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenThrow(careLink(CareLinkBridgeException.CODE_REAUTH_REQUIRED, false, true));
        MedtronicSyncScheduler scheduler = newScheduler(25, 4);

        scheduler.tick();
        clock.advance(Duration.ofHours(3));
        TickSummary later = scheduler.tick();

        assertThat(connections.get("uid-a").status()).isEqualTo("NEEDS_REAUTH");
        assertThat(later.due()).as("never picked up again until reconnect").isZero();
        verify(bridge, times(1)).sync(anyString(), any(), anyString(), anyString(), any());
    }

    @Test
    void aBackendRestartResumesFromPersistedStateWithFreshInstances() {
        connectDue("uid-a", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenThrow(CareLinkBridgeException.unavailable());
        newScheduler(25, 4).tick();
        assertThat(schedule("uid-a").failureCount()).isEqualTo(1);

        // "Restart": brand-new service and scheduler instances (new lease owner ids); only Firestore state remains.
        org.mockito.Mockito.reset(bridge);
        bridgeReturnsOneReadingPerUser();
        MedtronicSyncScheduler restarted = newScheduler(25, 4);
        assertThat(restarted.tick().due()).as("backoff is respected after restart").isZero();
        clock.advance(Duration.ofMinutes(5));

        assertThat(restarted.tick().outcomes()).containsEntry(RunOutcome.SYNCED, 1);
        assertThat(schedule("uid-a").failureCount()).isZero();
        assertThat(storedCount("uid-a")).isEqualTo(1);
    }

    @Test
    void aFailingDueQueryTouchesNoUserAndTheTickReportsIt() {
        InMemoryConnections broken = new InMemoryConnections() {
            @Override
            public synchronized List<String> findDueSyncs(String provider, Instant now, int limit) {
                throw new com.repocare.backend.firebase.FirestorePersistenceException("FAILED_PRECONDITION: index");
            }
        };
        MedtronicProperties properties = properties(scheduler(25, 4));
        MedtronicSyncScheduler scheduler = new MedtronicSyncScheduler(service(properties, NO_JITTER), broken,
                properties.scheduler(), clock, NO_JITTER);

        TickSummary tick = scheduler.tick();

        assertThat(tick.error()).isEqualTo("QUERY_FAILED");
        org.mockito.Mockito.verifyNoInteractions(bridge);
    }

    @Test
    void ticksOfOneInstanceNeverOverlap() throws Exception {
        connectDue("uid-a", "A");
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            inside.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return result(List.of(reading(5, 120)), null);
        });
        MedtronicSyncScheduler scheduler = newScheduler(25, 4);

        Future<TickSummary> first = pool.submit(scheduler::tick);
        assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();
        TickSummary overlapping = scheduler.tick();
        release.countDown();

        assertThat(overlapping.ran()).isFalse();
        assertThat(overlapping.error()).isEqualTo("OVERLAP");
        assertThat(first.get(10, TimeUnit.SECONDS).outcomes()).containsEntry(RunOutcome.SYNCED, 1);
    }

    @Test
    void metricsCountOutcomesWithoutAnyUserIdentifier() {
        connectDue("uid-a", "A");
        connectDue("uid-b", "B");
        when(bridge.sync(eq("user-uid-a"), any(), anyString(), anyString(), any()))
                .thenReturn(result(List.of(reading(5, 120)), null));
        when(bridge.sync(eq("user-uid-b"), any(), anyString(), anyString(), any()))
                .thenThrow(CareLinkBridgeException.unavailable());

        newScheduler(25, 4).tick();

        assertThat(meters.counter("repocare.medtronic.sync", "trigger", "SCHEDULED", "outcome", "SYNCED").count())
                .isEqualTo(1.0);
        assertThat(meters.counter("repocare.medtronic.sync", "trigger", "SCHEDULED", "outcome", "FAILED").count())
                .isEqualTo(1.0);
        assertThat(meters.getMeters()).allSatisfy(meter -> assertThat(meter.getId().getTags().toString())
                .doesNotContain("uid-a", "uid-b", "user-uid"));
    }

    @Test
    void aReconnectMakesTheUserDueImmediatelyAndResetsBackoff() {
        connectDue("uid-a", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenThrow(CareLinkBridgeException.unavailable());
        newScheduler(25, 4).tick();
        assertThat(schedule("uid-a").failureCount()).isEqualTo(1);

        connections.scheduleSync("uid-a", "MEDTRONIC", clock.instant(), clock.instant());   // as completeAuthorization

        assertThat(schedule("uid-a").failureCount()).isZero();
        assertThat(connections.findDueSyncs("MEDTRONIC", clock.instant(), 10)).containsExactly("uid-a");
    }
}
