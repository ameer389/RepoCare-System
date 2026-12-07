package com.repocare.backend.glucose.nightscout;

import static com.repocare.backend.glucose.nightscout.NightscoutTestHarness.NOW;
import static com.repocare.backend.glucose.nightscout.NightscoutTestHarness.SITE;
import static com.repocare.backend.glucose.nightscout.NightscoutTestHarness.UID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.QualityFlag;
import com.repocare.backend.glucose.nightscout.NightscoutException.Kind;
import com.repocare.backend.glucose.nightscout.NightscoutSyncService.RunOutcome;
import com.repocare.backend.glucose.nightscout.NightscoutSyncService.Trigger;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.StatusResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The Nightscout integration end to end against a synthetic Nightscout ({@link FakeNightscout}), the real client,
 * mapper, credentials cipher, canonical ingestion and the in-memory glucose stores. MOCK/FAKE level: no network, no
 * Firestore (see FirestoreGlucoseEmulatorIT for Firestore semantics).
 */
class NightscoutSyncServiceTests {

    private NightscoutTestHarness h = new NightscoutTestHarness();

    @AfterEach
    void close() {
        h.bounded.close();
    }

    private static void expectKind(Runnable call, Kind kind) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(NightscoutException.class,
                failure -> assertThat(failure.kind()).isEqualTo(kind));
    }

    private GlucoseSource source() {
        return new GlucoseSource(GlucoseProvider.NIGHTSCOUT,
                new NightscoutSite("test-site.nightscoutpro.com").connectionId());
    }

    private NightscoutSyncService.Outcome sync() {
        h.clock.advance(Duration.ofSeconds(61));     // past the manual Sync Now throttle
        return h.syncService.syncNow(UID);
    }

    private List<GlucoseReading> stored(Instant from, Instant to) {
        return h.records.findReadings(UID, source(), from, to);
    }

    @Nested
    class Connect {

        @Test
        void validatesWithNightscoutStoresOnlySealedCredentialsAndStartsTheInitialSync() {
            StatusResponse status = h.connectionService.connect(UID, SITE, FakeNightscout.KEY);

            ProviderConnectionDocument stored = h.connections.find(UID, "NIGHTSCOUT").orElseThrow();
            assertThat(stored.status()).isEqualTo(ProviderConnectionDocument.STATUS_CONNECTED);
            assertThat(stored.providerUserId()).isEqualTo("test-site.nightscoutpro.com");
            assertThat(stored.encryptedSession()).isNotNull();
            assertThat(stored.encryptedSession().ciphertext()).doesNotContain(FakeNightscout.KEY);
            assertThat(stored.toString()).doesNotContain(FakeNightscout.KEY);
            assertThat(h.initialSyncs).containsExactly(UID);
            assertThat(h.connections.nextSyncAt(UID)).isEqualTo(NOW);
            assertThat(status.state()).isEqualTo("CONNECTED");
            assertThat(status.siteHost()).isEqualTo("test-site.nightscoutpro.com");
            assertThat(h.credentials.open(UID, stored.encryptedSession()).accessKey()).isEqualTo(FakeNightscout.KEY);
            // Bound to the user: another uid cannot open it.
            expectKind(() -> h.credentials.open("user-b", stored.encryptedSession()), Kind.TEMPORARILY_UNAVAILABLE);
        }

        @Test
        void everyRejectionStoresNothing() {
            expectKind(() -> h.connectionService.connect(UID, "http://test-site.nightscoutpro.com", FakeNightscout.KEY),
                    Kind.INVALID_SITE_URL);
            expectKind(() -> h.connectionService.connect(UID, "https://user:pw@test-site.nightscoutpro.com",
                    FakeNightscout.KEY), Kind.INVALID_SITE_URL);
            expectKind(() -> h.connectionService.connect(UID, "https://evil.example.com", FakeNightscout.KEY),
                    Kind.SITE_NOT_ALLOWED);
            expectKind(() -> h.connectionService.connect(UID, SITE, "not a key!"), Kind.INVALID_ACCESS_KEY);
            assertThat(h.upstream.requests).isEmpty();      // invalid input never reaches Nightscout

            expectKind(() -> h.connectionService.connect(UID, SITE, "wrong-key-000000"), Kind.ACCESS_KEY_REJECTED);
            h.upstream.permissions.put("treatments", "crud");
            expectKind(() -> h.connectionService.connect(UID, SITE, FakeNightscout.KEY), Kind.ACCESS_KEY_NOT_READ_ONLY);
            h.upstream.permissions.put("treatments", "");
            expectKind(() -> h.connectionService.connect(UID, SITE, FakeNightscout.KEY), Kind.PERMISSION_MISSING);
            h.upstream.permissions.put("treatments", "r");
            h.upstream.apiVersion = "2.0.0";
            expectKind(() -> h.connectionService.connect(UID, SITE, FakeNightscout.KEY), Kind.UNSUPPORTED_SERVER);
            h.upstream.apiVersion = "3.0.4";
            h.upstream.forcedStatus.put("/api/v3/version", 503);
            expectKind(() -> h.connectionService.connect(UID, SITE, FakeNightscout.KEY), Kind.UPSTREAM_UNAVAILABLE);

            assertThat(h.connections.find(UID, "NIGHTSCOUT")).isEmpty();
            assertThat(h.initialSyncs).isEmpty();
            assertThat(h.connectionService.status(UID).state()).isEqualTo("NOT_CONNECTED");
        }
    }

    @Nested
    class History {

        @Test
        void theInitialSyncStoresWhatNightscoutHasAndReportsTheRealCoverage() {
            h.entries(NOW.minus(Duration.ofMinutes(5)), 288);          // Nightscout only has one day
            h.upstream.treatment("t-1", NOW.minus(Duration.ofHours(3)), "Meal Bolus", 45.0, 4.5,
                    NOW.minus(Duration.ofHours(3)).toEpochMilli());
            h.connect();

            NightscoutSyncService.Outcome outcome = sync();

            assertThat(outcome.result()).isEqualTo("SUCCESS");
            assertThat(outcome.readings().sync().accepted()).isEqualTo(288);
            assertThat(outcome.treatments().sync().accepted()).isEqualTo(1);
            assertThat(outcome.readings().sync().complete()).isTrue();
            assertThat(h.connectionService.coverage(UID).availableHistoryDays()).isEqualTo(1.0);
            assertThat(h.connectionService.coverage(UID).initialHistoryDays()).isEqualTo(30);
            // The first request asked for 30 days, not assuming Nightscout has them.
            assertThat(h.upstream.requests).anyMatch(path -> path.startsWith("/api/v3/entries/history/"
                    + NOW.minus(Duration.ofDays(30)).plusSeconds(61).toEpochMilli()));
            assertThat(h.sources.find(UID, source()).orElseThrow().state(GlucoseCollection.READINGS).watermark())
                    .isEqualTo(NOW.minus(Duration.ofMinutes(5)));
        }

        @Test
        void thirtyDaysArePagedAndStoredCompletely() {
            h.entries(NOW, 8_640);                                     // exactly inside the 30-day window
            Instant tooOld = NOW.minus(Duration.ofDays(31));
            h.upstream.entry("too-old", tooOld, 99, tooOld.toEpochMilli());
            h.connect();

            NightscoutSyncService.Outcome outcome = sync();

            assertThat(outcome.readings().sync().accepted()).isEqualTo(8_640);
            assertThat(h.upstream.historyRequests(NightscoutClient.ENTRIES)).isEqualTo(18);   // 17 full pages + 1
            assertThat(stored(NOW.minus(Duration.ofDays(32)), NOW.plusSeconds(1))).hasSize(8_640)
                    .noneMatch(reading -> reading.observedAt().equals(tooOld));   // beyond the window: not requested
        }

        @Test
        void incrementalSyncsFetchOnlyChangesAndAReplayChangesNothing() {
            h.entries(NOW.minus(Duration.ofMinutes(5)), 50);
            h.connect();
            sync();
            h.upstream.entry("new-1", NOW.plusSeconds(60), 140, NOW.plusSeconds(60).toEpochMilli());
            h.upstream.entry("new-2", NOW.plusSeconds(120), 142, NOW.plusSeconds(120).toEpochMilli());
            h.clock.advance(Duration.ofMinutes(3));

            NightscoutSyncService.Outcome next = sync();
            NightscoutSyncService.Outcome replay = sync();

            assertThat(next.readings().sync().accepted()).isEqualTo(2);
            assertThat(next.readings().sync().duplicate()).isPositive();          // the overlap window re-reads
            assertThat(replay.result()).isEqualTo("NO_NEW_DATA");
            assertThat(replay.readings().sync().accepted()).isZero();
        }

        @Test
        void equalModificationTimesAtAPageBoundaryAreNeverSkipped() {
            h = new NightscoutTestHarness(3, 40);
            long base = NOW.minus(Duration.ofHours(2)).toEpochMilli();
            long[] modified = {base + 1, base + 2, base + 2, base + 3, base + 4};
            for (int i = 0; i < modified.length; i++) {
                h.upstream.entry("b-" + i, NOW.minus(Duration.ofMinutes(50 - 5L * i)), 120, modified[i]);
            }
            h.connect();

            NightscoutSyncService.Outcome outcome = sync();

            assertThat(outcome.readings().sync().complete()).isTrue();
            assertThat(outcome.readings().sync().accepted()).isEqualTo(5);
        }

        @Test
        void aFullPageOfOneModificationTimeHoldsTheCheckpointInsteadOfSkipping() {
            h = new NightscoutTestHarness(3, 40);
            long same = NOW.minus(Duration.ofHours(2)).toEpochMilli();
            for (int i = 0; i < 4; i++) {
                h.upstream.entry("s-" + i, NOW.minus(Duration.ofMinutes(40 - 5L * i)), 120, same);
            }
            h.connect();

            NightscoutSyncService.Outcome outcome = sync();

            assertThat(outcome.result()).isEqualTo("PARTIAL");
            assertThat(outcome.readings().incompleteReason()).isEqualTo("PAGINATION_STALLED");
            assertThat(h.sources.find(UID, source()).orElseThrow().state(GlucoseCollection.READINGS).watermark())
                    .isNull();
            assertThat(stored(NOW.minus(Duration.ofDays(1)), NOW)).hasSize(3);   // what was read is kept
        }

        @Test
        void thePageLimitHoldsTheCheckpointAndIsReported() {
            h = new NightscoutTestHarness(3, 2);
            h.entries(NOW.minus(Duration.ofMinutes(5)), 10);
            h.connect();

            NightscoutSyncService.Outcome outcome = sync();

            assertThat(outcome.result()).isEqualTo("PARTIAL");
            assertThat(outcome.readings().incompleteReason()).isEqualTo("PAGE_LIMIT");
            assertThat(outcome.readings().sync().complete()).isFalse();
            assertThat(h.sources.find(UID, source()).orElseThrow().state(GlucoseCollection.READINGS)
                    .checkpointVersion()).isZero();
        }
    }

    @Nested
    class RevisionsAndDeletes {

        private final Instant at = NOW.minus(Duration.ofHours(1));

        @Test
        void anUpstreamRevisionUpdatesTheStoredReading() {
            h.upstream.entry("r", at, 110, at.toEpochMilli());
            h.connect();
            sync();
            h.upstream.modify(NightscoutClient.ENTRIES, "r", NOW.plusSeconds(30).toEpochMilli(),
                    doc -> doc.put("sgv", 115));

            NightscoutSyncService.Outcome outcome = sync();

            assertThat(outcome.readings().sync().updated()).isEqualTo(1);
            assertThat(stored(at.minusSeconds(1), NOW)).singleElement()
                    .satisfies(reading -> assertThat(reading.valueMgDl()).isEqualTo(115.0));
        }

        @Test
        void aRevisionThatMovesTheTimeToAnotherWindowLeavesOnlyHistoryBehind() {
            Instant before = GlucoseBuckets.start(at).minusSeconds(60);
            Instant after = before.plusSeconds(180);
            h.upstream.entry("m", before, 110, before.toEpochMilli());
            h.connect();
            sync();
            h.upstream.modify(NightscoutClient.ENTRIES, "m", NOW.plusSeconds(30).toEpochMilli(), doc -> doc
                    .put("date", after.toEpochMilli()).put("dateString", after.toString()));

            sync();

            Instant oldWindow = GlucoseBuckets.start(before);
            assertThat(stored(oldWindow, oldWindow.plus(GlucoseBuckets.SIZE))).singleElement()
                    .satisfies(history -> assertThat(history.countable()).isFalse());
            assertThat(h.connectionService.glucose(UID, oldWindow, after.plusSeconds(1)).readings()).singleElement()
                    .satisfies(reading -> assertThat(reading.recordedAt()).isEqualTo(after));
        }

        @Test
        void aRecordDeletedInNightscoutIsKeptAsHistoryAndNoLongerCounted() {
            h.upstream.entry("d", at, 110, at.toEpochMilli());
            h.connect();
            sync();
            h.upstream.softDelete(NightscoutClient.ENTRIES, "d", NOW.plusSeconds(30).toEpochMilli());

            NightscoutSyncService.Outcome outcome = sync();

            assertThat(outcome.deletedAtSource()).isEqualTo(1);
            assertThat(stored(at.minusSeconds(1), NOW)).singleElement().satisfies(history -> {
                assertThat(history.valueMgDl()).isEqualTo(110.0);
                assertThat(history.qualityFlags()).contains(QualityFlag.DELETED_AT_SOURCE);
                assertThat(history.countable()).isFalse();
            });
            assertThat(h.connectionService.glucose(UID, at.minusSeconds(1), NOW).readings()).isEmpty();
        }

        @Test
        void unsupportedTreatmentsAreCountedNotStoredAndTempBasalIsNeverInsulin() {
            h.upstream.treatment("tb", at, "Temp Basal", null, null, at.toEpochMilli()).put("rate", 1.2)
                    .put("duration", 30);
            h.upstream.treatment("note", at.plusSeconds(60), "Note", null, null, at.plusSeconds(60).toEpochMilli());
            h.upstream.treatment("cb", at.plusSeconds(120), "Correction Bolus", null, 0.4,
                    at.plusSeconds(120).toEpochMilli()).putObject("carelink").put("activationType", "AUTOCORRECTION");
            h.connect();

            NightscoutSyncService.Outcome outcome = sync();

            assertThat(outcome.unsupportedTreatments()).isEqualTo(2);
            assertThat(h.connectionService.glucose(UID, at.minusSeconds(1), NOW).treatments()).singleElement()
                    .satisfies(t -> {
                        assertThat(t.type()).isEqualTo("CORRECTION_BOLUS");
                        assertThat(t.insulinUnits()).isEqualTo(0.4);
                        assertThat(t.carbsGrams()).isNull();
                        assertThat(t.bolusInitiation()).isEqualTo("AUTOMATIC");
                    });
        }
    }

    @Nested
    class FailuresAndSafety {

        @Test
        void aFailedBucketHoldsTheCheckpointAndARetryFillsTheGap() {
            h.entries(NOW.minus(Duration.ofMinutes(5)), 288);
            h.connect();
            Instant failing = GlucoseBuckets.start(NOW.minus(Duration.ofHours(7)));
            h.records.failingBuckets.add(failing);

            NightscoutSyncService.Outcome failed = sync();
            assertThat(failed.result()).isEqualTo("PARTIAL");
            assertThat(failed.readings().incompleteReason()).isEqualTo("STORAGE");
            assertThat(h.sources.find(UID, source()).orElseThrow().state(GlucoseCollection.READINGS).watermark())
                    .isNull();

            h.records.failingBuckets.clear();
            NightscoutSyncService.Outcome retry = sync();
            assertThat(retry.result()).isEqualTo("SUCCESS");
            assertThat(stored(NOW.minus(Duration.ofDays(2)), NOW)).hasSize(288);
        }

        @Test
        void aRevokedKeyMovesToReauthenticationKeepsTheDataAndDeletesTheCredentials() {
            h.entries(NOW.minus(Duration.ofMinutes(5)), 10);
            h.connect();
            sync();
            h.upstream.keyRevoked = true;

            expectKind(this::syncAgain, Kind.AUTH_FAILED);

            ProviderConnectionDocument connection = h.connections.find(UID, "NIGHTSCOUT").orElseThrow();
            assertThat(connection.status()).isEqualTo(ProviderConnectionDocument.STATUS_NEEDS_REAUTH);
            assertThat(connection.encryptedSession()).isNull();
            assertThat(h.connectionService.status(UID).state()).isEqualTo("AUTH_FAILED");
            assertThat(h.connectionService.glucose(UID, NOW.minus(Duration.ofHours(2)), NOW).readings()).hasSize(10);
            expectKind(this::syncAgain, Kind.AUTH_FAILED);
        }

        private void syncAgain() {
            sync();
        }

        @Test
        void aDisconnectDuringSyncStopsItAndNothingRestoresTheCredentials() {
            h.entries(NOW.minus(Duration.ofMinutes(5)), 10);
            h.connect();
            h.upstream.beforeHistory = once(path -> h.connectionService.disconnect(UID));

            expectKind(this::syncAgain, Kind.NOT_CONNECTED);

            ProviderConnectionDocument connection = h.connections.find(UID, "NIGHTSCOUT").orElseThrow();
            assertThat(connection.status()).isEqualTo(ProviderConnectionDocument.STATUS_DISCONNECTED);
            assertThat(connection.encryptedSession()).isNull();
            assertThat(h.connections.completions).isZero();
            assertThat(h.sources.find(UID, source())).isEmpty();      // no checkpoint was advanced or recorded
            assertThat(h.connectionService.status(UID).state()).isEqualTo("DISCONNECTED");
        }

        @Test
        void aReconnectDuringSyncNeverLetsTheOldRunTouchTheNewConnection() {
            h.entries(NOW.minus(Duration.ofMinutes(5)), 10);
            h.connect();
            h.clock.advance(Duration.ofSeconds(61));
            h.upstream.beforeHistory = once(path -> {
                h.clock.advance(Duration.ofSeconds(1));
                h.connectionService.connect(UID, SITE, FakeNightscout.KEY);   // same site, new sealed session
            });

            expectKind(() -> h.syncService.syncNow(UID), Kind.NOT_CONNECTED);

            ProviderConnectionDocument connection = h.connections.find(UID, "NIGHTSCOUT").orElseThrow();
            assertThat(connection.status()).isEqualTo(ProviderConnectionDocument.STATUS_CONNECTED);
            assertThat(connection.encryptedSession()).isNotNull();
            assertThat(connection.lastSyncResult()).isNull();          // the old run recorded nothing
            assertThat(h.connections.completions).isZero();
            assertThat(h.sources.find(UID, source())).isEmpty();
        }

        @Test
        void concurrentAndTooFrequentSyncsAreRefusedExplicitly() {
            h.connect();
            h.clock.advance(Duration.ofSeconds(61));
            h.connections.acquireSyncLease(UID, "NIGHTSCOUT", "other-worker", h.clock.instant(),
                    h.clock.instant().plus(Duration.ofMinutes(3)), Duration.ZERO);
            expectKind(() -> h.syncService.syncNow(UID), Kind.SYNC_IN_PROGRESS);
            assertThat(h.connectionService.status(UID).state()).isEqualTo("SYNCING");

            h.connections.expireLease(UID);
            assertThatThrownBy(() -> h.syncService.syncNow(UID)).isInstanceOfSatisfying(NightscoutException.class,
                    failure -> {
                        assertThat(failure.kind()).isEqualTo(Kind.THROTTLED);
                        assertThat(failure.retryAfter()).isPositive();
                    });
        }

        @Test
        void rateLimitingIsATemporaryFailureWithBackoff() {
            h.connect();
            h.upstream.forcedStatus.put("/api/v3/entries/history", 429);
            h.upstream.retryAfterSeconds = 120L;

            expectKind(this::syncAgain, Kind.UPSTREAM_UNAVAILABLE);

            assertThat(h.connectionService.status(UID).state()).isEqualTo("UPSTREAM_ERROR");
            assertThat(h.connectionService.status(UID).lastSyncResult()).isEqualTo("FAILED_RATE_LIMITED");
            assertThat(h.connections.nextSyncAt(UID)).isAfterOrEqualTo(h.clock.instant().plus(Duration.ofMinutes(10)));
        }

        @Test
        void aStalledFirestoreCallCannotBlockSynchronizationIndefinitely() throws Exception {
            h.connect();
            CountDownLatch hang = new CountDownLatch(1);
            h.connections.hangAcquire = hang;
            try {
                long started = System.nanoTime();
                RunOutcome outcome = h.syncService.runScheduled(UID, Trigger.SCHEDULED);
                assertThat(outcome).isEqualTo(RunOutcome.STORAGE_FAILED);
                assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
            } finally {
                hang.countDown();
            }
        }

        @Test
        void capacityRejectionsAreReportedNotSilentlyDropped() {
            Instant bucket = GlucoseBuckets.start(NOW.minus(Duration.ofHours(12)));
            for (int i = 0; i < 1_001; i++) {
                Instant at = bucket.plusSeconds(20L * i);
                h.upstream.entry("c-" + i, at, 120, at.toEpochMilli());
            }
            h.connect();

            NightscoutSyncService.Outcome outcome = sync();

            assertThat(outcome.result()).isEqualTo("PARTIAL");
            assertThat(outcome.readings().capacityRejected()).isEqualTo(1);
            assertThat(outcome.readings().sync().rejected()).isEqualTo(1);
        }
    }

    @Nested
    class StatusAndIsolation {

        @Test
        void statusSeparatesReadingTimeFromSyncTimeAndReportsFreshStaleAndEmpty() {
            h.connect();
            sync();
            assertThat(h.connectionService.status(UID).state()).isEqualTo("NO_DATA");

            h.upstream.entry("old", NOW.minus(Duration.ofMinutes(40)), 120,
                    NOW.minus(Duration.ofMinutes(40)).toEpochMilli());
            sync();
            StatusResponse stale = h.connectionService.status(UID);
            assertThat(stale.state()).isEqualTo("STALE");
            assertThat(stale.latestReading().recordedAt()).isEqualTo(NOW.minus(Duration.ofMinutes(40)));
            assertThat(stale.lastSyncAt()).isAfter(stale.latestReading().recordedAt());

            Instant fresh = h.clock.instant().minus(Duration.ofMinutes(2));
            h.upstream.entry("fresh", fresh, 125, fresh.toEpochMilli());
            sync();
            StatusResponse synced = h.connectionService.status(UID);
            assertThat(synced.state()).isEqualTo("SYNCED");
            assertThat(synced.latestReading().valueMgDl()).isEqualTo(125.0);
            assertThat(synced.latestReadingAgeMinutes()).isLessThanOrEqualTo(4);
        }

        @Test
        void twoUsersNeverSeeEachOthersData() {
            h.entries(NOW.minus(Duration.ofMinutes(5)), 20);
            h.connect();
            sync();
            h.connectionService.connect("user-b", "https://other-site.nightscoutpro.com", FakeNightscout.KEY);

            assertThat(h.connectionService.glucose(UID, NOW.minus(Duration.ofHours(3)), NOW).readings()).hasSize(20);
            assertThat(h.connectionService.glucose("user-b", NOW.minus(Duration.ofHours(3)), NOW).readings()).isEmpty();
            expectKind(() -> h.connectionService.glucose("user-c", NOW.minus(Duration.ofHours(3)), NOW),
                    Kind.NOT_CONNECTED);
            expectKind(() -> h.connectionService.glucose(UID, NOW, NOW.minus(Duration.ofHours(1))), Kind.INVALID_RANGE);
        }

        @Test
        void theSchedulerSynchronizesDueUsers() {
            h.entries(NOW.minus(Duration.ofMinutes(5)), 5);
            h.connect();
            NightscoutSyncScheduler scheduler = new NightscoutSyncScheduler(h.syncService, h.connections, h.bounded,
                    h.properties, h.clock, java.util.random.RandomGenerator.getDefault());
            try {
                NightscoutSyncScheduler.TickSummary tick = scheduler.tick();
                assertThat(tick.due()).isEqualTo(1);
                assertThat(tick.outcomes()).containsEntry(RunOutcome.SUCCESS, 1);
                assertThat(h.connections.nextSyncAt(UID)).isAfter(NOW);
                assertThat(scheduler.tick().due()).isZero();             // not due again until the interval passes
            } finally {
                scheduler.close();
            }
        }
    }

    /**
     * Long ingestions: the lease is renewed while buckets are written, and a run that loses its lease (expiry,
     * takeover, disconnect) or passes its hard deadline stops writing and never advances a checkpoint.
     */
    @Nested
    class LeaseDuringIngestion {

        /** Two days = 576 readings in 9 six-hour buckets (9 bucket merges). */
        private void twoDays() {
            h.entries(NOW.minus(Duration.ofMinutes(5)), 576);
            h.connect();
            h.clock.advance(Duration.ofSeconds(61));
        }

        private int storedCount() {
            return stored(NOW.minus(Duration.ofDays(3)), NOW.plusSeconds(1)).size();
        }

        @Test
        void theLeaseIsRenewedWhileALongIngestionRunsPastItsOriginalExpiry() {
            twoDays();
            // 40 s per bucket: 9 buckets take 360 s, twice the 180 s lease.
            h.records.beforeWrite = merge -> h.clock.advance(Duration.ofSeconds(40));

            NightscoutSyncService.Outcome outcome = h.syncService.syncNow(UID);

            // Fences carry the current time, so SUCCESS is only possible if the lease never lapsed for a moment.
            assertThat(outcome.result()).isEqualTo("SUCCESS");
            assertThat(storedCount()).isEqualTo(576);
            // Fences are requested before each 40 s bucket write: renewals fall due at 80, 160, 240 and 320 s
            // (every 60 s or more since the last one); the checkpoint at 360 s is 40 s after the last renewal.
            assertThat(h.connections.renewals).isEqualTo(4);
            assertThat(h.connections.longestLeaseGap()).isLessThan(Duration.ofMinutes(3));
            assertThat(h.sources.find(UID, source()).orElseThrow().state(GlucoseCollection.READINGS).watermark())
                    .isNotNull();
            assertThat(h.connections.completions).isEqualTo(1);
        }

        @Test
        void aTakeoverDuringIngestionStopsTheStaleWorkerBeforeItsNextWrite() {
            twoDays();
            h.records.beforeWrite = merge -> {
                if (merge == 4) {
                    // The lease expired (e.g. a long pause) and another worker took it over.
                    h.connections.expireLease(UID);
                    h.connections.acquireSyncLease(UID, "NIGHTSCOUT", "other-worker", h.clock.instant(),
                            h.clock.instant().plus(Duration.ofMinutes(3)), Duration.ZERO);
                }
            };

            expectKind(() -> h.syncService.syncNow(UID), Kind.SYNC_INTERRUPTED);

            assertThat(storedCount()).isLessThan(576);                 // buckets 4..9 were never written
            assertThat(h.sources.find(UID, source())).isEmpty();       // no run summary, no checkpoint
            assertThat(h.connections.completions).isZero();            // the stale worker completed nothing
            assertThat(h.connectionService.status(UID).state()).isEqualTo("SYNCING");   // the new owner keeps it
        }

        @Test
        void anExpiredLeaseStopsWritesEvenWhenNobodyTookItOver() {
            twoDays();
            h.records.beforeWrite = merge -> {
                if (merge == 3) {
                    h.clock.advance(Duration.ofMinutes(4));            // longer than the 3-minute lease, no renewal
                }
            };

            expectKind(() -> h.syncService.syncNow(UID), Kind.SYNC_INTERRUPTED);

            assertThat(storedCount()).isLessThan(576);
            assertThat(h.sources.find(UID, source())).isEmpty();
            assertThat(h.connections.completions).isZero();
        }

        @Test
        void aDisconnectDuringIngestionStopsWritesAndNothingRestoresTheCredentials() {
            twoDays();
            h.records.beforeWrite = merge -> {
                if (merge == 3) {
                    h.connectionService.disconnect(UID);
                }
            };

            expectKind(() -> h.syncService.syncNow(UID), Kind.NOT_CONNECTED);

            ProviderConnectionDocument connection = h.connections.find(UID, "NIGHTSCOUT").orElseThrow();
            assertThat(connection.status()).isEqualTo(ProviderConnectionDocument.STATUS_DISCONNECTED);
            assertThat(connection.encryptedSession()).isNull();
            assertThat(storedCount()).isLessThan(576);
            assertThat(h.sources.find(UID, source())).isEmpty();
            assertThat(h.connections.completions).isZero();
        }

        @Test
        void theHardRunDeadlineStopsTheRunHoldsTheCheckpointAndTheNextRunFinishes() {
            twoDays();
            // 100 s per bucket: the lease is renewed throughout, but 9 buckets exceed the 10-minute run limit.
            h.records.beforeWrite = merge -> h.clock.advance(Duration.ofSeconds(100));

            NightscoutSyncService.Outcome stopped = h.syncService.syncNow(UID);

            assertThat(stopped.result()).isEqualTo("PARTIAL");
            assertThat(stopped.readings().incompleteReason()).isEqualTo("RUN_DEADLINE");
            assertThat(storedCount()).isBetween(1, 575);
            assertThat(h.sources.find(UID, source())).isEmpty();       // checkpoint never written
            assertThat(h.connections.completions).isEqualTo(1);        // the run ended cleanly, lease released

            h.records.beforeWrite = merge -> { };
            NightscoutSyncService.Outcome next = sync();
            assertThat(next.result()).isEqualTo("SUCCESS");
            assertThat(storedCount()).isEqualTo(576);                 // no loss, no duplicates
        }
    }

    private static Consumer<String> once(Consumer<String> action) {
        boolean[] done = {false};
        return path -> {
            if (!done[0] && path.startsWith("/api/v3/entries/history/")) {
                done[0] = true;
                action.accept(path);
            }
        };
    }
}
