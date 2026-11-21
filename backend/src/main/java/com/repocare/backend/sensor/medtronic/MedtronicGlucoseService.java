package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import com.repocare.backend.firebase.repository.HealthSampleMerge;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.sensor.medtronic.MedtronicConnectionService.FetchResult;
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

    public MedtronicGlucoseService(
            MedtronicConnectionService connectionService,
            ProviderConnectionRepository connectionRepository,
            HealthSampleRepository sampleRepository,
            MedtronicProperties properties,
            Clock clock
    ) {
        this.connectionService = connectionService;
        this.connectionRepository = connectionRepository;
        this.sampleRepository = sampleRepository;
        this.properties = properties;
        this.clock = clock;
    }

    // ==== sync ==================================================================================================

    public MedtronicSyncResponse sync(String uid) {
        Instant now = clock.instant();
        ProviderConnectionDocument connection = connectionRepository.find(uid, PROVIDER).orElse(null);
        MetricSyncState previous = connection == null ? null : connection.metrics().get(MedtronicGlucoseMapper.DATA_TYPE);
        if (previous != null && previous.lastAttemptAt() != null) {
            Duration since = Duration.between(previous.lastAttemptAt(), now);
            if (!since.isNegative() && since.compareTo(properties.manualSyncMinInterval()) < 0) {
                throw new MedtronicThrottledException(properties.manualSyncMinInterval().minus(since));
            }
        }
        boolean connected = connection != null
                && ProviderConnectionDocument.STATUS_CONNECTED.equals(connection.status())
                && connection.encryptedSession() != null;
        if (connected) {
            // Recorded before contacting CareLink, so repeated failures are throttled too.
            writeMetric(uid, previous, now, null, null, null, now);
        }

        FetchResult fetched;
        try {
            fetched = connectionService.fetchLatestReadings(uid, null);   // throws 409 when not connected
        } catch (CareLinkBridgeException exception) {
            recordFailure(uid, previous, now, exception.code(), now);
            throw exception;
        }

        // syncedAt = `now`, captured BEFORE the CareLink fetch: it orders this fetch against any concurrent or
        // late-committing one (CareLink has no per-reading revision), see HealthSampleMerger.
        MedtronicGlucoseMapper.Mapped mapped = MedtronicGlucoseMapper.map(uid, fetched.readings(),
                fetched.deviceFamily(), now, now);
        int added = 0;
        int updated = 0;
        int unchanged = 0;
        int staleSkipped = 0;
        try {
            for (HealthSampleMerge merge : mapped.merges()) {
                HealthSampleMerge.Result result = sampleRepository.mergeSamples(merge);
                added += result.added();
                updated += result.updated();
                unchanged += result.unchanged();
                staleSkipped += result.staleSkipped();
            }
        } catch (RuntimeException exception) {
            // Buckets already merged stay merged; the next sync re-merges the rest idempotently.
            recordFailure(uid, previous, now, "STORAGE_ERROR", now);
            throw exception;
        }

        String result = fetched.upstreamStale() ? "UPSTREAM_STALE"
                : mapped.accepted() == 0 ? "NO_DATA"
                : added + updated > 0 ? "SUCCESS" : "NO_NEW_DATA";
        Instant syncedThrough = latest(previous == null ? null : previous.syncedThrough(), mapped.newest());
        writeMetric(uid, previous, now, now, null, new Counts(mapped.accepted(), syncedThrough), now);
        connectionRepository.updateSyncSummary(uid, PROVIDER, now, result, null, now);
        LOGGER.info("Medtronic sync for uid={}: result={} received={} accepted={} rejected={} added={} updated={}"
                        + " staleSkipped={}",
                uid, result, mapped.received(), mapped.accepted(), mapped.rejected(), added, updated, staleSkipped);
        return new MedtronicSyncResponse(result, mapped.received(), mapped.accepted(), mapped.rejected(), added,
                updated, unchanged, staleSkipped, mapped.newest(), now);
    }

    private record Counts(long accepted, Instant syncedThrough) {
    }

    private void writeMetric(String uid, MetricSyncState previous, Instant attemptAt, Instant successAt,
            String error, Counts counts, Instant now) {
        String availability = counts == null
                ? (previous == null ? "UNKNOWN" : previous.availability())
                : counts.accepted() > 0 ? "HAS_DATA"
                : previous != null && "HAS_DATA".equals(previous.availability()) ? "HAS_DATA" : "NO_DATA";
        if (error != null) {
            availability = previous == null ? "ERROR" : previous.availability();
        }
        connectionRepository.updateMetricState(uid, PROVIDER, MedtronicGlucoseMapper.DATA_TYPE, new MetricSyncState(
                availability,
                "medtronic-carelink",
                counts != null ? counts.syncedThrough() : previous == null ? null : previous.syncedThrough(),
                attemptAt,
                successAt != null ? successAt : previous == null ? null : previous.lastSuccessAt(),
                error,
                // Boxed on purpose: a primitive branch would unbox the null branch and throw.
                counts != null ? Long.valueOf(counts.accepted()) : previous == null ? null : previous.lastPointCount(),
                null), now);
    }

    private void recordFailure(String uid, MetricSyncState previous, Instant attemptAt, String code, Instant now) {
        try {
            writeMetric(uid, previous, attemptAt, null, code, null, now);
            connectionRepository.updateSyncSummary(uid, PROVIDER, null, "FAILED_" + code, null, now);
        } catch (RuntimeException ignored) {
            // Bookkeeping must never mask the original failure.
        }
        LOGGER.info("Medtronic sync failed for uid={}: code={}", uid, code);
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
