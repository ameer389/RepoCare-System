package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemoryConnections;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.InMemorySamples;
import com.repocare.backend.sensor.medtronic.MedtronicTestSupport.MutableClock;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeClient;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkReading;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSession;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkSyncResult;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.GlucoseHistoryResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.GlucoseReadingResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.LatestGlucoseResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.MedtronicSyncResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MedtronicGlucoseServiceTests {

    private static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");

    private final MedtronicSessionCodec codec = MedtronicTestSupport.codec();
    private final InMemoryConnections connections = new InMemoryConnections();
    private final InMemorySamples samples = new InMemorySamples(connections);
    private final MutableClock clock = new MutableClock(NOW);
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private CareLinkBridgeClient bridge;
    private MedtronicGlucoseService service;

    @BeforeEach
    void setUp() {
        bridge = mock(CareLinkBridgeClient.class);
        MedtronicConnectionService connectionService = new MedtronicConnectionService(connections, bridge, codec, clock);
        service = new MedtronicGlucoseService(connectionService, connections, samples,
                MedtronicTestSupport.properties(), clock);
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    // ---- fixtures -----------------------------------------------------------------------------------------------

    private EncryptedValue connect(String uid, String marker) {
        EncryptedValue sealed = codec.sealSession(uid,
                MedtronicTestSupport.envelope("user-" + uid, MedtronicTestSupport.session(marker)));
        connections.put(MedtronicTestSupport.connected(uid, sealed));
        return sealed;
    }

    /** {@code minutesAgo} relative to the CURRENT clock; values are synthetic test numbers. */
    private CareLinkReading reading(int minutesAgo, int sgv, String direction) {
        Instant at = clock.instant().minus(Duration.ofMinutes(minutesAgo));
        return new CareLinkReading("medtronic_carelink", sgv, direction, at, "sg-" + at.toEpochMilli());
    }

    private static CareLinkSyncResult result(List<CareLinkReading> readings, CareLinkSession refreshed,
            boolean stale) {
        return new CareLinkSyncResult(readings, refreshed, refreshed != null, "NGP_BLE", "OK", null, stale, NOW);
    }

    private void bridgeReturns(String username, List<CareLinkReading> readings) {
        when(bridge.sync(eq(username), any(), anyString(), anyString(), any()))
                .thenReturn(result(readings, null, false));
    }

    private List<Double> storedValues(String uid) {
        return samples.findBuckets(uid, "MEDTRONIC", "blood-glucose", NOW.minus(Duration.ofDays(30)),
                NOW.plus(Duration.ofDays(1)), false).stream().flatMap(b -> b.values().stream()).toList();
    }

    private void nextAllowedSync() {
        clock.advance(Duration.ofSeconds(61));
    }

    // ---- sync: storage behaviour --------------------------------------------------------------------------------

    @Test
    void aFirstSyncStoresReadingsAsMedtronicBloodGlucose() {
        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of(reading(5, 120, "Flat"), reading(10, 118, null), reading(15, 115, null)));

        MedtronicSyncResponse response = service.sync("uid-a");

        assertThat(response.result()).isEqualTo("SUCCESS");
        assertThat(response.received()).isEqualTo(3);
        assertThat(response.accepted()).isEqualTo(3);
        assertThat(response.added()).isEqualTo(3);
        assertThat(response.newestReadingAt()).isEqualTo(NOW.minus(Duration.ofMinutes(5)));
        HealthSampleBucketDocument bucket = samples.buckets.values().iterator().next();
        assertThat(bucket.uid()).isEqualTo("uid-a");
        assertThat(bucket.source()).isEqualTo("MEDTRONIC");
        assertThat(bucket.dataType()).isEqualTo("blood-glucose");
        assertThat(bucket.unit()).isEqualTo("mg/dL");
        assertThat(bucket.origin()).isEqualTo("WEARABLE");
        assertThat(bucket.values()).containsExactly(115.0, 118.0, 120.0);
        assertThat(bucket.provenance()).singleElement()
                .satisfies(p -> assertThat(p.platform()).isEqualTo("MEDTRONIC_CARELINK"));
        assertThat(bucket.syncedAt()).isEqualTo(NOW);

        ProviderConnectionDocument connection = connections.get("uid-a");
        assertThat(connection.lastSyncAt()).isEqualTo(NOW);
        assertThat(connection.lastSyncResult()).isEqualTo("SUCCESS");
        assertThat(connection.metrics().get("blood-glucose").availability()).isEqualTo("HAS_DATA");
        assertThat(connection.metrics().get("blood-glucose").syncedThrough()).isEqualTo(NOW.minus(Duration.ofMinutes(5)));
    }

    @Test
    void aRepeatedIdenticalSyncChangesNoReadingAndOnlyAdvancesTheFetchCheckpoint() {
        connect("uid-a", "A");
        List<CareLinkReading> window = List.of(reading(5, 120, "Flat"), reading(10, 118, null));
        bridgeReturns("user-uid-a", window);
        service.sync("uid-a");
        HealthSampleBucketDocument before = samples.buckets.values().iterator().next();
        int writesAfterFirst = samples.documentWrites;
        nextAllowedSync();

        MedtronicSyncResponse again = service.sync("uid-a");

        assertThat(again.result()).isEqualTo("NO_NEW_DATA");
        assertThat(again.added()).isZero();
        assertThat(again.updated()).isZero();
        assertThat(again.unchanged()).isEqualTo(2);
        HealthSampleBucketDocument after = samples.buckets.values().iterator().next();
        assertThat(after.values()).isEqualTo(before.values());
        assertThat(after.offsetsSeconds()).isEqualTo(before.offsetsSeconds());
        assertThat(after.latestTrend()).isEqualTo(before.latestTrend());
        // One small write per touched bucket, so a later-arriving stale fetch is still recognised as stale.
        assertThat(after.syncedAt()).isEqualTo(clock.instant());
        assertThat(samples.documentWrites).isEqualTo(writesAfterFirst + 1);
    }

    @Test
    void aSecondManualSyncWhileOneIsRunningIsRefusedWithoutContactingCareLink() throws Exception {
        connect("uid-a", "A");
        CountDownLatch inFlight = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            inFlight.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return result(List.of(reading(5, 120, null)), null, false);
        });

        Future<MedtronicSyncResponse> first = pool.submit(() -> service.sync("uid-a"));
        assertThat(inFlight.await(10, TimeUnit.SECONDS)).isTrue();
        clock.advance(Duration.ofSeconds(90));   // past the 60 s throttle: only the lease can refuse it

        assertThatThrownBy(() -> service.sync("uid-a"))
                .isInstanceOfSatisfying(MedtronicConflictException.class,
                        e -> assertThat(e.reason()).isEqualTo("SYNC_IN_PROGRESS"));
        release.countDown();
        assertThat(first.get(10, TimeUnit.SECONDS).added()).isEqualTo(1);
        org.mockito.Mockito.verify(bridge, org.mockito.Mockito.times(1))
                .sync(anyString(), any(), anyString(), anyString(), any());
    }

    @Test
    void aWorkerThatOutlivesItsLeaseCannotOverwriteTheNewerWorkersCorrection() throws Exception {
        connect("uid-a", "A");
        MedtronicConnectionService connectionService = new MedtronicConnectionService(connections, bridge, codec, clock);
        MedtronicGlucoseService slow = new MedtronicGlucoseService(connectionService, connections, samples,
                MedtronicTestSupport.properties(), clock);
        MedtronicGlucoseService quick = new MedtronicGlucoseService(connectionService, connections, samples,
                MedtronicTestSupport.properties(), clock);
        Instant reading = NOW.minus(Duration.ofMinutes(5));
        CountDownLatch staleFetched = new CountDownLatch(1);
        CountDownLatch newerCommitted = new CountDownLatch(1);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            if (staleFetched.getCount() == 1) {
                // Worker A: fetched first (original 120), then hangs past its 3-minute lease.
                staleFetched.countDown();
                assertThat(newerCommitted.await(10, TimeUnit.SECONDS)).isTrue();
                return result(List.of(new CareLinkReading("medtronic_carelink", 120, "Flat", reading, "sg-1")),
                        null, false);
            }
            // Worker B: took over the expired lease and sees CareLink's corrected 125.
            return result(List.of(new CareLinkReading("medtronic_carelink", 125, "SingleUp", reading, "sg-1")),
                    null, false);
        });

        Future<Throwable> a = pool.submit(() -> {
            try {
                slow.sync("uid-a");
                return null;
            } catch (RuntimeException exception) {
                return exception;
            }
        });
        assertThat(staleFetched.await(10, TimeUnit.SECONDS)).isTrue();
        clock.advance(Duration.ofMinutes(4));    // A's lease (3 min) has expired
        MedtronicSyncResponse b = quick.sync("uid-a");
        newerCommitted.countDown();

        assertThat(b.added()).isEqualTo(1);
        assertThat(a.get(10, TimeUnit.SECONDS)).isInstanceOfSatisfying(MedtronicConflictException.class,
                e -> assertThat(e.reason()).isEqualTo("SYNC_SUPERSEDED"));
        assertThat(storedValues("uid-a")).containsExactly(125.0);
        assertThat(service.latest("uid-a").reading().direction()).isEqualTo("SingleUp");
        assertThat(connections.get("uid-a").lastSyncResult()).as("B's outcome stands").isEqualTo("SUCCESS");
    }

    @Test
    void aWindowSpanningThreeUtcDaysStoresEveryValidReading() {
        connect("uid-a", "A");
        // Wider than CareLink's real 24 h window (which spans at most two UTC days) to prove no day is dropped.
        bridgeReturns("user-uid-a", List.of(reading(5, 120, null), reading(60 * 12, 110, null),
                reading(60 * 34, 100, null), reading(60 * 50, 90, null)));

        MedtronicSyncResponse response = service.sync("uid-a");

        assertThat(response.accepted()).isEqualTo(4);
        assertThat(response.added()).isEqualTo(4);
        assertThat(samples.buckets.keySet()).containsExactly(
                "uid-a_MEDTRONIC_blood-glucose_2026111900", "uid-a_MEDTRONIC_blood-glucose_2026112000",
                "uid-a_MEDTRONIC_blood-glucose_2026112100");
        assertThat(storedValues("uid-a")).containsExactlyInAnyOrder(90.0, 100.0, 110.0, 120.0);
    }

    @Test
    void aLaterSyncWhoseNewestReadingIsOlderKeepsTheNewestTrend() {
        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of(reading(5, 125, "DoubleUp")));
        service.sync("uid-a");
        nextAllowedSync();
        Instant older = NOW.minus(Duration.ofMinutes(15));
        when(bridge.sync(eq("user-uid-a"), any(), anyString(), anyString(), any())).thenReturn(result(List.of(
                new CareLinkReading("medtronic_carelink", 110, "Flat", older, "sg-older")), null, false));

        service.sync("uid-a");

        assertThat(service.latest("uid-a").reading().direction()).isEqualTo("DoubleUp");
        assertThat(service.history("uid-a", "3h").readings())
                .filteredOn(r -> r.recordedAt().equals(older)).singleElement()
                .satisfies(r -> assertThat(r.direction()).isNull());
    }

    @Test
    void overlappingAndPartialWindowsKeepEveryEarlierReading() {
        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of(reading(30, 100, null), reading(25, 105, null), reading(20, 110, null)));
        service.sync("uid-a");
        nextAllowedSync();
        // CareLink now returns a shorter, overlapping window that no longer includes the oldest readings.
        // The overlap uses the absolute instant stored by the first sync (the clock has moved since).
        Instant overlapping = NOW.minus(Duration.ofMinutes(20));
        bridgeReturns("user-uid-a", List.of(reading(15, 115, "SingleUp"),
                new CareLinkReading("medtronic_carelink", 110, null, overlapping, "sg-" + overlapping.toEpochMilli())));

        MedtronicSyncResponse response = service.sync("uid-a");

        assertThat(response.added()).isEqualTo(1);
        assertThat(response.unchanged()).isEqualTo(1);
        assertThat(storedValues("uid-a")).containsExactly(100.0, 105.0, 110.0, 115.0);
    }

    @Test
    void outOfOrderAndCorrectedReadingsAreHandled() {
        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of(reading(10, 118, null), reading(20, 110, null), reading(15, 114, null)));
        service.sync("uid-a");
        nextAllowedSync();
        // Same instants as before (the clock moved, so shift by the elapsed minute): one corrected value.
        Instant corrected = NOW.minus(Duration.ofMinutes(15));
        when(bridge.sync(eq("user-uid-a"), any(), anyString(), anyString(), any())).thenReturn(result(List.of(
                new CareLinkReading("medtronic_carelink", 116, null, corrected, "sg-x")), null, false));

        MedtronicSyncResponse response = service.sync("uid-a");

        assertThat(response.updated()).isEqualTo(1);
        assertThat(storedValues("uid-a")).containsExactly(110.0, 116.0, 118.0);
    }

    @Test
    void anEmptyResponseStoresNothingAndIsReportedHonestly() {
        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of());

        MedtronicSyncResponse response = service.sync("uid-a");

        assertThat(response.result()).isEqualTo("NO_DATA");
        assertThat(samples.buckets).isEmpty();
        assertThat(connections.get("uid-a").metrics().get("blood-glucose").availability()).isEqualTo("NO_DATA");
    }

    @Test
    void staleUpstreamDataIsNeverPresentedAsFresh() {
        connect("uid-a", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenReturn(result(List.of(), null, true));

        assertThat(service.sync("uid-a").result()).isEqualTo("UPSTREAM_STALE");
        assertThat(samples.buckets).isEmpty();
        assertThat(service.latest("uid-a").stale()).isTrue();
    }

    @Test
    void malformedReadingsAreRejectedWhileValidOnesAreStored() {
        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of(reading(5, 0, null), reading(10, 999, null),
                new CareLinkReading("medtronic_carelink", 120, null, null, null),
                new CareLinkReading("unexpected", 120, null, NOW.minusSeconds(60), null),
                reading(15, 130, null)));

        MedtronicSyncResponse response = service.sync("uid-a");

        assertThat(response.received()).isEqualTo(5);
        assertThat(response.rejected()).isEqualTo(4);
        assertThat(response.accepted()).isEqualTo(1);
        assertThat(storedValues("uid-a")).containsExactly(130.0);
    }

    @Test
    void anotherProvidersGlucoseForTheSameUserAndDayIsNeverTouched() {
        connect("uid-a", "A");
        HealthSampleBucketDocument googleHealth = MedtronicTestSupport.googleHealthGlucose("uid-a",
                Instant.parse("2026-11-21T00:00:00Z"), 95);
        samples.buckets.put(googleHealth.documentId(), googleHealth);
        bridgeReturns("user-uid-a", List.of(reading(5, 120, null)));

        service.sync("uid-a");

        assertThat(samples.buckets.get(googleHealth.documentId())).isEqualTo(googleHealth);
        assertThat(samples.buckets).hasSize(2);
    }

    // ---- sync: session, failures, throttling -------------------------------------------------------------------

    @Test
    void aRefreshDuringSyncPersistsTheNewSessionAndStoresReadings() {
        connect("uid-a", "OLD");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenReturn(result(List.of(reading(5, 120, null)), MedtronicTestSupport.session("NEW"), false));

        service.sync("uid-a");

        assertThat(codec.openSession("uid-a", connections.get("uid-a").encryptedSession()).session().refreshToken())
                .isEqualTo("refresh-NEW");
        assertThat(storedValues("uid-a")).containsExactly(120.0);
    }

    @Test
    void aReauthFailureStoresNothingAndMovesToNeedsReauth() {
        connect("uid-a", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenThrow(new CareLinkBridgeException(
                CareLinkBridgeException.Kind.CARELINK, 502, CareLinkBridgeException.CODE_REAUTH_REQUIRED, false, true,
                null));

        assertThatThrownBy(() -> service.sync("uid-a")).isInstanceOf(CareLinkBridgeException.class);

        assertThat(samples.buckets).isEmpty();
        assertThat(connections.get("uid-a").status()).isEqualTo("NEEDS_REAUTH");
        // The reauth transition atomically removed the sync lease, so this worker may no longer write an outcome;
        // the status reason itself records why.
        assertThat(connections.get("uid-a").statusReason()).isEqualTo("CARELINK_REAUTH_REQUIRED");
        assertThat(connections.find("uid-a", "MEDTRONIC").orElseThrow().syncSchedule().leaseOwner()).isNull();
    }

    @Test
    void aStorageFailureAfterARefreshKeepsTheNewSessionAndIsRecorded() {
        connect("uid-a", "OLD");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenReturn(result(List.of(reading(5, 120, null)), MedtronicTestSupport.session("NEW"), false));
        MedtronicGlucoseService failing = new MedtronicGlucoseService(
                new MedtronicConnectionService(connections, bridge, codec, clock), connections,
                new InMemorySamples(connections) {
                    @Override
                    public synchronized com.repocare.backend.firebase.repository.HealthSampleMerge.Result mergeSamples(
                            com.repocare.backend.firebase.repository.HealthSampleMerge merge) {
                        throw new com.repocare.backend.firebase.FirestorePersistenceException("down", null);
                    }
                }, MedtronicTestSupport.properties(), clock);

        assertThatThrownBy(() -> failing.sync("uid-a"))
                .isInstanceOf(com.repocare.backend.firebase.FirestorePersistenceException.class);

        assertThat(codec.openSession("uid-a", connections.get("uid-a").encryptedSession()).session().refreshToken())
                .as("the rotated session is never lost").isEqualTo("refresh-NEW");
        assertThat(connections.get("uid-a").lastSyncResult()).isEqualTo("FAILED_STORAGE_ERROR");
    }

    @Test
    void aSecondSyncWithinTheIntervalIsThrottledEvenAfterAFailure() {
        connect("uid-a", "A");
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenThrow(CareLinkBridgeException.unavailable());
        assertThatThrownBy(() -> service.sync("uid-a")).isInstanceOf(CareLinkBridgeException.class);
        clock.advance(Duration.ofSeconds(20));

        assertThatThrownBy(() -> service.sync("uid-a"))
                .isInstanceOfSatisfying(MedtronicThrottledException.class,
                        e -> assertThat(e.retryAfter()).isEqualTo(Duration.ofSeconds(40)));

        clock.advance(Duration.ofSeconds(41));
        org.mockito.Mockito.reset(bridge);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any()))
                .thenReturn(result(List.of(reading(5, 120, null)), null, false));
        assertThat(service.sync("uid-a").result()).isEqualTo("SUCCESS");
    }

    @Test
    void aUserWhoIsNotConnectedCannotSyncAndNothingIsWritten() {
        assertThatThrownBy(() -> service.sync("uid-a"))
                .isInstanceOfSatisfying(MedtronicConflictException.class,
                        e -> assertThat(e.reason()).isEqualTo("NOT_CONNECTED"));
        assertThat(connections.get("uid-a")).isNull();
        assertThat(samples.buckets).isEmpty();
        verifyNoInteractions(bridge);
    }

    @Test
    void concurrentOverlappingSyncsStoreEachReadingOnce() throws Exception {
        connect("uid-a", "A");
        connect("uid-b", "B");   // a second user syncing at the same moment
        CountDownLatch bothFetched = new CountDownLatch(2);
        when(bridge.sync(anyString(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            bothFetched.countDown();
            assertThat(bothFetched.await(10, TimeUnit.SECONDS)).isTrue();
            List<CareLinkReading> readings = new ArrayList<>();
            for (int minutes = 5; minutes <= 60; minutes += 5) {
                readings.add(reading(minutes, 100 + minutes, null));
            }
            return result(readings, null, false);
        });
        MedtronicGlucoseService other = new MedtronicGlucoseService(
                new MedtronicConnectionService(connections, bridge, codec, clock), connections, samples,
                MedtronicTestSupport.properties(), clock);

        Future<MedtronicSyncResponse> a = pool.submit(() -> service.sync("uid-a"));
        Future<MedtronicSyncResponse> b = pool.submit(() -> other.sync("uid-b"));
        a.get(10, TimeUnit.SECONDS);
        b.get(10, TimeUnit.SECONDS);

        assertThat(storedValues("uid-a")).hasSize(12).doesNotHaveDuplicates();
        assertThat(storedValues("uid-b")).hasSize(12).doesNotHaveDuplicates();
    }

    @Test
    void racingMergesOfTheSameWindowForOneUserNeverDuplicate() throws Exception {
        connect("uid-a", "A");
        List<CareLinkReading> readings = List.of(reading(5, 120, null), reading(10, 118, null), reading(15, 116, null));
        MedtronicGlucoseMapper.Mapped mapped = MedtronicGlucoseMapper.map("uid-a", readings, "NGP_BLE", NOW, NOW);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> merges = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            merges.add(pool.submit(() -> {
                assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
                mapped.merges().forEach(samples::mergeSamples);
                return null;
            }));
        }
        go.countDown();
        for (Future<?> merge : merges) {
            merge.get(10, TimeUnit.SECONDS);
        }

        assertThat(storedValues("uid-a")).containsExactly(116.0, 118.0, 120.0);
    }

    // ---- reads ----------------------------------------------------------------------------------------------

    @Test
    void latestReturnsTheNewestStoredReadingWithItsReportedTrend() {
        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of(reading(5, 120, "SingleUp"), reading(10, 118, null)));
        service.sync("uid-a");

        LatestGlucoseResponse latest = service.latest("uid-a");

        assertThat(latest.source()).isEqualTo("MEDTRONIC");
        assertThat(latest.reading()).isEqualTo(new GlucoseReadingResponse(NOW.minus(Duration.ofMinutes(5)), 120.0,
                "mg/dL", "SingleUp"));
        assertThat(latest.stale()).isFalse();
        assertThat(latest.ageMinutes()).isEqualTo(5);
        assertThat(latest.lastSyncAt()).isEqualTo(NOW);
    }

    @Test
    void latestFlagsStaleDataAndNeverInventsAReading() {
        assertThat(service.latest("uid-a").reading()).isNull();
        assertThat(service.latest("uid-a").stale()).isTrue();

        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of(reading(5, 120, "Flat")));
        service.sync("uid-a");
        clock.advance(Duration.ofMinutes(20));

        LatestGlucoseResponse later = service.latest("uid-a");
        assertThat(later.stale()).isTrue();
        assertThat(later.ageMinutes()).isEqualTo(25);
        assertThat(later.reading().value()).isEqualTo(120.0);
    }

    @Test
    void aTrendIsShownOnlyForTheReadingCareLinkReportedItFor() {
        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of(reading(10, 118, "Flat")));
        service.sync("uid-a");
        nextAllowedSync();
        bridgeReturns("user-uid-a", List.of(reading(4, 121, null)));   // newer, without a trend
        service.sync("uid-a");

        assertThat(service.latest("uid-a").reading().direction()).isNull();
        assertThat(service.history("uid-a", "3h").readings()).allSatisfy(r -> assertThat(r.direction()).isNull());
    }

    @Test
    void historyFiltersByPeriodAndComputesStatisticsFromStoredValuesOnly() {
        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of(
                reading(5, 200, null), reading(60, 150, null), reading(120, 60, null),
                reading(240, 100, null), reading(600, 130, null)));
        service.sync("uid-a");

        GlucoseHistoryResponse threeHours = service.history("uid-a", "3h");
        assertThat(threeHours.readings()).extracting(GlucoseReadingResponse::value).containsExactly(60.0, 150.0, 200.0);
        assertThat(threeHours.readings()).extracting(GlucoseReadingResponse::recordedAt).isSorted();
        var stats = threeHours.statistics();
        assertThat(stats.count()).isEqualTo(3);
        assertThat(stats.min()).isEqualTo(60.0);
        assertThat(stats.max()).isEqualTo(200.0);
        assertThat(stats.average()).isEqualTo(136.7);
        assertThat(stats.standardDeviation()).isEqualTo(70.9);   // sample SD of {60, 150, 200} = sqrt(10066.7 / 2)
        assertThat(stats.belowRangePercent()).isEqualTo(33.3);
        assertThat(stats.inRangePercent()).isEqualTo(33.3);
        assertThat(stats.aboveRangePercent()).isEqualTo(33.3);
        assertThat(stats.coveragePercent()).isEqualTo(8.3);   // 3 of 36 expected 5-minute readings
        assertThat(stats.first().value()).isEqualTo(60.0);
        assertThat(stats.last().value()).isEqualTo(200.0);

        assertThat(service.history("uid-a", "6h").readings()).hasSize(4);
        assertThat(service.history("uid-a", "12h").readings()).hasSize(5);
        assertThat(service.history("uid-a", null).period()).isEqualTo("24h");
    }

    @Test
    void anEmptyHistoryHasNoFabricatedStatistics() {
        GlucoseHistoryResponse empty = service.history("uid-a", "24h");

        assertThat(empty.readings()).isEmpty();
        assertThat(empty.statistics().count()).isZero();
        assertThat(empty.statistics().average()).isNull();
        assertThat(empty.statistics().inRangePercent()).isNull();
        assertThat(empty.statistics().first()).isNull();
    }

    @Test
    void anUnsupportedPeriodIsRejected() {
        assertThatThrownBy(() -> service.history("uid-a", "48h")).isInstanceOf(InvalidFilterException.class);
        assertThatThrownBy(() -> service.history("uid-a", "1d")).isInstanceOf(InvalidFilterException.class);
    }

    @Test
    void readsNeverReturnAnotherUsersOrAnotherProvidersReadings() {
        connect("uid-a", "A");
        connect("uid-b", "B");
        bridgeReturns("user-uid-a", List.of(reading(5, 111, null)));
        bridgeReturns("user-uid-b", List.of(reading(5, 222, null)));
        service.sync("uid-a");
        service.sync("uid-b");
        HealthSampleBucketDocument googleHealth = MedtronicTestSupport.googleHealthGlucose("uid-a",
                Instant.parse("2026-11-21T00:00:00Z"), 95);
        samples.buckets.put(googleHealth.documentId(), googleHealth);

        assertThat(service.history("uid-a", "24h").readings()).extracting(GlucoseReadingResponse::value)
                .containsExactly(111.0);
        assertThat(service.history("uid-b", "24h").readings()).extracting(GlucoseReadingResponse::value)
                .containsExactly(222.0);
        assertThat(service.latest("uid-c").reading()).isNull();
    }

    @Test
    void historyStaysReadableAfterDisconnect() {
        connect("uid-a", "A");
        bridgeReturns("user-uid-a", List.of(reading(5, 120, null)));
        service.sync("uid-a");
        new MedtronicConnectionService(connections, bridge, codec, clock).disconnect("uid-a");

        assertThat(connections.get("uid-a").encryptedSession()).isNull();
        assertThat(service.history("uid-a", "24h").readings()).hasSize(1);
        assertThat(service.latest("uid-a").reading().value()).isEqualTo(120.0);
    }
}
