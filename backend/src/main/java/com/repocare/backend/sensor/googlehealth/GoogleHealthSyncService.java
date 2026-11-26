package com.repocare.backend.sensor.googlehealth;

import com.fasterxml.jackson.databind.JsonNode;
import com.repocare.backend.firebase.document.DailyMetricDocument;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.HealthSessionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.PairedWearable;
import com.repocare.backend.firebase.repository.DailyMetricRepository;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.HealthSessionRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.sensor.googlehealth.GoogleHealthApiClient.CallCounter;
import com.repocare.backend.sensor.googlehealth.GoogleHealthDataPointMapper.SamplePoint;
import com.repocare.backend.sensor.googlehealth.GoogleHealthMetricCatalog.Kind;
import com.repocare.backend.sensor.googlehealth.GoogleHealthMetricCatalog.Metric;
import com.repocare.backend.sensor.googlehealth.dto.GoogleHealthSyncResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * On-demand synchronization (design G11, §9). Every trigger calls {@link #sync}; a scheduler or webhooks can call it
 * later without changing storage or mapping.
 *
 * <p>Per metric: window = [checkpoint − lookback, now] (bounded by the backfill window), fetched in chunks; each chunk
 * is written idempotently (deterministic IDs, bucket/session replacement) and then checkpointed, so a run stopped by
 * the time or request budget resumes where it left off.
 *
 * <p>Lease (GH-3): the sync renews its lease before every chunk and stops for good, without writing, once another
 * owner (a data deletion, or a later sync after this lease expired) holds it. Every write needs at least
 * {@link #LEASE_WRITE_MARGIN} of lease left, and a chunk's Google calls stop at {@link #CHUNK_TIME_LIMIT}, so a sync
 * never writes after its lease could have been taken over: a deletion always wins over an older sync.
 */
public class GoogleHealthSyncService {

    private static final Logger LOGGER = LoggerFactory.getLogger(GoogleHealthSyncService.class);
    static final String PROVIDER = GoogleHealthScopes.PROVIDER;
    static final String SOURCE = GoogleHealthDataPointMapper.SOURCE;
    static final Duration LEASE_DURATION = Duration.ofMinutes(2);
    /**
     * No page or retry of a chunk starts after this time from the chunk's start. With one call in flight (at most 5 s
     * connect + 20 s read) and {@link #LEASE_WRITE_MARGIN}, a chunk ends well inside the lease renewed before it:
     * 60 + 25 + 30 = 115 s, under {@link #LEASE_DURATION}.
     */
    static final Duration CHUNK_TIME_LIMIT = Duration.ofSeconds(60);
    /** A write starts only while at least this much of the lease is left. */
    static final Duration LEASE_WRITE_MARGIN = Duration.ofSeconds(30);
    static final int MAX_CALLS_PER_SYNC = 200;
    /** Daily values and sessions are cheap (one call): this trailing window is read again on every sync. */
    static final Duration DAILY_LOOKBACK = Duration.ofDays(3);
    /**
     * Samples read within this time after their chunk ended are read once more after it (late uploads, corrections).
     * Bounded: each sample chunk is read at most twice.
     */
    static final Duration SAMPLE_SETTLE = Duration.ofDays(2);
    /** Chunk for hourly-bucket (high-volume) samples; heart rate is ~37k points (~24 MB of JSON) per day. */
    static final Duration HIGH_VOLUME_CHUNK = Duration.ofHours(6);
    static final Duration DAY_CHUNK = Duration.ofDays(1);
    static final Duration MIN_REMAINING_FOR_SAMPLE_CHUNK = Duration.ofSeconds(3);
    static final Duration UNSUPPORTED_RETRY_AFTER = Duration.ofDays(7);
    private static final int DAILY_CHUNK_DAYS = 30;
    private static final int SAMPLE_PAGE_SIZE = 10_000;
    private static final int SESSION_PAGE_SIZE = 25;

    static final String AVAILABILITY_UNKNOWN = "UNKNOWN";
    static final String AVAILABILITY_HAS_DATA = "HAS_DATA";
    static final String AVAILABILITY_NO_DATA = "NO_DATA";
    static final String AVAILABILITY_NOT_GRANTED = "NOT_GRANTED";
    static final String AVAILABILITY_UNSUPPORTED = "UNSUPPORTED";
    static final String AVAILABILITY_ERROR = "ERROR";
    static final String FAMILY_ALL = "all-sources";

    private final GoogleHealthProperties properties;
    private final GoogleHealthConnectionService connectionService;
    private final GoogleHealthApiClient apiClient;
    private final ProviderConnectionRepository connectionRepository;
    private final HealthSampleRepository sampleRepository;
    private final DailyMetricRepository dailyRepository;
    private final HealthSessionRepository sessionRepository;
    private final GoogleHealthLatestReadingsWriter latestReadingsWriter;
    private final Clock clock;

    public GoogleHealthSyncService(
            GoogleHealthProperties properties,
            GoogleHealthConnectionService connectionService,
            GoogleHealthApiClient apiClient,
            ProviderConnectionRepository connectionRepository,
            HealthSampleRepository sampleRepository,
            DailyMetricRepository dailyRepository,
            HealthSessionRepository sessionRepository,
            GoogleHealthLatestReadingsWriter latestReadingsWriter,
            Clock clock
    ) {
        this.properties = properties;
        this.connectionService = connectionService;
        this.apiClient = apiClient;
        this.connectionRepository = connectionRepository;
        this.sampleRepository = sampleRepository;
        this.dailyRepository = dailyRepository;
        this.sessionRepository = sessionRepository;
        this.latestReadingsWriter = latestReadingsWriter;
        this.clock = clock;
    }

    public enum Trigger { MANUAL, APP_OPEN }

    public GoogleHealthSyncResponse sync(String uid, Trigger trigger) {
        ProviderConnectionDocument connection = connectionRepository.find(uid, PROVIDER)
                .filter(ProviderConnectionDocument::isConnected)
                .orElseThrow(() -> new GoogleHealthConflictException("Google Health is not connected.", "NOT_CONNECTED"));
        Instant start = clock.instant();
        Duration minInterval = trigger == Trigger.APP_OPEN
                ? properties.syncMinInterval()
                : properties.manualSyncMinInterval();
        if (connection.lastSyncAt() != null && start.isBefore(connection.lastSyncAt().plus(minInterval))) {
            if (trigger == Trigger.APP_OPEN) {
                return new GoogleHealthSyncResponse("SKIPPED_RECENT", connection.lastSyncAt(), List.of(), List.of(),
                        List.of(), 0);
            }
            throw new GoogleHealthThrottledException(Duration.between(start, connection.lastSyncAt().plus(minInterval)));
        }
        String leaseOwner = UUID.randomUUID().toString();
        if (!connectionRepository.acquireLease(uid, PROVIDER, leaseOwner, start, start.plus(LEASE_DURATION))) {
            throw new GoogleHealthConflictException("A Google Health sync is already running.", "SYNC_IN_PROGRESS");
        }
        try {
            return runSync(uid, connectionService.accessGrant(uid), start, leaseOwner);
        } finally {
            connectionRepository.releaseLease(uid, PROVIDER, leaseOwner);
        }
    }

    private GoogleHealthSyncResponse runSync(String uid, GoogleHealthConnectionService.AccessGrant grant,
            Instant start, String leaseOwner) {
        ProviderConnectionDocument connection = grant.connection();
        Instant deadline = start.plus(properties.syncTimeBudget());
        CallCounter calls = new CallCounter(MAX_CALLS_PER_SYNC, clock);
        RunContext context = new RunContext(uid, grant.accessToken(), calls, deadline, leaseOwner);
        try {
            // The token refresh may have taken a while: renew before the first write.
            renewLease(context);
            return runSyncHoldingLease(context, connection);
        } catch (LeaseLostException exception) {
            // Another operation holds the lease now (for example a data deletion): write nothing more.
            LOGGER.warn("Google Health sync uid={} stopped: lease taken over, nothing more written", uid);
            List<String> pending = GoogleHealthMetricCatalog.all().stream()
                    .map(Metric::key)
                    .filter(key -> !context.synced.contains(key) && !context.failed.contains(key))
                    .toList();
            return new GoogleHealthSyncResponse("PARTIAL", connection.lastSyncAt(), List.copyOf(context.synced),
                    pending, List.copyOf(context.failed), context.records);
        }
    }

    private GoogleHealthSyncResponse runSyncHoldingLease(RunContext context, ProviderConnectionDocument connection) {
        String uid = context.uid;
        CallCounter calls = context.calls;
        List<PairedWearable> wearables = pairedWearables(context.accessToken, calls);
        List<MetricRun> active = new ArrayList<>();
        for (Metric metric : scheduleOrder(connection)) {
            MetricRun run = prepare(context, metric, connection);
            if (run != null) {
                active.add(run);
            }
        }
        // Round-robin: every metric gets one chunk per round, so a high-volume metric can never use a whole run while
        // others wait. Metrics left over keep their older lastAttemptAt and are scheduled first next time.
        boolean progressed = true;
        while (!active.isEmpty() && progressed && !context.budgetExhausted) {
            progressed = false;
            for (var iterator = active.iterator(); iterator.hasNext() && !context.budgetExhausted; ) {
                MetricRun run = iterator.next();
                if (!hasTimeFor(context, run)) {
                    continue;
                }
                progressed = true;
                if (step(context, run)) {
                    iterator.remove();
                }
            }
        }
        for (MetricRun run : active) {
            context.pending.add(run.metric.key());
        }
        if (properties.latestReadingsEnabled()) {
            ensureWritable(context);
            latestReadingsWriter.write(uid, context.latestHeartRate, context.latestSpo2, clock.instant());
        }
        ensureWritable(context);
        Instant finished = clock.instant();
        String result = context.pending.isEmpty() && context.failed.isEmpty() ? "SUCCESS" : "PARTIAL";
        connectionRepository.updateSyncSummary(uid, PROVIDER, finished, result, wearables, finished);
        LOGGER.info("Google Health sync uid={} result={} synced={} pending={} failed={} records={} calls={}", uid,
                result, context.synced.size(), context.pending.size(), context.failed.size(), context.records,
                calls.count());
        return new GoogleHealthSyncResponse(result, finished, List.copyOf(context.synced), List.copyOf(context.pending),
                List.copyOf(context.failed), context.records);
    }

    /**
     * Persisted fair order: least recently attempted first (never attempted first of all), then cheap kinds before
     * high-volume samples, then catalog order. {@code lastAttemptAt} is saved after every chunk, so a metric that
     * did not get a turn in one run leads the next one.
     */
    static List<Metric> scheduleOrder(ProviderConnectionDocument connection) {
        List<Metric> all = GoogleHealthMetricCatalog.all();
        return all.stream()
                .sorted(Comparator
                        .comparing((Metric metric) -> {
                            MetricSyncState state = connection.metrics().get(metric.key());
                            return state == null ? null : state.lastAttemptAt();
                        }, Comparator.nullsFirst(Comparator.<Instant>naturalOrder()))
                        .thenComparing(metric -> metric.isSampleKind() ? 1 : 0)
                        .thenComparing(all::indexOf))
                .toList();
    }

    /** Plans the metric's chunks for this run, or returns {@code null} when it needs no Google calls now. */
    private MetricRun prepare(RunContext context, Metric metric, ProviderConnectionDocument connection) {
        MetricSyncState previous = connection.metrics().get(metric.key());
        Instant now = clock.instant();
        if (!connection.grantedScopes().contains(metric.scope())) {
            saveState(context, new MetricRun(metric, previous, null, List.of()), AVAILABILITY_NOT_GRANTED, null,
                    now, false);
            return null;
        }
        // A state written after a rejected filter (our request bug) is not trusted: retry it now, with the wearables
        // family again, instead of honoring the UNSUPPORTED back-off or the all-sources fallback it caused.
        boolean recoverFromFilterError = previous != null
                && GoogleHealthApiException.REASON_INVALID_FILTER.equals(previous.lastError());
        if (!recoverFromFilterError && previous != null && AVAILABILITY_UNSUPPORTED.equals(previous.availability())
                && previous.lastAttemptAt() != null && now.isBefore(previous.lastAttemptAt().plus(UNSUPPORTED_RETRY_AFTER))) {
            return null;
        }
        boolean wearables = metric.wearablesOnly()
                && (previous == null || recoverFromFilterError || !FAMILY_ALL.equals(previous.sourceFamily()));
        if (recoverFromFilterError) {
            // The failed attempts stored nothing and their availability is meaningless: plan a fresh backfill.
            previous = new MetricSyncState(null, null, null, previous.lastAttemptAt(), null, null, 0L, null);
        }
        return metric.isSampleKind()
                ? planSamples(metric, previous, wearables, now)
                : new MetricRun(metric, previous, wearables, trailingChunks(metric, previous, now));
    }

    /**
     * High-volume samples: a forward pass from the checkpoint (only the current, partial chunk is read again) plus a
     * bounded reconciliation pass that reads each chunk once more after it has settled ({@link #SAMPLE_SETTLE}),
     * picking up late device uploads and corrections. Chunks read long after they ended (backfill) count as settled,
     * so history is read once.
     */
    private MetricRun planSamples(Metric metric, MetricSyncState previous, boolean wearables, Instant now) {
        Duration size = chunkSize(metric);
        Instant earliest = GoogleHealthDataPointMapper.floor(
                now.minus(Duration.ofDays(properties.sampleBackfillDays())), size);
        Instant synced = previous == null ? null : previous.syncedThrough();
        if (synced != null && synced.isBefore(earliest)) {
            synced = null;
        }
        Instant reconciled;
        if (synced == null) {
            reconciled = earliest;
        } else if (previous.reconciledThrough() != null) {
            reconciled = latest(earliest, earliestOf(previous.reconciledThrough(), synced));
        } else {
            // Checkpoint written before reconciliation existed: read the last settle window once more.
            reconciled = latest(earliest, GoogleHealthDataPointMapper.floor(synced.minus(SAMPLE_SETTLE), size));
        }
        List<Chunk> chunks = new ArrayList<>();
        if (synced != null) {
            Instant reconcileEnd = GoogleHealthDataPointMapper.floor(earliestOf(synced, now.minus(SAMPLE_SETTLE)), size);
            for (Instant from = reconciled; from.isBefore(reconcileEnd); from = from.plus(size)) {
                chunks.add(new Chunk(new Window(from, from.plus(size)), true));
            }
        }
        Instant forwardStart = synced == null ? earliest : GoogleHealthDataPointMapper.floor(synced, size);
        for (Instant from = forwardStart; from.isBefore(now); from = from.plus(size)) {
            Instant to = from.plus(size);
            chunks.add(new Chunk(new Window(from, to.isAfter(now) ? now : to), false));
        }
        MetricRun run = new MetricRun(metric, previous, wearables, chunks);
        run.syncedThrough = synced;
        run.reconciledThrough = reconciled;
        return run;
    }

    /** Cheap kinds (daily values, sessions): read a short trailing window again every sync; usually one call. */
    private List<Chunk> trailingChunks(Metric metric, MetricSyncState previous, Instant now) {
        Instant earliest = now.minus(Duration.ofDays(properties.backfillDays()));
        Instant start = earliest;
        if (previous != null && previous.syncedThrough() != null) {
            Instant resumed = previous.syncedThrough().minus(DAILY_LOOKBACK);
            start = resumed.isAfter(earliest) ? resumed : earliest;
        }
        List<Chunk> chunks = new ArrayList<>();
        for (Window window : chunks(metric, start, now)) {
            chunks.add(new Chunk(window, false));
        }
        return chunks;
    }

    private boolean hasTimeFor(RunContext context, MetricRun run) {
        if (context.calls.exhausted()) {
            context.budgetExhausted = true;
            return false;
        }
        Duration remaining = Duration.between(clock.instant(), context.deadline);
        // A sample chunk is the most expensive unit of work: do not start one that cannot finish near the deadline.
        Duration required = run.metric.isSampleKind() ? MIN_REMAINING_FOR_SAMPLE_CHUNK : Duration.ZERO;
        return remaining.compareTo(required) > 0;
    }

    /** Processes one chunk and checkpoints it. Returns {@code true} when the metric is finished for this run. */
    private boolean step(RunContext context, MetricRun run) {
        if (run.chunks.isEmpty()) {
            finish(context, run);
            return true;
        }
        Chunk chunk = run.chunks.peekFirst();
        renewLease(context);
        Instant fetchedAt = clock.instant();
        context.calls.limitUntil(fetchedAt.plus(CHUNK_TIME_LIMIT));
        try {
            long stored;
            try {
                stored = syncChunk(context, run.metric, chunk.window(), Boolean.TRUE.equals(run.wearables));
            } catch (GoogleHealthApiException exception) {
                if (Boolean.TRUE.equals(run.wearables) && exception.isInvalidArgument() && !exception.isInvalidFilter()) {
                    // The method rejected the source family: fall back to all sources with per-point origin tags.
                    // A rejected filter is our bug and would fail the same way, so it never triggers this.
                    run.wearables = false;
                    stored = syncChunk(context, run.metric, chunk.window(), false);
                } else {
                    throw exception;
                }
            }
            run.chunks.removeFirst();
            run.records += stored;
            context.records += stored;
            advanceCheckpoints(run, chunk, fetchedAt);
            if (run.chunks.isEmpty()) {
                finish(context, run);
                return true;
            }
            saveState(context, run, availability(run, false), null, clock.instant(), true);
            return false;
        } catch (LeaseLostException exception) {
            throw exception;
        } catch (GoogleHealthApiException exception) {
            return handleFailure(context, run, exception);
        } catch (RuntimeException exception) {
            context.failed.add(run.metric.key());
            LOGGER.warn("Google Health sync of {} failed for uid={}: {}", run.metric.key(), context.uid,
                    exception.getClass().getSimpleName());
            saveState(context, run, AVAILABILITY_ERROR, exception.getClass().getSimpleName(), clock.instant(),
                    false);
            return true;
        }
    }

    /**
     * Forward chunks move {@code syncedThrough}; {@code reconciledThrough} moves only over contiguous chunks that
     * were read after settling (reconciliation chunks, or backfill chunks that were already old when read).
     */
    static void advanceCheckpoints(MetricRun run, Chunk chunk, Instant fetchedAt) {
        Window window = chunk.window();
        if (!chunk.reconcile() && (run.syncedThrough == null || window.end().isAfter(run.syncedThrough))) {
            run.syncedThrough = window.end();
        }
        if (!run.metric.isSampleKind() || run.reconciledThrough == null) {
            return;
        }
        boolean settled = chunk.reconcile() || !fetchedAt.isBefore(window.end().plus(SAMPLE_SETTLE));
        if (settled && !run.reconciledThrough.isBefore(window.start())
                && window.end().isAfter(run.reconciledThrough)) {
            run.reconciledThrough = window.end();
        }
    }

    private void finish(RunContext context, MetricRun run) {
        context.synced.add(run.metric.key());
        saveState(context, run, availability(run, true), null, clock.instant(), true);
    }

    /** Returns {@code true} when the metric stops for this run; the call budget stops the whole run instead. */
    private boolean handleFailure(RunContext context, MetricRun run, GoogleHealthApiException exception) {
        Instant now = clock.instant();
        if (GoogleHealthApiClient.CALL_BUDGET_EXHAUSTED.equals(exception.reason())
                || GoogleHealthApiClient.TIME_BUDGET_EXHAUSTED.equals(exception.reason())) {
            // Not a failure: this run is out of calls or time. The metric is reported as pending.
            context.budgetExhausted = true;
            saveState(context, run, availability(run, false), null, now, false);
            return false;
        }
        String availability;
        if (exception.isPermissionDenied()) {
            availability = AVAILABILITY_NOT_GRANTED;
        } else if (exception.isInvalidArgument() && !exception.isInvalidFilter()) {
            availability = AVAILABILITY_UNSUPPORTED;
        } else {
            // Includes INVALID_DATA_POINT_FILTER: a request bug, reported as a failure and retried on the next sync.
            availability = AVAILABILITY_ERROR;
            context.failed.add(run.metric.key());
        }
        saveState(context, run, availability, exception.reason(), now, false);
        return true;
    }

    private long syncChunk(RunContext context, Metric metric, Window chunk, boolean wearables) {
        String family = wearables ? GoogleHealthMetricCatalog.FAMILY_WEARABLES : null;
        Instant syncedAt = clock.instant();
        LocalDate today = LocalDate.ofInstant(syncedAt, ZoneOffset.UTC);
        switch (metric.kind()) {
            case SAMPLE, INTERVAL_SAMPLE -> {
                String timeField = metric.kind() == Kind.SAMPLE ? "sample_time.physical_time" : "interval.start_time";
                List<JsonNode> points = apiClient.listDataPoints(context.accessToken, metric.dataType(),
                        timeFilter(metric.filterField() + "." + timeField, chunk), family, false, SAMPLE_PAGE_SIZE,
                        context.calls);
                List<SamplePoint> samples = GoogleHealthDataPointMapper.samples(metric, points, wearables);
                List<HealthSampleBucketDocument> buckets =
                        GoogleHealthDataPointMapper.buckets(context.uid, metric, samples, syncedAt);
                ensureWritable(context);
                sampleRepository.replaceBuckets(context.uid, SOURCE, metric.dataType(), chunk.start(), chunk.end(),
                        buckets);
                trackLatestHeartRate(context, metric, samples);
                return buckets.size();
            }
            case DAILY_RECORD -> {
                List<JsonNode> points = apiClient.listDataPoints(context.accessToken, metric.dataType(),
                        dateFilter(metric.filterField() + ".date", chunk), family, false, SAMPLE_PAGE_SIZE, context.calls);
                return upsertDaily(context, metric,
                        GoogleHealthDataPointMapper.dailyRecords(context.uid, metric, points, wearables, today, syncedAt));
            }
            case DAILY_ROLLUP -> {
                List<JsonNode> points = apiClient.dailyRollUp(context.accessToken, metric.dataType(),
                        startDate(chunk), endDateExclusive(chunk), family, metric.maxRangeDays(), context.calls);
                return upsertDaily(context, metric,
                        GoogleHealthDataPointMapper.dailyRollups(context.uid, metric, points, wearables, today, syncedAt));
            }
            case DAILY_LATEST_SAMPLE -> {
                List<JsonNode> points = apiClient.listDataPoints(context.accessToken, metric.dataType(),
                        timeFilter(metric.filterField() + ".sample_time.physical_time", chunk), null, false,
                        SAMPLE_PAGE_SIZE, context.calls);
                return upsertDaily(context, metric,
                        GoogleHealthDataPointMapper.dailyLatest(context.uid, metric, points, today, syncedAt));
            }
            case SLEEP_SESSION -> {
                // Sleep supports neither source-family filtering nor start-time filters; reconcile merges sources.
                List<JsonNode> points = apiClient.listDataPoints(context.accessToken, metric.dataType(),
                        timeFilter("sleep.interval.end_time", chunk), null, true, SESSION_PAGE_SIZE, context.calls);
                List<HealthSessionDocument> sessions =
                        GoogleHealthDataPointMapper.sleepSessions(context.uid, points, syncedAt);
                ensureWritable(context);
                sessionRepository.replaceSessions(context.uid, SOURCE, HealthSessionDocument.TYPE_SLEEP, chunk.start(),
                        chunk.end(), sessions);
                return sessions.size();
            }
            case EXERCISE_SESSION -> {
                // Exercise accepts only civil (local) start-time filters; widen by local days, then keep the sessions
                // whose physical start lies in this window so replacement stays exact.
                List<JsonNode> points = apiClient.listDataPoints(context.accessToken, metric.dataType(),
                        civilTimeFilter(metric.filterField() + ".interval.civil_start_time", chunk), null, false,
                        SESSION_PAGE_SIZE, context.calls);
                List<HealthSessionDocument> sessions =
                        GoogleHealthDataPointMapper.exerciseSessions(context.uid, points, syncedAt).stream()
                                .filter(session -> session.startTime() != null
                                        && !session.startTime().isBefore(chunk.start())
                                        && session.startTime().isBefore(chunk.end()))
                                .toList();
                ensureWritable(context);
                sessionRepository.replaceSessions(context.uid, SOURCE, HealthSessionDocument.TYPE_EXERCISE,
                        chunk.start(), chunk.end(), sessions);
                return sessions.size();
            }
            default -> throw new IllegalStateException("Unhandled metric kind " + metric.kind());
        }
    }

    private long upsertDaily(RunContext context, Metric metric, List<DailyMetricDocument> documents) {
        if (!documents.isEmpty()) {
            ensureWritable(context);
            dailyRepository.upsertAll(documents);
        }
        if ("spo2".equals(metric.key())) {
            documents.stream()
                    .filter(document -> GoogleHealthJson.ORIGIN_WEARABLE.equals(document.origin()))
                    .max(java.util.Comparator.comparing(DailyMetricDocument::date))
                    .ifPresent(latest -> {
                        if (context.latestSpo2 == null || latest.date().isAfter(context.latestSpo2.date())) {
                            context.latestSpo2 = latest;
                        }
                    });
        }
        return documents.size();
    }

    private void trackLatestHeartRate(RunContext context, Metric metric, List<SamplePoint> samples) {
        if (!"heart-rate".equals(metric.dataType())) {
            return;
        }
        for (SamplePoint sample : samples) {
            if (GoogleHealthJson.ORIGIN_WEARABLE.equals(sample.origin())
                    && (context.latestHeartRate == null || sample.time().isAfter(context.latestHeartRate.time()))) {
                context.latestHeartRate = sample;
            }
        }
    }

    private static List<Window> chunks(Metric metric, Instant start, Instant end) {
        if (metric.isSessionKind()) {
            // One window: session replacement must see every session in the range.
            return List.of(new Window(start, end));
        }
        Duration size = switch (metric.kind()) {
            case SAMPLE, INTERVAL_SAMPLE -> DAY_CHUNK;
            case DAILY_ROLLUP -> Duration.ofDays(metric.maxRangeDays());
            default -> Duration.ofDays(DAILY_CHUNK_DAYS);
        };
        List<Window> windows = new ArrayList<>();
        for (Instant chunkStart = start; chunkStart.isBefore(end); chunkStart = chunkStart.plus(size)) {
            Instant chunkEnd = chunkStart.plus(size);
            windows.add(new Window(chunkStart, chunkEnd.isAfter(end) ? end : chunkEnd));
        }
        return windows;
    }

    static String timeFilter(String field, Window window) {
        return field + " >= \"" + window.start() + "\" AND " + field + " < \"" + window.end() + "\"";
    }

    static String dateFilter(String field, Window window) {
        return field + " >= \"" + startDate(window) + "\" AND " + field + " < \"" + endDateExclusive(window) + "\"";
    }

    /** Local date-times without offset, covering every local day that can overlap the window. */
    static String civilTimeFilter(String field, Window window) {
        return field + " >= \"" + startDate(window) + "T00:00:00\" AND " + field + " < \""
                + endDateExclusive(window) + "T00:00:00\"";
    }

    /** Civil dates are the user's local days; widen by a day on each side so no local day is missed. */
    private static LocalDate startDate(Window window) {
        return LocalDate.ofInstant(window.start(), ZoneOffset.UTC).minusDays(1);
    }

    private static LocalDate endDateExclusive(Window window) {
        return LocalDate.ofInstant(window.end(), ZoneOffset.UTC).plusDays(2);
    }

    private List<PairedWearable> pairedWearables(String accessToken, CallCounter calls) {
        try {
            calls.increment();
            return apiClient.pairedDevices(accessToken).stream()
                    .map(device -> new PairedWearable(device.displayName(), device.deviceType(), device.batteryLevel(),
                            device.lastSyncTime()))
                    .toList();
        } catch (GoogleHealthApiException exception) {
            // Optional metadata: keep the previous list if the endpoint is unavailable.
            LOGGER.info("Google Health paired devices unavailable: status={} reason={}", exception.httpStatus(),
                    exception.reason());
            return null;
        } catch (RuntimeException exception) {
            // GH-6: an unreadable response never fails the sync; keep the previous list.
            LOGGER.info("Google Health paired devices unreadable: {}", exception.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Extends this sync's lease, or stops the sync when another owner holds it (GH-3). Called before the first write
     * and before every chunk.
     */
    private void renewLease(RunContext context) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(LEASE_DURATION);
        if (context.leaseLost
                || !connectionRepository.renewLease(context.uid, PROVIDER, context.leaseOwner, expiresAt)) {
            context.leaseLost = true;
            throw new LeaseLostException();
        }
        context.leaseExpiresAt = expiresAt;
    }

    /** No write starts unless the lease is held with at least {@link #LEASE_WRITE_MARGIN} left (GH-3). */
    private void ensureWritable(RunContext context) {
        if (context.leaseLost || context.leaseExpiresAt == null
                || !clock.instant().plus(LEASE_WRITE_MARGIN).isBefore(context.leaseExpiresAt)) {
            context.leaseLost = true;
            throw new LeaseLostException();
        }
    }

    /**
     * Availability after this run's work: data seen now or before means {@code HAS_DATA}; {@code NO_DATA} only once
     * the whole planned window was read without data; otherwise the previous real answer, or {@code UNKNOWN}.
     */
    static String availability(MetricRun run, boolean complete) {
        String previous = run.previous == null ? null : run.previous.availability();
        if (run.records > 0 || AVAILABILITY_HAS_DATA.equals(previous)) {
            return AVAILABILITY_HAS_DATA;
        }
        if (complete || AVAILABILITY_NO_DATA.equals(previous)) {
            return AVAILABILITY_NO_DATA;
        }
        return AVAILABILITY_UNKNOWN;
    }

    private void saveState(RunContext context, MetricRun run, String availability, String error, Instant now,
            boolean success) {
        ensureWritable(context);
        String uid = context.uid;
        MetricSyncState previous = run.previous;
        String family = run.wearables == null
                ? (previous == null ? null : previous.sourceFamily())
                : (run.wearables ? GoogleHealthMetricCatalog.FAMILY_WEARABLES
                        : (run.metric.wearablesOnly() ? FAMILY_ALL : null));
        connectionRepository.updateMetricState(uid, PROVIDER, run.metric.key(), new MetricSyncState(
                availability,
                family,
                run.syncedThrough,
                now,
                success ? now : (previous == null ? null : previous.lastSuccessAt()),
                error,
                run.records,
                run.reconciledThrough), now);
    }

    /** Hourly-bucket (high-volume) samples use 6-hour chunks; everything else whole UTC days. */
    static Duration chunkSize(Metric metric) {
        return metric.bucketSize() == GoogleHealthMetricCatalog.BucketSize.HOUR ? HIGH_VOLUME_CHUNK : DAY_CHUNK;
    }

    private static Instant latest(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }

    private static Instant earliestOf(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    record Window(Instant start, Instant end) {
    }

    /** A unit of work; {@code reconcile} chunks re-read settled data and never move {@code syncedThrough}. */
    record Chunk(Window window, boolean reconcile) {
    }

    /** One metric's plan and progress within a run. */
    static final class MetricRun {
        private final Metric metric;
        private final MetricSyncState previous;
        /** {@code null}: not decided (metric not requested); keeps the stored source family. */
        private Boolean wearables;
        private final Deque<Chunk> chunks;
        private Instant syncedThrough;
        private Instant reconciledThrough;
        private long records;

        MetricRun(Metric metric, MetricSyncState previous, Boolean wearables, List<Chunk> chunks) {
            this.metric = metric;
            this.previous = previous;
            this.wearables = wearables;
            this.chunks = new ArrayDeque<>(chunks);
            this.syncedThrough = previous == null ? null : previous.syncedThrough();
            this.reconciledThrough = previous == null ? null : previous.reconciledThrough();
        }
    }

    /** This sync no longer holds its lease (GH-3); nothing more may be written. */
    static final class LeaseLostException extends RuntimeException {
        LeaseLostException() {
            super("Google Health sync lease is no longer held.", null, false, false);
        }
    }

    private static final class RunContext {
        private final String uid;
        private final String accessToken;
        private final CallCounter calls;
        private final Instant deadline;
        private final String leaseOwner;
        private Instant leaseExpiresAt;
        private boolean leaseLost;
        private final List<String> synced = new ArrayList<>();
        private final List<String> pending = new ArrayList<>();
        private final List<String> failed = new ArrayList<>();
        private long records;
        private boolean budgetExhausted;
        private SamplePoint latestHeartRate;
        private DailyMetricDocument latestSpo2;

        private RunContext(String uid, String accessToken, CallCounter calls, Instant deadline, String leaseOwner) {
            this.uid = uid;
            this.accessToken = accessToken;
            this.calls = calls;
            this.deadline = deadline;
            this.leaseOwner = leaseOwner;
        }
    }
}
