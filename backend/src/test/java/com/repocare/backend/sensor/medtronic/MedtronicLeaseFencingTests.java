package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.repository.HealthSampleMerge;
import com.repocare.backend.firebase.repository.ProviderSyncLease;
import com.repocare.backend.sensor.medtronic.MedtronicGlucoseService.RunOutcome;
import com.repocare.backend.sensor.medtronic.MedtronicGlucoseService.ScheduledRun;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemoryConnections;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemorySamples;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.MutableClock;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkReading;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSyncResult;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The fencing guarantee across every persistent side effect of a sync. Each test pauses a worker AFTER its lease renew
 * has committed and BEFORE its first reading is persisted, changes the world, then lets it continue.
 */
class MedtronicLeaseFencingTests {

    private static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");
    private static final RandomGenerator NO_JITTER = new RandomGenerator() {
        @Override
        public long nextLong() {
            return 0;
        }

        @Override
        public double nextDouble() {
            return 0.5;
        }
    };

    private final MedtronicSessionCodec codec = MedtronicTestSupport.codec();
    private final InMemoryConnections connections = new InMemoryConnections();
    private final MutableClock clock = new MutableClock(NOW);
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final CountDownLatch pausedAfterRenew = new CountDownLatch(1);
    private final CountDownLatch resume = new CountDownLatch(1);
    private CareLinkBridgeClient bridge;

    /** Pauses only the FIRST guarded merge, i.e. the stale worker; later workers pass straight through. */
    private final InMemorySamples samples = new InMemorySamples(connections) {
        private boolean paused;

        @Override
        public HealthSampleMerge.Result mergeSamplesUnderLease(HealthSampleMerge merge, ProviderSyncLease.Guard guard) {
            boolean pauseThisOne;
            synchronized (this) {
                pauseThisOne = !paused;
                paused = true;
            }
            if (pauseThisOne) {
                pausedAfterRenew.countDown();
                try {
                    assertThat(resume.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            return super.mergeSamplesUnderLease(merge,
                    new ProviderSyncLease.Guard(guard.provider(), guard.owner(), guard.token(), clock.instant()));
        }
    };

    @BeforeEach
    void setUp() {
        bridge = mock(CareLinkBridgeClient.class);
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private MedtronicGlucoseService service() {
        return new MedtronicGlucoseService(new MedtronicConnectionService(connections, bridge, codec, clock),
                connections, samples, MedtronicTestSupport.properties(), clock, NO_JITTER, null);
    }

    private EncryptedValue connectDue(String marker) {
        EncryptedValue sealed = codec.sealSession("uid-a",
                MedtronicTestSupport.envelope("carelink.user", MedtronicTestSupport.session(marker)));
        connections.put(MedtronicTestSupport.connected("uid-a", sealed));
        connections.scheduleSync("uid-a", "MEDTRONIC", clock.instant(), clock.instant());
        return sealed;
    }

    private void bridgeReturns(int sgv, CareLinkSession refreshed) {
        Instant at = NOW.minus(Duration.ofMinutes(5));
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenReturn(new CareLinkSyncResult(
                List.of(new CareLinkReading("medtronic_carelink", sgv, null, at, "sg-1")), refreshed,
                refreshed != null, "NGP", "OK", null, false, NOW));
    }

    private List<Double> stored() {
        return samples.buckets.values().stream().flatMap(b -> b.values().stream()).toList();
    }

    /** Starts worker A, waits until it has renewed its lease and is about to persist, returns its result future. */
    private Future<ScheduledRun> pauseWorkerAfterRenew(MedtronicGlucoseService service) throws Exception {
        Future<ScheduledRun> run = pool.submit(() -> service.runScheduled("uid-a"));
        assertThat(pausedAfterRenew.await(10, TimeUnit.SECONDS)).as("worker reached the persist step").isTrue();
        return run;
    }

    // ---- control ------------------------------------------------------------------------------------------------

    @Test
    void withoutInterferenceThePausedWorkerCommitsNormally() throws Exception {
        connectDue("A");
        bridgeReturns(120, null);

        Future<ScheduledRun> a = pauseWorkerAfterRenew(service());
        resume.countDown();

        assertThat(a.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(RunOutcome.SYNCED);
        assertThat(stored()).containsExactly(120.0);
    }

    // ---- glucose writes -----------------------------------------------------------------------------------------

    @Test
    void aDisconnectAfterRenewBlocksTheStaleWorkersReadings() throws Exception {
        connectDue("A");
        bridgeReturns(120, null);
        Future<ScheduledRun> a = pauseWorkerAfterRenew(service());

        new MedtronicConnectionService(connections, bridge, codec, clock).disconnect("uid-a");
        resume.countDown();

        assertThat(a.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(RunOutcome.LOST_LEASE);
        assertThat(stored()).as("no reading written after the disconnect").isEmpty();
        assertThat(connections.get("uid-a").status()).isEqualTo("DISCONNECTED");
        assertThat(connections.get("uid-a").lastSyncResult()).as("no outcome written over the disconnect").isNull();
    }

    @Test
    void aReconnectAfterRenewBlocksTheStaleWorkerAndKeepsTheNewSession() throws Exception {
        connectDue("OLD");
        bridgeReturns(120, null);
        Future<ScheduledRun> a = pauseWorkerAfterRenew(service());

        new MedtronicConnectionService(connections, bridge, codec, clock).disconnect("uid-a");
        EncryptedValue reconnected = connectDue("NEW");
        resume.countDown();

        assertThat(a.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(RunOutcome.LOST_LEASE);
        assertThat(stored()).isEmpty();
        assertThat(connections.get("uid-a").status()).isEqualTo("CONNECTED");
        assertThat(connections.get("uid-a").encryptedSession()).isEqualTo(reconnected);
        assertThat(connections.find("uid-a", "MEDTRONIC").orElseThrow().syncSchedule().nextSyncAt())
                .as("the reconnect's schedule is untouched").isEqualTo(clock.instant());
    }

    @Test
    void anExpiredLeaseTakenOverByAnotherWorkerBlocksTheStaleWorker() throws Exception {
        connectDue("A");
        bridgeReturns(120, null);
        Future<ScheduledRun> a = pauseWorkerAfterRenew(service());

        // A's renewed lease (3 min) expires while it is paused; worker B takes over with a higher token and commits.
        clock.advance(Duration.ofMinutes(4));
        bridgeReturns(125, null);
        ScheduledRun b = service().runScheduled("uid-a");
        resume.countDown();

        assertThat(b.outcome()).isEqualTo(RunOutcome.SYNCED);
        assertThat(a.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(RunOutcome.LOST_LEASE);
        assertThat(stored()).as("only B's reading").containsExactly(125.0);
        assertThat(connections.get("uid-a").lastSyncResult()).isEqualTo("SUCCESS");
        assertThat(connections.find("uid-a", "MEDTRONIC").orElseThrow().syncSchedule().nextSyncAt())
                .as("B's schedule stands").isEqualTo(clock.instant().plus(Duration.ofMinutes(5)));
    }

    @Test
    void anExpiredLeaseIsRejectedEvenWhenNoOtherWorkerTookItOver() throws Exception {
        connectDue("A");
        bridgeReturns(120, null);
        Future<ScheduledRun> a = pauseWorkerAfterRenew(service());

        clock.advance(Duration.ofMinutes(4));   // expired; nobody acquired it
        resume.countDown();

        assertThat(a.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(RunOutcome.LOST_LEASE);
        assertThat(stored()).isEmpty();
    }

    @Test
    void aReauthAfterRenewBlocksTheStaleWorkersReadings() throws Exception {
        EncryptedValue sealed = connectDue("A");
        bridgeReturns(120, null);
        Future<ScheduledRun> a = pauseWorkerAfterRenew(service());

        connections.markNotConnectedIfSessionMatches("uid-a", "MEDTRONIC", sealed, "NEEDS_REAUTH",
                "CARELINK_REAUTH_REQUIRED", clock.instant());
        resume.countDown();

        assertThat(a.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(RunOutcome.LOST_LEASE);
        assertThat(stored()).isEmpty();
        assertThat(connections.get("uid-a").status()).isEqualTo("NEEDS_REAUTH");
    }

    // ---- session rotation (persisted by M2 BEFORE the renew) ---------------------------------------------------

    @Test
    void aStaleWorkersRotationNeverOverwritesASessionTheNewerWorkerRotated() throws Exception {
        EncryptedValue s0 = connectDue("S0");
        CountDownLatch staleFetching = new CountDownLatch(1);
        CountDownLatch newerDone = new CountDownLatch(1);
        CareLinkSession s1 = MedtronicTestSupport.session("S1-NEWER");
        CareLinkSession stale = MedtronicTestSupport.session("S1-STALE");
        Instant at = NOW.minus(Duration.ofMinutes(5));
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            if (staleFetching.getCount() == 1) {
                staleFetching.countDown();   // worker A: inside CareLink, then lease expires
                assertThat(newerDone.await(10, TimeUnit.SECONDS)).isTrue();
                return new CareLinkSyncResult(List.of(new CareLinkReading("medtronic_carelink", 120, null, at, "x")),
                        stale, true, "NGP", "OK", null, false, NOW);
            }
            return new CareLinkSyncResult(List.of(new CareLinkReading("medtronic_carelink", 125, null, at, "x")),
                    s1, true, "NGP", "OK", null, false, NOW);
        });
        // This test is about the session write, which happens before the merge: do not pause the merge.
        resume.countDown();

        Future<ScheduledRun> a = pool.submit(() -> service().runScheduled("uid-a"));
        assertThat(staleFetching.await(10, TimeUnit.SECONDS)).isTrue();
        clock.advance(Duration.ofMinutes(4));
        assertThat(service().runScheduled("uid-a").outcome()).isEqualTo(RunOutcome.SYNCED);   // B rotates S0 -> S1
        EncryptedValue afterB = connections.get("uid-a").encryptedSession();
        newerDone.countDown();

        assertThat(a.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(RunOutcome.LOST_LEASE);
        assertThat(afterB).isNotEqualTo(s0);
        assertThat(connections.get("uid-a").encryptedSession()).as("compare-and-set rejected the stale rotation")
                .isEqualTo(afterB);
        assertThat(codec.openSession("uid-a", connections.get("uid-a").encryptedSession()).session().refreshToken())
                .isEqualTo("refresh-S1-NEWER");
        assertThat(stored()).containsExactly(125.0);
    }

    @Test
    void aStaleWorkersRotationIsKeptWhenNothingNewerExistsBecauseCareLinkAlreadyRotatedTheToken() throws Exception {
        // A's lease expired, but nobody changed the session since A read it. CareLink has ALREADY issued A's new
        // refresh token (and may have invalidated the old one): dropping it could strand the user in NEEDS_REAUTH.
        // The compare-and-set accepts it precisely because it overwrites nothing newer.
        EncryptedValue s0 = connectDue("S0");
        bridgeReturns(120, MedtronicTestSupport.session("S1"));
        Future<ScheduledRun> a = pauseWorkerAfterRenew(service());   // session already persisted at this point

        clock.advance(Duration.ofMinutes(4));
        resume.countDown();

        assertThat(a.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(RunOutcome.LOST_LEASE);
        assertThat(connections.get("uid-a").encryptedSession()).isNotEqualTo(s0);
        assertThat(codec.openSession("uid-a", connections.get("uid-a").encryptedSession()).session().refreshToken())
                .isEqualTo("refresh-S1");
        assertThat(stored()).as("but its readings were fenced out").isEmpty();
    }

    @Test
    void aStaleWorkersRotationCannotResurrectADisconnectedConnection() throws Exception {
        connectDue("S0");
        CountDownLatch inCareLink = new CountDownLatch(1);
        CountDownLatch disconnected = new CountDownLatch(1);
        Instant at = NOW.minus(Duration.ofMinutes(5));
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            inCareLink.countDown();
            assertThat(disconnected.await(10, TimeUnit.SECONDS)).isTrue();
            return new CareLinkSyncResult(List.of(new CareLinkReading("medtronic_carelink", 120, null, at, "x")),
                    MedtronicTestSupport.session("S1"), true, "NGP", "OK", null, false, NOW);
        });
        resume.countDown();

        Future<ScheduledRun> a = pool.submit(() -> service().runScheduled("uid-a"));
        assertThat(inCareLink.await(10, TimeUnit.SECONDS)).isTrue();
        new MedtronicConnectionService(connections, bridge, codec, clock).disconnect("uid-a");
        disconnected.countDown();

        assertThat(a.get(10, TimeUnit.SECONDS).outcome()).isEqualTo(RunOutcome.LOST_LEASE);
        assertThat(connections.get("uid-a").status()).isEqualTo("DISCONNECTED");
        assertThat(connections.get("uid-a").encryptedSession()).isNull();
        assertThat(stored()).isEmpty();
    }
}
