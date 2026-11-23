package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.repository.HealthSampleMerge;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.firebase.repository.ProviderSyncLease;
import com.repocare.backend.sensor.medtronic.MedtronicConnectionService.FetchResult;
import io.micrometer.core.instrument.MeterRegistry;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkBridgeException;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.GlucoseHistoryResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.GlucoseReadingResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.GlucoseStatistics;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.LatestGlucoseResponse;
import com.repocare.backend.sensor.medtronic.dto.MedtronicGlucoseResponses.MedtronicSyncResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Medtronic glucose: one manual sync into {@code healthSamples}, and the owner-scoped reads for the Medtronic page.
 *
 * <p>Storage rules: readings are MERGED per UTC-day bucket ({@link HealthSampleRepository#mergeSamples}) so a partial
 * or overlapping CareLink window can never delete history; re-syncing the same window writes nothing; other
 * providers' documents are never touched (the source is part of the document id and every query). Readings never go
 * to {@code sensorReadings}, the Dashboard or AI.
 *
 * <p>Session rules are inherited from {@link MedtronicConnectionService#fetchLatestReadings}: a refreshed session is
 * persisted (compare-and-set) before any reading is written, and only CareLink's reauth signal changes the status.
 * The background scheduler is Milestone 4; nothing here runs on a timer.
 */
public class MedtronicGlucoseService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedtronicGlucoseService.class);
    static final String PROVIDER = MedtronicSessionCodec.PROVIDER;
    static final Duration STALE_AFTER = Duration.ofMinutes(15);
    static final Duration LATEST_LOOKBACK = Duration.ofDays(7);
    static final Duration CGM_INTERVAL = Duration.ofMinutes(5);
    /** International consensus target range for CGM time-in-range (70–180 mg/dL). */
    static final int RANGE_LOW = 70;
    static final int RANGE_HIGH = 180;
    static final Map<String, Duration> PERIODS = Map.of(
            "3h", Duration.ofHours(3), "6h", Duration.ofHours(6), "12h", Duration.ofHours(12),
            "24h", Duration.ofHours(24));

    private final MedtronicConnectionService connectionService;
    private final ProviderConnectionRepository connectionRepository;
    private final HealthSampleRepository sampleRepository;
    private final MedtronicProperties properties;
    private final Clock clock;
    private final RandomGenerator random;
    private final MeterRegistry meterRegistry;
    /** Distinguishes this process in lease owners, so a restarted instance never mistakes an old lease for its own. */
    private final String instanceId = UUID.randomUUID().toString();
    private final AtomicLong runCounter = new AtomicLong();

    public MedtronicGlucoseService(
            MedtronicConnectionService connectionService,
            ProviderConnectionRepository connectionRepository,
            HealthSampleRepository sampleRepository,
            MedtronicProperties properties,
            Clock clock
    ) {
        this(connectionService, connectionRepository, sampleRepository, properties, clock, new SplittableRandom(),
                null);
    }

    /**
     * @param random        jitter source (inject a seeded one for deterministic tests)
     * @param meterRegistry optional; counters carry trigger and outcome only, never a uid or a value
     */
    public MedtronicGlucoseService(
            MedtronicConnectionService connectionService,
            ProviderConnectionRepository connectionRepository,
            HealthSampleRepository sampleRepository,
            MedtronicProperties properties,
            Clock clock,
            RandomGenerator random,
            MeterRegistry meterRegistry
    ) {
        this.connectionService = connectionService;
        this.connectionRepository = connectionRepository;
        this.sampleRepository = sampleRepository;
        this.properties = properties;
        this.clock = clock;
        this.random = random;
        this.meterRegistry = meterRegistry;
    }

    // ==== sync ==================================================================================================

    /** Who started a sync. Both go through the same fenced lease, so they can never run at once for one user. */
    public enum Trigger { MANUAL, SCHEDULED }

    /** What one scheduled attempt did, for scheduler logs and metrics (no health data). */
    public enum RunOutcome { SYNCED, SKIPPED_NOT_ELIGIBLE, SKIPPED_IN_PROGRESS, SKIPPED_THROTTLED, FAILED, LOST_LEASE }

    /** The scheduler view of one user attempt. {@code code} is a classified error code or {@code null}. */
    public record ScheduledRun(RunOutcome outcome, String code) {
    }

    /** The lease was taken over (expired and re-issued), or removed by a disconnect or reauth, mid-sync. */
    static final class LostLeaseException extends RuntimeException {
        LostLeaseException() {
            super("Medtronic sync lease was lost; nothing was written.");
        }
    }

    /** Manual sync: refused with 409 SYNC_IN_PROGRESS while another sync holds the lease, 429 within the gap. */
    public MedtronicSyncResponse sync(String uid) {
        Instant now = clock.instant();
        String owner = newOwner();
        ProviderSyncLease.Attempt attempt = connectionRepository.acquireSyncLease(uid, PROVIDER, owner, now,
                now.plus(leaseDuration()), properties.manualSyncMinInterval());
        switch (attempt.status()) {
            case NOT_ELIGIBLE -> throw notEligible(uid);
            case HELD -> throw new MedtronicConflictException("A Medtronic sync is already running.", "SYNC_IN_PROGRESS");
            case THROTTLED -> throw new MedtronicThrottledException(attempt.retryAfter());
            case ACQUIRED -> {
                // handled below
            }
        }
        try {
            MedtronicSyncResponse response = run(uid, owner, attempt.token(), now);
            count(Trigger.MANUAL, RunOutcome.SYNCED);
            return response;
        } catch (LostLeaseException lost) {
            count(Trigger.MANUAL, RunOutcome.LOST_LEASE);
            throw new MedtronicConflictException("Medtronic changed during the sync. Please try again.",
                    "SYNC_SUPERSEDED");
        } catch (RuntimeException failure) {
            count(Trigger.MANUAL, RunOutcome.FAILED);
            throw failure;
        }
    }

    /** Scheduled sync of one due user. Never throws: every outcome is classified for the scheduler. */
    public ScheduledRun runScheduled(String uid) {
        Instant now = clock.instant();
        String owner = newOwner();
        ProviderSyncLease.Attempt attempt;
        try {
            attempt = connectionRepository.acquireSyncLease(uid, PROVIDER, owner, now, now.plus(leaseDuration()),
                    properties.manualSyncMinInterval());
        } catch (RuntimeException exception) {
            return counted(new ScheduledRun(RunOutcome.FAILED, "LEASE_ERROR"));
        }
        switch (attempt.status()) {
            case NOT_ELIGIBLE -> {
                return counted(new ScheduledRun(RunOutcome.SKIPPED_NOT_ELIGIBLE, null));
            }
            case HELD -> {
                return counted(new ScheduledRun(RunOutcome.SKIPPED_IN_PROGRESS, null));
            }
            case THROTTLED -> {
                return counted(new ScheduledRun(RunOutcome.SKIPPED_THROTTLED, null));
            }
            case ACQUIRED -> {
                // handled below
            }
        }
        try {
            run(uid, owner, attempt.token(), now);
            return counted(new ScheduledRun(RunOutcome.SYNCED, null));
        } catch (LostLeaseException lost) {
            return counted(new ScheduledRun(RunOutcome.LOST_LEASE, null));
        } catch (CareLinkBridgeException exception) {
            return counted(new ScheduledRun(RunOutcome.FAILED, exception.code()));
        } catch (MedtronicConflictException exception) {
            return counted(new ScheduledRun(RunOutcome.FAILED, exception.reason()));
        } catch (RuntimeException exception) {
            return counted(new ScheduledRun(RunOutcome.FAILED, "INTERNAL_ERROR"));
        }
    }

    /**
     * One fenced sync. The Firestore lease transaction is already committed: no transaction is open while CareLink is
     * called. Order of effects:
     * <ol>
     *   <li>fetch (the M2 service persists a refreshed session by compare-and-set BEFORE returning);</li>
     *   <li>renew the lease: if it was lost, stop and write no reading;</li>
     *   <li>merge readings (M3, fetch-start ordered);</li>
     *   <li>record the outcome and release the lease in one fenced transaction.</li>
     * </ol>
     * Every failure path also records its outcome (fenced) so backoff survives a restart.
     */
    private MedtronicSyncResponse run(String uid, String owner, long token, Instant start) {
        ProviderConnectionDocument connection = connectionRepository.find(uid, PROVIDER).orElse(null);
        MetricSyncState previous = connection == null ? null : connection.metrics().get(MedtronicGlucoseMapper.DATA_TYPE);
        long failures = connection == null || connection.syncSchedule() == null
                ? 0 : connection.syncSchedule().failureCount();

        FetchResult fetched;
        try {
            fetched = connectionService.fetchLatestReadings(uid, null);
        } catch (CareLinkBridgeException exception) {
            completeFailure(uid, owner, token, previous, failures, start, exception.code(), delayKind(exception));
            throw exception;
        } catch (MedtronicConflictException exception) {
            completeFailure(uid, owner, token, previous, failures, start, exception.reason(), DelayKind.PERMANENT);
            throw exception;
        }

        // syncedAt = start, captured BEFORE the CareLink fetch: it orders this fetch against any concurrent or
        // late-committing one (CareLink has no per-reading revision), see HealthSampleMerger.
        MedtronicGlucoseMapper.Mapped mapped = MedtronicGlucoseMapper.map(uid, fetched.readings(),
                fetched.deviceFamily(), start, start);
        // Renew first: extends the lease for the writes and lets a lost lease abort early. It is NOT the guarantee —
        // the lease can still be lost after this commits, so every bucket merge re-checks it in its own transaction.
        Instant beforeWrites = clock.instant();
        if (!connectionRepository.renewSyncLease(uid, PROVIDER, owner, token, beforeWrites,
                beforeWrites.plus(leaseDuration()))) {
            LOGGER.info("Medtronic sync for uid={} lost its lease before writing; nothing was stored", uid);
            throw new LostLeaseException();
        }

        int added = 0;
        int updated = 0;
        int unchanged = 0;
        int staleSkipped = 0;
        try {
            for (HealthSampleMerge merge : mapped.merges()) {
                HealthSampleMerge.Result result = sampleRepository.mergeSamplesUnderLease(merge,
                        new ProviderSyncLease.Guard(PROVIDER, owner, token, clock.instant()));
                added += result.added();
                updated += result.updated();
                unchanged += result.unchanged();
                staleSkipped += result.staleSkipped();
            }
        } catch (ProviderSyncLease.LeaseNotHeldException lost) {
            // Lost between renew and this commit (disconnect, reconnect, takeover). This bucket was not written; any
            // earlier bucket committed while the lease was still valid. No outcome is recorded: it is not ours to write.
            LOGGER.info("Medtronic sync for uid={} lost its lease while writing; the remaining readings were not stored",
                    uid);
            throw new LostLeaseException();
        } catch (RuntimeException exception) {
            // Buckets already merged stay merged; the next sync re-merges the rest idempotently.
            completeFailure(uid, owner, token, previous, failures, start, "STORAGE_ERROR", DelayKind.TRANSIENT);
            throw exception;
        }

        String result = fetched.upstreamStale() ? "UPSTREAM_STALE"
                : mapped.accepted() == 0 ? "NO_DATA"
                : added + updated > 0 ? "SUCCESS" : "NO_NEW_DATA";
        Instant now = clock.instant();
        MetricSyncState metric = metric(previous, start, start, null, mapped.accepted(),
                latest(previous == null ? null : previous.syncedThrough(), mapped.newest()));
        boolean recorded = connectionRepository.completeSync(uid, PROVIDER, owner, token,
                new ProviderSyncLease.Completion(MedtronicGlucoseMapper.DATA_TYPE, metric, start, result,
                        nextAfterSuccess(now), 0, now));
        if (!recorded) {
            LOGGER.info("Medtronic sync for uid={} finished after losing its lease; outcome not recorded", uid);
        }
        LOGGER.info("Medtronic sync for uid={}: result={} received={} accepted={} rejected={} added={} updated={}"
                        + " staleSkipped={}",
                uid, result, mapped.received(), mapped.accepted(), mapped.rejected(), added, updated, staleSkipped);
        return new MedtronicSyncResponse(result, mapped.received(), mapped.accepted(), mapped.rejected(), added,
                updated, unchanged, staleSkipped, mapped.newest(), start);
    }

    /** How long to wait before the next attempt after a failure. */
    enum DelayKind { TRANSIENT, RATE_LIMITED, PERMANENT }

    static DelayKind delayKind(CareLinkBridgeException exception) {
        if (exception.kind() == CareLinkBridgeException.Kind.BRIDGE_AUTH_REJECTED
                || exception.kind() == CareLinkBridgeException.Kind.BAD_REQUEST) {
            return DelayKind.PERMANENT;   // our configuration or request is wrong: retrying soon cannot help
        }
        if ("CARELINK_RATE_LIMITED".equals(exception.code())) {
            return DelayKind.RATE_LIMITED;
        }
        if (exception.kind() == CareLinkBridgeException.Kind.CARELINK && !exception.retryable()) {
            return DelayKind.PERMANENT;
        }
        return DelayKind.TRANSIENT;       // unavailable, timeout, 5xx, malformed
    }

    private void completeFailure(String uid, String owner, long token, MetricSyncState previous, long failures,
            Instant start, String code, DelayKind kind) {
        try {
            Instant now = clock.instant();
            long newFailures = failures + 1;
            boolean recorded = connectionRepository.completeSync(uid, PROVIDER, owner, token,
                    new ProviderSyncLease.Completion(MedtronicGlucoseMapper.DATA_TYPE,
                            metric(previous, start, null, code, null, null), null, "FAILED_" + code,
                            nextAfterFailure(now, newFailures, kind), newFailures, now));
            if (!recorded) {
                // Disconnect or reauth removed the lease (NEEDS_REAUTH already explains itself), or a newer worker
                // owns it. Either way the newer state must not be overwritten.
                LOGGER.info("Medtronic sync failure for uid={} not recorded: lease no longer held", uid);
            }
        } catch (RuntimeException ignored) {
            // Bookkeeping must never mask the original failure; the lease simply expires.
        }
        LOGGER.info("Medtronic sync failed for uid={}: code={}", uid, code);
    }

    /** Success: one interval later, plus or minus 10% so users connected together do not stay in one burst. */
    Instant nextAfterSuccess(Instant now) {
        return now.plus(jittered(properties.scheduler().syncInterval()));
    }

    /** Failure: capped exponential backoff with 10% jitter; permanent errors wait the maximum straight away. */
    Instant nextAfterFailure(Instant now, long failureCount, DelayKind kind) {
        Duration interval = properties.scheduler().syncInterval();
        Duration max = properties.scheduler().maxBackoff();
        Duration delay;
        if (kind == DelayKind.PERMANENT) {
            delay = max;
        } else {
            int exponent = (int) Math.min(Math.max(failureCount - 1, 0), 20);
            delay = interval.multipliedBy(1L << exponent);
            if (kind == DelayKind.RATE_LIMITED) {
                delay = delay.multipliedBy(2);
            }
            if (delay.compareTo(max) > 0) {
                delay = max;
            }
        }
        return now.plus(jittered(delay));
    }

    private Duration jittered(Duration base) {
        double factor = 0.9 + 0.2 * random.nextDouble();
        return Duration.ofMillis(Math.max(1, Math.round(base.toMillis() * factor)));
    }

    private Duration leaseDuration() {
        return properties.scheduler().leaseDuration();
    }

    private String newOwner() {
        return instanceId + "-" + runCounter.incrementAndGet();
    }

    private MedtronicConflictException notEligible(String uid) {
        boolean needsReauth = connectionRepository.find(uid, PROVIDER)
                .map(c -> ProviderConnectionDocument.STATUS_NEEDS_REAUTH.equals(c.status())
                        || (ProviderConnectionDocument.STATUS_CONNECTED.equals(c.status())
                        && c.encryptedSession() == null))
                .orElse(false);
        return needsReauth
                ? new MedtronicConflictException("Medtronic needs to be reconnected.", "NEEDS_REAUTH")
                : new MedtronicConflictException("Medtronic is not connected.", "NOT_CONNECTED");
    }

    private static MetricSyncState metric(MetricSyncState previous, Instant attemptAt, Instant successAt,
            String error, Integer accepted, Instant syncedThrough) {
        String availability;
        if (error != null) {
            availability = previous == null ? "ERROR" : previous.availability();
        } else if (accepted != null && accepted > 0) {
            availability = "HAS_DATA";
        } else {
            availability = previous != null && "HAS_DATA".equals(previous.availability()) ? "HAS_DATA" : "NO_DATA";
        }
        return new MetricSyncState(
                availability,
                "medtronic-carelink",
                syncedThrough != null ? syncedThrough : previous == null ? null : previous.syncedThrough(),
                attemptAt,
                successAt != null ? successAt : previous == null ? null : previous.lastSuccessAt(),
                error,
                // Boxed on purpose: a primitive branch would unbox the null branch and throw.
                accepted != null ? Long.valueOf(accepted) : previous == null ? null : previous.lastPointCount(),
                null);
    }

    private void count(Trigger trigger, RunOutcome outcome) {
        if (meterRegistry != null) {
            meterRegistry.counter("repocare.medtronic.sync", "trigger", trigger.name(), "outcome", outcome.name())
                    .increment();
        }
    }

    private ScheduledRun counted(ScheduledRun run) {
        count(Trigger.SCHEDULED, run.outcome());
        return run;
    }

    private static Instant latest(Instant a, Instant b) {
        if (a == null) {
            return b;
        }
        return b == null || a.isAfter(b) ? a : b;
    }

    // ==== reads =================================================================================================

    /** Newest stored reading of the last 7 days. Works whether or not Medtronic is still connected. */
    public LatestGlucoseResponse latest(String uid) {
        Instant now = clock.instant();
        List<StoredReading> readings = stored(uid, now.minus(LATEST_LOOKBACK), now);
        Instant lastSyncAt = connectionRepository.find(uid, PROVIDER).map(ProviderConnectionDocument::lastSyncAt)
                .orElse(null);
        if (readings.isEmpty()) {
            return new LatestGlucoseResponse(PROVIDER, null, true, null, lastSyncAt);
        }
        StoredReading newest = readings.get(readings.size() - 1);
        Duration age = Duration.between(newest.time(), now);
        long ageMinutes = Math.max(0, age.toMinutes());
        return new LatestGlucoseResponse(PROVIDER, newest.response(), age.compareTo(STALE_AFTER) > 0, ageMinutes,
                lastSyncAt);
    }

    public GlucoseHistoryResponse history(String uid, String period) {
        String key = period == null || period.isBlank() ? "24h" : period.trim().toLowerCase(java.util.Locale.ROOT);
        Duration window = PERIODS.get(key);
        if (window == null) {
            throw new InvalidFilterException("period", "Period must be 3h, 6h, 12h or 24h.");
        }
        Instant to = clock.instant();
        Instant from = to.minus(window);
        List<StoredReading> readings = stored(uid, from, to);
        List<GlucoseReadingResponse> responses = readings.stream().map(StoredReading::response).toList();
        return new GlucoseHistoryResponse(PROVIDER, key, from, to, MedtronicGlucoseMapper.UNIT, responses,
                statistics(responses, window));
    }

    private record StoredReading(Instant time, double value, String direction) {

        GlucoseReadingResponse response() {
            return new GlucoseReadingResponse(time, value, MedtronicGlucoseMapper.UNIT, direction);
        }
    }

    /**
     * Stored MEDTRONIC blood-glucose points of {@code uid} in {@code [from, to]}, ascending. The repository query is
     * scoped by uid, source and data type; buckets are checked again here so nothing else can leak in.
     */
    private List<StoredReading> stored(String uid, Instant from, Instant to) {
        Instant end = to.plus(MedtronicGlucoseMapper.MAX_FUTURE_SKEW);
        List<HealthSampleBucketDocument> buckets = sampleRepository.findBuckets(uid, PROVIDER,
                MedtronicGlucoseMapper.DATA_TYPE, from, end, false);
        List<StoredReading> readings = new ArrayList<>();
        for (HealthSampleBucketDocument bucket : buckets) {
            if (!uid.equals(bucket.uid()) || !PROVIDER.equals(bucket.source())
                    || !MedtronicGlucoseMapper.DATA_TYPE.equals(bucket.dataType())
                    || !MedtronicGlucoseMapper.UNIT.equals(bucket.unit()) || bucket.bucketStart() == null) {
                continue;
            }
            Optional<HealthSampleBucketDocument.LatestTrend> trend = Optional.ofNullable(bucket.latestTrend());
            for (int i = 0; i < bucket.offsetsSeconds().size() && i < bucket.values().size(); i++) {
                Instant time = bucket.bucketStart().plusSeconds(bucket.offsetsSeconds().get(i));
                if (time.isBefore(from) || time.isAfter(end)) {
                    continue;
                }
                String direction = trend.filter(t -> time.equals(t.recordedAt()))
                        .map(t -> MedtronicGlucoseMapper.direction(t.direction()))
                        .orElse(null);
                readings.add(new StoredReading(time, bucket.values().get(i), direction));
            }
        }
        readings.sort(Comparator.comparing(StoredReading::time));
        // Parts of one bucket never overlap, but guard against duplicates anyway (one reading per instant).
        List<StoredReading> unique = new ArrayList<>(readings.size());
        for (StoredReading reading : readings) {
            if (unique.isEmpty() || !unique.get(unique.size() - 1).time().equals(reading.time())) {
                unique.add(reading);
            }
        }
        return unique;
    }

    static GlucoseStatistics statistics(List<GlucoseReadingResponse> readings, Duration window) {
        int count = readings.size();
        if (count == 0) {
            return new GlucoseStatistics(0, null, null, null, null, null, null, null, RANGE_LOW, RANGE_HIGH, 0.0,
                    null, null);
        }
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        double sum = 0;
        int below = 0;
        int above = 0;
        for (GlucoseReadingResponse reading : readings) {
            double value = reading.value();
            min = Math.min(min, value);
            max = Math.max(max, value);
            sum += value;
            if (value < RANGE_LOW) {
                below++;
            } else if (value > RANGE_HIGH) {
                above++;
            }
        }
        double mean = sum / count;
        double squares = 0;
        for (GlucoseReadingResponse reading : readings) {
            squares += Math.pow(reading.value() - mean, 2);
        }
        double expected = (double) window.toMinutes() / CGM_INTERVAL.toMinutes();
        return new GlucoseStatistics(
                count,
                min,
                max,
                round1(mean),
                count > 1 ? round1(Math.sqrt(squares / (count - 1))) : null,
                percent(below, count),
                percent(count - below - above, count),
                percent(above, count),
                RANGE_LOW,
                RANGE_HIGH,
                round1(Math.min(100.0, 100.0 * count / expected)),
                readings.get(0),
                readings.get(count - 1));
    }

    private static double percent(int part, int whole) {
        return round1(100.0 * part / whole);
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
