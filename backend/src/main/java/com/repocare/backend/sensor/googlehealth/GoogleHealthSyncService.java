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
import java.util.ArrayList;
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
 */
public class GoogleHealthSyncService {

    private static final Logger LOGGER = LoggerFactory.getLogger(GoogleHealthSyncService.class);
    static final String PROVIDER = GoogleHealthScopes.PROVIDER;
    static final String SOURCE = GoogleHealthDataPointMapper.SOURCE;
    static final Duration LEASE_DURATION = Duration.ofMinutes(2);
    static final int MAX_CALLS_PER_SYNC = 200;
    static final Duration SAMPLE_LOOKBACK = Duration.ofDays(1);
    static final Duration DAILY_LOOKBACK = Duration.ofDays(3);
    static final Duration UNSUPPORTED_RETRY_AFTER = Duration.ofDays(7);
    private static final Duration SAMPLE_CHUNK = Duration.ofDays(1);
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
            return runSync(uid, connectionService.accessGrant(uid), start);
        } finally {
            connectionRepository.releaseLease(uid, PROVIDER, leaseOwner);
        }
    }

    private GoogleHealthSyncResponse runSync(String uid, GoogleHealthConnectionService.AccessGrant grant,
            Instant start) {
        ProviderConnectionDocument connection = grant.connection();
        Instant deadline = start.plus(properties.syncTimeBudget());
        CallCounter calls = new CallCounter(MAX_CALLS_PER_SYNC);
        RunContext context = new RunContext(uid, grant.accessToken(), calls, deadline);

        List<PairedWearable> wearables = pairedWearables(grant.accessToken(), calls);
        for (Metric metric : GoogleHealthMetricCatalog.all()) {
            if (outOfBudget(context)) {
                context.pending.add(metric.key());
                continue;
            }
            syncMetric(context, metric, connection);
        }
        if (properties.latestReadingsEnabled()) {
            latestReadingsWriter.write(uid, context.latestHeartRate, context.latestSpo2, clock.instant());
        }
        Instant finished = clock.instant();
        String result = context.pending.isEmpty() && context.failed.isEmpty() ? "SUCCESS" : "PARTIAL";
        connectionRepository.updateSyncSummary(uid, PROVIDER, finished, result, wearables, finished);
        LOGGER.info("Google Health sync uid={} result={} synced={} pending={} failed={} records={} calls={}", uid,
                result, context.synced.size(), context.pending.size(), context.failed.size(), context.records,
                calls.count());
        return new GoogleHealthSyncResponse(result, finished, List.copyOf(context.synced), List.copyOf(context.pending),
                List.copyOf(context.failed), context.records);
    }

    private void syncMetric(RunContext context, Metric metric, ProviderConnectionDocument connection) {
        MetricSyncState previous = connection.metrics().get(metric.key());
        Instant now = clock.instant();
        if (!connection.grantedScopes().contains(metric.scope())) {
            saveState(context.uid, metric, previous, AVAILABILITY_NOT_GRANTED, null, previous == null ? null
                    : previous.syncedThrough(), null, 0L, now, false);
            return;
        }
        if (previous != null && AVAILABILITY_UNSUPPORTED.equals(previous.availability())
                && previous.lastAttemptAt() != null && now.isBefore(previous.lastAttemptAt().plus(UNSUPPORTED_RETRY_AFTER))) {
            return;
        }
        boolean wearables = metric.wearablesOnly()
                && (previous == null || !FAMILY_ALL.equals(previous.sourceFamily()));
        Instant windowStart = windowStart(metric, previous, now);
        Instant syncedThrough = previous == null ? null : previous.syncedThrough();
        long records = 0;
        try {
            for (Window chunk : chunks(metric, windowStart, now)) {
                if (outOfBudget(context)) {
                    context.pending.add(metric.key());
                    context.records += records;
                    saveState(context.uid, metric, previous, availability(previous, records), wearables,
                            syncedThrough, null, records, clock.instant(), records > 0);
                    return;
                }
                try {
                    records += syncChunk(context, metric, chunk, wearables);
                } catch (GoogleHealthApiException exception) {
                    if (wearables && exception.isInvalidArgument()) {
                        // The method rejected the source family: fall back to all sources with per-point origin tags.
                        wearables = false;
                        records += syncChunk(context, metric, chunk, false);
                    } else {
                        throw exception;
                    }
                }
                syncedThrough = chunk.end();
                saveState(context.uid, metric, previous, availability(previous, records), wearables, syncedThrough,
                        null, records, clock.instant(), true);
            }
            context.synced.add(metric.key());
            context.records += records;
        } catch (GoogleHealthApiException exception) {
            context.records += records;
            handleFailure(context, metric, previous, exception, wearables, syncedThrough, records);
        } catch (RuntimeException exception) {
            context.records += records;
            context.failed.add(metric.key());
            LOGGER.warn("Google Health sync of {} failed for uid={}: {}", metric.key(), context.uid,
                    exception.getClass().getSimpleName());
            saveState(context.uid, metric, previous, AVAILABILITY_ERROR, wearables, syncedThrough,
                    exception.getClass().getSimpleName(), records, clock.instant(), false);
        }
    }

    private void handleFailure(RunContext context, Metric metric, MetricSyncState previous,
            GoogleHealthApiException exception, boolean wearables, Instant syncedThrough, long records) {
        Instant now = clock.instant();
        if (GoogleHealthApiClient.CALL_BUDGET_EXHAUSTED.equals(exception.reason())) {
            context.pending.add(metric.key());
            context.budgetExhausted = true;
            saveState(context.uid, metric, previous, availability(previous, records), wearables, syncedThrough, null,
                    records, now, false);
            return;
        }
        String availability;
        if (exception.isPermissionDenied()) {
            availability = AVAILABILITY_NOT_GRANTED;
        } else if (exception.isInvalidArgument()) {
            availability = AVAILABILITY_UNSUPPORTED;
        } else {
            availability = AVAILABILITY_ERROR;
            context.failed.add(metric.key());
        }
        saveState(context.uid, metric, previous, availability, wearables, syncedThrough, exception.reason(), records,
                now, false);
    }

    private long syncChunk(RunContext context, Metric metric, Window chunk, boolean wearables) {
        String family = wearables ? GoogleHealthMetricCatalog.FAMILY_WEARABLES : null;
        Instant syncedAt = clock.instant();
        LocalDate today = LocalDate.ofInstant(syncedAt, ZoneOffset.UTC);
        switch (metric.kind()) {
            case SAMPLE, INTERVAL_SAMPLE -> {
                String timeField = metric.kind() == Kind.SAMPLE ? "sample_time.physical_time" : "interval.start_time";
                List<JsonNode> points = apiClient.listDataPoints(context.accessToken, metric.dataType(),
                        timeFilter(metric.field() + "." + timeField, chunk), family, false, SAMPLE_PAGE_SIZE,
                        context.calls);
                List<SamplePoint> samples = GoogleHealthDataPointMapper.samples(metric, points, wearables);
                List<HealthSampleBucketDocument> buckets =
                        GoogleHealthDataPointMapper.buckets(context.uid, metric, samples, syncedAt);
                sampleRepository.replaceBuckets(context.uid, SOURCE, metric.dataType(), chunk.start(), chunk.end(),
                        buckets);
                trackLatestHeartRate(context, metric, samples);
                return buckets.size();
            }
            case DAILY_RECORD -> {
                List<JsonNode> points = apiClient.listDataPoints(context.accessToken, metric.dataType(),
                        dateFilter(metric.field() + ".date", chunk), family, false, SAMPLE_PAGE_SIZE, context.calls);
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
                        timeFilter(metric.field() + ".sample_time.physical_time", chunk), null, false,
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
                sessionRepository.replaceSessions(context.uid, SOURCE, HealthSessionDocument.TYPE_SLEEP, chunk.start(),
                        chunk.end(), sessions);
                return sessions.size();
            }
            case EXERCISE_SESSION -> {
                List<JsonNode> points = apiClient.listDataPoints(context.accessToken, metric.dataType(),
                        timeFilter("exercise.interval.start_time", chunk), null, false, SESSION_PAGE_SIZE,
                        context.calls);
                List<HealthSessionDocument> sessions =
                        GoogleHealthDataPointMapper.exerciseSessions(context.uid, points, syncedAt);
                sessionRepository.replaceSessions(context.uid, SOURCE, HealthSessionDocument.TYPE_EXERCISE,
                        chunk.start(), chunk.end(), sessions);
                return sessions.size();
            }
            default -> throw new IllegalStateException("Unhandled metric kind " + metric.kind());
        }
    }

    private long upsertDaily(RunContext context, Metric metric, List<DailyMetricDocument> documents) {
        if (!documents.isEmpty()) {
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

    private Instant windowStart(Metric metric, MetricSyncState previous, Instant now) {
        boolean samples = metric.isSampleKind();
        Instant earliest = now.minus(Duration.ofDays(samples ? properties.sampleBackfillDays() : properties.backfillDays()));
        Instant start = earliest;
        if (previous != null && previous.syncedThrough() != null) {
            Instant resumed = previous.syncedThrough().minus(samples ? SAMPLE_LOOKBACK : DAILY_LOOKBACK);
            start = resumed.isAfter(earliest) ? resumed : earliest;
        }
        // Samples are rebuilt per whole UTC day so day buckets are always complete.
        return samples ? GoogleHealthDataPointMapper.floor(start, Duration.ofDays(1)) : start;
    }

    private static List<Window> chunks(Metric metric, Instant start, Instant end) {
        if (metric.isSessionKind()) {
            // One window: session replacement must see every session in the range.
            return List.of(new Window(start, end));
        }
        Duration size = switch (metric.kind()) {
            case SAMPLE, INTERVAL_SAMPLE -> SAMPLE_CHUNK;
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
        }
    }

    private boolean outOfBudget(RunContext context) {
        return context.budgetExhausted || context.calls.exhausted() || !clock.instant().isBefore(context.deadline);
    }

    private static String availability(MetricSyncState previous, long records) {
        if (records > 0) {
            return AVAILABILITY_HAS_DATA;
        }
        if (previous != null && AVAILABILITY_HAS_DATA.equals(previous.availability())) {
            return AVAILABILITY_HAS_DATA;
        }
        return AVAILABILITY_NO_DATA;
    }

    private void saveState(String uid, Metric metric, MetricSyncState previous, String availability, Boolean wearables,
            Instant syncedThrough, String error, long records, Instant now, boolean success) {
        String family = wearables == null
                ? (previous == null ? null : previous.sourceFamily())
                : (wearables ? GoogleHealthMetricCatalog.FAMILY_WEARABLES : (metric.wearablesOnly() ? FAMILY_ALL : null));
        connectionRepository.updateMetricState(uid, PROVIDER, metric.key(), new MetricSyncState(
                availability,
                family,
                syncedThrough,
                now,
                success ? now : (previous == null ? null : previous.lastSuccessAt()),
                error,
                records), now);
    }

    record Window(Instant start, Instant end) {
    }

    private static final class RunContext {
        private final String uid;
        private final String accessToken;
        private final CallCounter calls;
        private final Instant deadline;
        private final List<String> synced = new ArrayList<>();
        private final List<String> pending = new ArrayList<>();
        private final List<String> failed = new ArrayList<>();
        private long records;
        private boolean budgetExhausted;
        private SamplePoint latestHeartRate;
        private DailyMetricDocument latestSpo2;

        private RunContext(String uid, String accessToken, CallCounter calls, Instant deadline) {
            this.uid = uid;
            this.accessToken = accessToken;
            this.calls = calls;
            this.deadline = deadline;
        }
    }
}
