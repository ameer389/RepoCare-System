package com.repocare.backend.glucose.nightscout;

import com.fasterxml.jackson.databind.JsonNode;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.firebase.repository.GlucoseWriteFence;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.firebase.repository.ProviderSyncLease;
import com.repocare.backend.glucose.ingest.CheckpointAdvance;
import com.repocare.backend.glucose.ingest.CheckpointStatus;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.ingest.IngestionReport;
import com.repocare.backend.glucose.ingest.IngestionStatus;
import com.repocare.backend.glucose.ingest.RunSummary;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.nightscout.NightscoutException.Kind;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.CollectionSync;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Synchronizes one user's Nightscout site into the canonical glucose collections, incrementally and retry-safely.
 *
 * <p>A run: take the fenced per-user lease ({@code providerConnections}); re-read the connection so the run works on
 * the session that holds the lease; exchange the access key for a JWT; then, per collection (entries, treatments):
 * page through {@code /history/{lastModified}} from that collection's checkpoint, map, and ingest everything through
 * the canonical ingestion service with a {@link GlucoseWriteFence}. The checkpoint moves only when paging completed AND every
 * bucket was stored; otherwise it stays and the next run re-reads the same window (merges are idempotent).
 *
 * <p>Paging: history returns changes with server modification time STRICTLY greater than the cursor, oldest first.
 * When a full page ends, the next request starts one millisecond before the last row's time, so rows sharing that
 * time are re-read rather than skipped; a full page that consists of one single time cannot be advanced through and
 * leaves the checkpoint unchanged ({@code PAGINATION_STALLED}).
 *
 * <p>Window: the first run asks for {@code initialHistory} (30 days); later runs start {@code overlap} before the
 * checkpoint (late uploads whose time fell behind it), and every {@code deepEvery}-th checkpoint uses
 * {@code deepLookback}. Never logs the access key, JWT, URLs or glucose values; only counts and outcomes.
 */
public class NightscoutSyncService {

    private static final Logger LOGGER = LoggerFactory.getLogger(NightscoutSyncService.class);
    static final String PROVIDER = NightscoutConnectionService.PROVIDER;
    static final String METRIC = "glucose";

    public enum Trigger { MANUAL, SCHEDULED, INITIAL }

    /** For the scheduler: counts only. */
    public enum RunOutcome { SUCCESS, NO_NEW_DATA, PARTIAL, SKIPPED_IN_PROGRESS, SKIPPED_NOT_ELIGIBLE, AUTH_FAILED,
        UPSTREAM_FAILED, STORAGE_FAILED, SUPERSEDED }

    public record CollectionOutcome(CollectionSync sync, int unsupported, int deleted, int capacityRejected,
            String incompleteReason) {
    }

    public record Outcome(String result, CollectionOutcome readings, CollectionOutcome treatments) {

        public int unsupportedTreatments() {
            return treatments == null ? 0 : treatments.unsupported();
        }

        public int deletedAtSource() {
            return (readings == null ? 0 : readings.deleted()) + (treatments == null ? 0 : treatments.deleted());
        }
    }

    private final NightscoutProperties properties;
    private final NightscoutClient client;
    private final NightscoutCredentials credentials;
    private final ProviderConnectionRepository connections;
    private final GlucoseSourceRepository sources;
    private final GlucoseIngestionService ingestion;
    private final NightscoutConnectionService connectionService;
    private final BoundedCalls bounded;
    private final Clock clock;

    public NightscoutSyncService(NightscoutProperties properties, NightscoutClient client,
            NightscoutCredentials credentials, ProviderConnectionRepository connections,
            GlucoseSourceRepository sources, GlucoseIngestionService ingestion,
            NightscoutConnectionService connectionService, BoundedCalls bounded, Clock clock) {
        this.properties = properties;
        this.client = client;
        this.credentials = credentials;
        this.connections = connections;
        this.sources = sources;
        this.ingestion = ingestion;
        this.connectionService = connectionService;
        this.bounded = bounded;
        this.clock = clock;
    }

    /**
     * Sync Now. Throws {@link NightscoutException} with {@code NOT_CONNECTED}, {@code AUTH_FAILED},
     * {@code SYNC_IN_PROGRESS}, {@code THROTTLED}, {@code UPSTREAM_UNAVAILABLE} or {@code TEMPORARILY_UNAVAILABLE}.
     */
    public Outcome syncNow(String uid) {
        return run(uid, Trigger.MANUAL);
    }

    /** Background or initial run: never throws; returns what happened (for counting). */
    public RunOutcome runScheduled(String uid, Trigger trigger) {
        try {
            Outcome outcome = run(uid, trigger);
            return switch (outcome.result()) {
                case "SUCCESS" -> RunOutcome.SUCCESS;
                case "NO_NEW_DATA" -> RunOutcome.NO_NEW_DATA;
                default -> RunOutcome.PARTIAL;
            };
        } catch (NightscoutException failure) {
            return switch (failure.kind()) {
                case SYNC_IN_PROGRESS, THROTTLED -> RunOutcome.SKIPPED_IN_PROGRESS;
                case NOT_CONNECTED -> RunOutcome.SKIPPED_NOT_ELIGIBLE;
                case AUTH_FAILED -> RunOutcome.AUTH_FAILED;
                case TEMPORARILY_UNAVAILABLE -> RunOutcome.STORAGE_FAILED;
                default -> RunOutcome.UPSTREAM_FAILED;
            };
        } catch (FirestorePersistenceException storage) {
            return RunOutcome.STORAGE_FAILED;
        } catch (ProviderSyncLease.LeaseNotHeldException superseded) {
            return RunOutcome.SUPERSEDED;
        }
    }

    Outcome run(String uid, Trigger trigger) {
        Instant started = clock.instant();
        String owner = "nightscout-" + UUID.randomUUID();
        Duration minGap = trigger == Trigger.MANUAL ? properties.manualSyncMinInterval() : Duration.ZERO;
        ProviderSyncLease.Attempt attempt = bounded.call(() -> connections.acquireSyncLease(uid, PROVIDER, owner,
                started, started.plus(properties.leaseDuration()), minGap));
        switch (attempt.status()) {
            case HELD -> throw new NightscoutException(Kind.SYNC_IN_PROGRESS);
            case THROTTLED -> throw new NightscoutException(Kind.THROTTLED, attempt.retryAfter());
            case NOT_ELIGIBLE -> throw notEligible(uid);
            default -> {
                // acquired
            }
        }
        long token = attempt.token();
        // Re-read AFTER taking the lease: the run must use the session the lease belongs to.
        ProviderConnectionDocument connection = bounded.call(() -> connections.find(uid, PROVIDER)).orElse(null);
        if (connection == null || connection.encryptedSession() == null
                || !ProviderConnectionDocument.STATUS_CONNECTED.equals(connection.status())) {
            release(uid, owner, token);
            throw new NightscoutException(Kind.NOT_CONNECTED);
        }
        EncryptedValue session = connection.encryptedSession();
        long failures = connection.syncSchedule() == null ? 0 : connection.syncSchedule().failureCount();
        // Paging budget PER COLLECTION (counted from that collection's first page); the whole run is bounded
        // separately by maxRunDuration in the LeaseKeeper.
        Duration pagingBudget = (trigger == Trigger.MANUAL ? properties.manualRunBudget()
                : properties.scheduledRunBudget());
        try {
            NightscoutCredentials.Opened opened = credentials.open(uid, session);
            if (!opened.site().isTrusted(properties.trustedHostSuffixes())) {
                // The trusted list changed since the user connected: never contact the host.
                throw new NightscoutException(Kind.SITE_NOT_ALLOWED);
            }
            GlucoseSource source = connectionService.source(connection).orElseThrow(
                    () -> new NightscoutException(Kind.NOT_CONNECTED));
            String jwt = client.exchangeToken(opened.site(), opened.accessKey());
            LeaseKeeper lease = new LeaseKeeper(new Lease(uid, owner, token, session), started);
            CollectionOutcome readings = syncCollection(NightscoutClient.ENTRIES, opened.site(), jwt, source, lease,
                    pagingBudget);
            CollectionOutcome treatments = syncCollection(NightscoutClient.TREATMENTS, opened.site(), jwt, source,
                    lease, pagingBudget);
            String result = result(readings, treatments);
            complete(uid, owner, token, result, readings, true, failures);
            LOGGER.info("Nightscout sync: trigger={} result={} readings={} treatments={}", trigger, result,
                    readings.sync(), treatments.sync());
            return new Outcome(result, readings, treatments);
        } catch (NightscoutException failure) {
            if (failure.kind() == Kind.ACCESS_KEY_REJECTED) {
                // Only for the session this run used: a stale signal can never disconnect a newer connection.
                bounded.call(() -> connections.markNotConnectedIfSessionMatches(uid, PROVIDER, session,
                        ProviderConnectionDocument.STATUS_NEEDS_REAUTH, "ACCESS_KEY_REJECTED", clock.instant()));
                LOGGER.info("Nightscout sync: access key no longer accepted; reconnect required");
                throw new NightscoutException(Kind.AUTH_FAILED);
            }
            String result = failure.kind() == Kind.RATE_LIMITED ? "FAILED_RATE_LIMITED"
                    : failure.kind() == Kind.TEMPORARILY_UNAVAILABLE ? "FAILED_STORAGE" : "FAILED_UPSTREAM";
            complete(uid, owner, token, result, null, false, failures);
            LOGGER.info("Nightscout sync failed: trigger={} result={}", trigger, result);
            throw failure.kind() == Kind.TEMPORARILY_UNAVAILABLE ? failure
                    : new NightscoutException(Kind.UPSTREAM_UNAVAILABLE, failure.retryAfter());
        } catch (ProviderSyncLease.LeaseNotHeldException superseded) {
            // Disconnected, reconnected or taken over meanwhile: stop without touching the connection.
            LOGGER.info("Nightscout sync superseded: trigger={}", trigger);
            if (trigger == Trigger.MANUAL) {
                boolean connected = bounded.call(() -> connections.find(uid, PROVIDER))
                        .map(c -> ProviderConnectionDocument.STATUS_CONNECTED.equals(c.status())
                                && session.equals(c.encryptedSession()))
                        .orElse(false);
                // Still the same connection: the lease expired or another run took over. Otherwise it is gone.
                throw new NightscoutException(connected ? Kind.SYNC_INTERRUPTED : Kind.NOT_CONNECTED);
            }
            throw superseded;
        } catch (FirestorePersistenceException storage) {
            try {
                complete(uid, owner, token, "FAILED_STORAGE", null, false, failures);
            } catch (RuntimeException ignored) {
                // The lease expires on its own.
            }
            LOGGER.warn("Nightscout sync storage failure: trigger={} category={}", trigger,
                    storage.getClass().getSimpleName());
            throw storage;
        }
    }

    /** The lease this run holds, and the sealed session it started with. */
    private record Lease(String uid, String owner, long token, EncryptedValue session) {
    }

    /** The run went past {@code maxRunDuration}; it stops where it is (checkpoint unchanged). */
    private static final class RunDeadlineExceeded extends RuntimeException {

        RunDeadlineExceeded() {
            super("Run deadline exceeded.");
        }
    }

    /**
     * The single place where a run proves it still holds its lease. Called before every history page, before every
     * bucket write and before the checkpoint ({@link GlucoseIngestionService.FenceProvider}):
     * <ul>
     *   <li>stops the run when it is past {@code maxRunDuration} (bounded execution);</li>
     *   <li>renews the lease once a third of its lifetime has passed since the last renewal; a refused renewal
     *       (expired and taken over, disconnected, reconnected) stops the run at once;</li>
     *   <li>hands out a fence stamped with the CURRENT time, so even an expired lease that nobody took over is
     *       refused by the write transaction itself.</li>
     * </ul>
     */
    private final class LeaseKeeper implements GlucoseIngestionService.FenceProvider {

        private final Lease lease;
        private final Instant hardDeadline;
        private Instant renewedAt;
        private int renewals;

        LeaseKeeper(Lease lease, Instant acquiredAt) {
            this.lease = lease;
            this.renewedAt = acquiredAt;
            this.hardDeadline = acquiredAt.plus(properties.maxRunDuration());
        }

        String uid() {
            return lease.uid();
        }

        void heartbeat() {
            Instant now = clock.instant();
            if (now.isAfter(hardDeadline)) {
                throw new RunDeadlineExceeded();
            }
            if (!now.isBefore(renewedAt.plus(properties.renewEvery()))) {
                boolean held = bounded.call(() -> connections.renewSyncLease(lease.uid(), PROVIDER, lease.owner(),
                        lease.token(), now, now.plus(properties.leaseDuration())));
                if (!held) {
                    throw new ProviderSyncLease.LeaseNotHeldException();
                }
                renewedAt = now;
                renewals++;
            }
        }

        @Override
        public GlucoseWriteFence current() {
            heartbeat();
            return new GlucoseWriteFence(new ProviderSyncLease.Guard(PROVIDER, lease.owner(), lease.token(),
                    clock.instant()), lease.session());
        }
    }

    private CollectionOutcome syncCollection(String collection, NightscoutSite site, String jwt, GlucoseSource source,
            LeaseKeeper lease, Duration pagingBudget) {
        try {
            return fetchAndIngest(collection, site, jwt, source, lease, pagingBudget);
        } catch (RunDeadlineExceeded stopped) {
            // Bounded execution: whatever was already merged stays; the checkpoint was not written.
            return new CollectionOutcome(new CollectionSync(0, 0, 0, 0, 0, 0, 0, 0, false), 0, 0, 0, "RUN_DEADLINE");
        }
    }

    private CollectionOutcome fetchAndIngest(String collection, NightscoutSite site, String jwt, GlucoseSource source,
            LeaseKeeper lease, Duration pagingBudget) {
        Instant deadline = clock.instant().plus(pagingBudget);
        GlucoseCollection target = NightscoutClient.ENTRIES.equals(collection) ? GlucoseCollection.READINGS
                : GlucoseCollection.TREATMENTS;
        GlucoseSourceDocument.CollectionState state = sources.find(lease.uid(), source)
                .map(document -> document.state(target)).orElse(GlucoseSourceDocument.CollectionState.EMPTY);
        long version = state.checkpointVersion();
        Instant watermark = state.watermark();
        long cursor;
        if (watermark == null) {
            cursor = clock.instant().minus(properties.initialHistory()).toEpochMilli();
        } else {
            boolean deep = version > 0 && version % properties.deepEvery() == 0;
            cursor = watermark.minus(deep ? properties.deepLookback() : properties.overlap()).toEpochMilli();
        }
        Map<String, JsonNode> rows = new LinkedHashMap<>();
        List<JsonNode> anonymous = new ArrayList<>();
        Long newest = watermark == null ? null : watermark.toEpochMilli();
        boolean complete = false;
        String incomplete = null;
        for (int page = 0; page < properties.maxPagesPerRun(); page++) {
            if (clock.instant().isAfter(deadline)) {
                incomplete = "TIME_BUDGET";
                break;
            }
            lease.heartbeat();
            List<JsonNode> batch = client.history(site, jwt, collection, cursor, properties.pageSize());
            for (JsonNode row : batch) {
                String id = NightscoutMapper.id(row);
                if (id == null) {
                    anonymous.add(row);
                } else {
                    rows.remove(id);          // keep the latest change, in arrival (= modification) order
                    rows.put(id, row);
                }
                Long modified = NightscoutMapper.serverModified(row, collection);
                if (modified != null && (newest == null || modified > newest)) {
                    newest = modified;
                }
            }
            if (batch.size() < properties.pageSize()) {
                complete = true;
                break;
            }
            Long last = NightscoutMapper.serverModified(batch.get(batch.size() - 1), collection);
            if (last == null) {
                incomplete = "PAGINATION_UNORDERED";
                break;
            }
            long next = last - 1;     // re-read the boundary time: history is strictly "greater than"
            if (next <= cursor) {
                incomplete = "PAGINATION_STALLED";
                break;
            }
            cursor = next;
        }
        if (!complete && incomplete == null) {
            incomplete = "PAGE_LIMIT";
        }
        List<JsonNode> all = new ArrayList<>(rows.values());
        all.addAll(anonymous);
        CheckpointAdvance advance = complete && newest != null
                && (watermark == null || newest >= watermark.toEpochMilli())
                ? new CheckpointAdvance(version, Instant.ofEpochMilli(newest)) : null;
        IngestionReport report;
        int unsupported;
        int deleted;
        if (target == GlucoseCollection.READINGS) {
            NightscoutMapper.Entries mapped = NightscoutMapper.entries(all);
            unsupported = mapped.unsupported();
            deleted = mapped.deleted();
            report = ingestion.ingestReadings(lease.uid(), source, mapped.records(), advance, lease);
        } else {
            NightscoutMapper.Treatments mapped = NightscoutMapper.treatments(all);
            unsupported = mapped.unsupported();
            deleted = mapped.deleted();
            report = ingestion.ingestTreatments(lease.uid(), source, mapped.records(), advance, lease);
        }
        RunSummary summary = report.summary();
        boolean stored = summary.status() == IngestionStatus.SUCCEEDED;
        boolean advanced = advance == null || report.checkpoint() == CheckpointStatus.ADVANCED;
        if (complete && !stored) {
            incomplete = "STORAGE";
        } else if (complete && !advanced) {
            incomplete = "CHECKPOINT_" + report.checkpoint().name();
        }
        int capacity = summary.rejectionReasons().getOrDefault("BUCKET_CAPACITY", 0);
        CollectionSync sync = new CollectionSync(summary.received(), summary.accepted(), summary.updated(),
                summary.duplicate(), summary.stale(), summary.conflicting(), summary.rejected(), summary.failed(),
                complete && stored && advanced);
        return new CollectionOutcome(sync, unsupported, deleted, capacity, incomplete);
    }

    /**
     * {@code PARTIAL} when a collection did not finish or some valid records were refused for capacity (reported, not
     * silently dropped); {@code NO_NEW_DATA} when nothing changed; otherwise {@code SUCCESS}.
     */
    static String result(CollectionOutcome readings, CollectionOutcome treatments) {
        if (!readings.sync().complete() || !treatments.sync().complete()
                || readings.capacityRejected() > 0 || treatments.capacityRejected() > 0) {
            return "PARTIAL";
        }
        int changed = readings.sync().accepted() + readings.sync().updated() + treatments.sync().accepted()
                + treatments.sync().updated() + readings.sync().conflicting() + treatments.sync().conflicting();
        return changed == 0 ? "NO_NEW_DATA" : "SUCCESS";
    }

    private void complete(String uid, String owner, long token, String result, CollectionOutcome readings,
            boolean succeeded, long previousFailures) {
        Instant now = clock.instant();
        long failures = succeeded ? 0 : previousFailures + 1;
        Duration delay;
        if (!succeeded) {
            long factor = 1L << Math.min(failures, 10);
            Duration backoff = properties.syncInterval().multipliedBy(factor);
            delay = backoff.compareTo(properties.maxBackoff()) > 0 ? properties.maxBackoff() : backoff;
        } else if ("PARTIAL".equals(result)) {
            delay = Duration.ofSeconds(30);   // continue a large backfill soon
        } else {
            delay = properties.syncInterval();
        }
        boolean clean = "SUCCESS".equals(result) || "NO_NEW_DATA".equals(result);
        String availability = !succeeded ? "ERROR"
                : readings != null && readings.sync().received() > 0 ? "HAS_DATA" : "UNKNOWN";
        MetricSyncState metric = new MetricSyncState(availability, "NIGHTSCOUT", null, now, succeeded ? now : null,
                succeeded ? null : result, readings == null ? null
                        : (long) (readings.sync().accepted() + readings.sync().updated()), null);
        ProviderSyncLease.Completion completion = new ProviderSyncLease.Completion(METRIC, metric,
                clean ? now : null, result, now.plus(delay), failures, now);
        boolean recorded = bounded.call(() -> connections.completeSync(uid, PROVIDER, owner, token, completion));
        if (!recorded) {
            LOGGER.info("Nightscout sync completion not recorded: lease no longer held");
        }
    }

    private void release(String uid, String owner, long token) {
        try {
            bounded.run(() -> connections.releaseSyncLease(uid, PROVIDER, owner, token));
        } catch (RuntimeException ignored) {
            // The lease expires on its own.
        }
    }

    private NightscoutException notEligible(String uid) {
        Optional<ProviderConnectionDocument> connection = bounded.call(() -> connections.find(uid, PROVIDER));
        boolean reauth = connection.map(c -> ProviderConnectionDocument.STATUS_NEEDS_REAUTH.equals(c.status()))
                .orElse(false);
        return new NightscoutException(reauth ? Kind.AUTH_FAILED : Kind.NOT_CONNECTED);
    }
}
