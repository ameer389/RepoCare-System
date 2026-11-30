package com.repocare.backend.sensor;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.repository.DailyMetricRepository;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.HealthSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.dto.HealthDataResponses.DailyMetricResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.GetDailyMetricsResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.GetHealthSamplesResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.GetHealthSessionsResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.HealthSampleResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.HealthSampleSummaryResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.HealthSessionResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.SessionStageResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads provider health data for the authenticated user only. Every query is scoped by the caller's Firebase UID and
 * bounded in range, so cost is proportional to the result, not to the user's history.
 */
public class HealthDataReadService {

    // MEDTRONIC has no live integration any more; it stays readable so glucose already stored under it is not lost.
    static final Set<String> SOURCES = Set.of("GOOGLE_HEALTH", "REPOCARE_BAND", "MEDTRONIC");
    static final Set<String> ORIGINS = Set.of("WEARABLE", "PHONE", "MANUAL", "DERIVED", "OTHER");
    static final Set<String> SESSION_TYPES = Set.of("SLEEP", "EXERCISE");
    static final String DEFAULT_SOURCE = "GOOGLE_HEALTH";
    static final int MAX_DAILY_RANGE_DAYS = 366;
    static final Duration MAX_RAW_RANGE = Duration.ofHours(24);
    static final Duration MAX_SUMMARY_RANGE = Duration.ofDays(31);
    static final Duration MAX_SESSION_RANGE = Duration.ofDays(92);
    private static final Pattern METRIC_PATTERN = Pattern.compile("[a-z0-9_]{1,40}");
    private static final Pattern DATA_TYPE_PATTERN = Pattern.compile("[a-z0-9-]{1,60}");

    private final DailyMetricRepository dailyRepository;
    private final HealthSampleRepository sampleRepository;
    private final HealthSessionRepository sessionRepository;
    private final Clock clock;

    public HealthDataReadService(DailyMetricRepository dailyRepository, HealthSampleRepository sampleRepository,
            HealthSessionRepository sessionRepository, Clock clock) {
        this.dailyRepository = dailyRepository;
        this.sampleRepository = sampleRepository;
        this.sessionRepository = sessionRepository;
        this.clock = clock;
    }

    public GetDailyMetricsResponse daily(AuthenticatedFirebasePrincipal principal, String metric, LocalDate from,
            LocalDate to, String source, String origin) {
        if (metric == null || !METRIC_PATTERN.matcher(metric).matches()) {
            throw new InvalidFilterException("metric", "Metric is required and must be a metric key.");
        }
        String resolvedSource = source(source);
        String resolvedOrigin = origin(origin);
        LocalDate end = to != null ? to : LocalDate.ofInstant(clock.instant(), java.time.ZoneOffset.UTC).plusDays(1);
        LocalDate start = from != null ? from : end.minusDays(29);
        if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) >= MAX_DAILY_RANGE_DAYS) {
            throw new InvalidFilterException("from", "Date range must be ordered and at most 366 days.");
        }
        return new GetDailyMetricsResponse(dailyRepository.find(principal.uid(), resolvedSource, metric, start, end)
                .stream()
                .filter(document -> resolvedOrigin == null || resolvedOrigin.equals(document.origin()))
                .map(document -> new DailyMetricResponse(document.metric(), document.date(), document.value(),
                        document.unit(), document.values(), document.labels(), document.source(), document.origin()))
                .toList());
    }

    public GetHealthSamplesResponse samples(AuthenticatedFirebasePrincipal principal, String dataType, Instant from,
            Instant to, String source, String origin, String resolution) {
        if (dataType == null || !DATA_TYPE_PATTERN.matcher(dataType).matches()) {
            throw new InvalidFilterException("dataType", "Data type is required, for example heart-rate.");
        }
        String resolvedSource = source(source);
        String resolvedOrigin = origin(origin);
        String resolvedResolution = resolution == null ? "raw" : resolution.toLowerCase(Locale.ROOT);
        if (!resolvedResolution.equals("raw") && !resolvedResolution.equals("summary")) {
            throw new InvalidFilterException("resolution", "Resolution must be raw or summary.");
        }
        boolean raw = resolvedResolution.equals("raw");
        Duration maxRange = raw ? MAX_RAW_RANGE : MAX_SUMMARY_RANGE;
        Instant end = to != null ? to : clock.instant();
        Instant start = from != null ? from : end.minus(raw ? MAX_RAW_RANGE : Duration.ofDays(7));
        if (!start.isBefore(end) || Duration.between(start, end).compareTo(maxRange) > 0) {
            throw new InvalidFilterException("from", raw
                    ? "Raw samples are limited to a 24-hour range."
                    : "Sample summaries are limited to a 31-day range.");
        }
        List<HealthSampleBucketDocument> buckets =
                sampleRepository.findBuckets(principal.uid(), resolvedSource, dataType, start, end, !raw);
        String unit = buckets.isEmpty() ? null : buckets.get(0).unit();
        if (!raw) {
            List<HealthSampleSummaryResponse> summaries = buckets.stream()
                    .filter(bucket -> resolvedOrigin == null || resolvedOrigin.equals(bucket.origin()))
                    .map(bucket -> new HealthSampleSummaryResponse(bucket.bucketStart(), bucket.bucketEnd(),
                            bucket.pointCount(), bucket.min(), bucket.max(), bucket.avg(), bucket.sum(), bucket.origin()))
                    .toList();
            return new GetHealthSamplesResponse(dataType, unit, resolvedSource, "summary", null, summaries);
        }
        List<HealthSampleResponse> samples = new ArrayList<>();
        for (HealthSampleBucketDocument bucket : buckets) {
            for (int i = 0; i < bucket.offsetsSeconds().size() && i < bucket.values().size(); i++) {
                Instant time = bucket.bucketStart().plusSeconds(bucket.offsetsSeconds().get(i));
                if (time.isBefore(start) || !time.isBefore(end)) {
                    continue;
                }
                String pointOrigin = bucket.origins() != null && i < bucket.origins().size()
                        ? bucket.origins().get(i)
                        : bucket.origin();
                if (resolvedOrigin != null && !resolvedOrigin.equals(pointOrigin)) {
                    continue;
                }
                Long duration = bucket.durationsSeconds() != null && i < bucket.durationsSeconds().size()
                        ? bucket.durationsSeconds().get(i)
                        : null;
                samples.add(new HealthSampleResponse(time, bucket.values().get(i), duration, pointOrigin));
            }
        }
        return new GetHealthSamplesResponse(dataType, unit, resolvedSource, "raw", samples, null);
    }

    public GetHealthSessionsResponse sessions(AuthenticatedFirebasePrincipal principal, String type, Instant from,
            Instant to, String source) {
        String sessionType = type == null ? null : type.toUpperCase(Locale.ROOT);
        if (sessionType == null || !SESSION_TYPES.contains(sessionType)) {
            throw new InvalidFilterException("type", "Session type must be SLEEP or EXERCISE.");
        }
        String resolvedSource = source(source);
        Instant end = to != null ? to : clock.instant();
        Instant start = from != null ? from : end.minus(Duration.ofDays(30));
        if (!start.isBefore(end) || Duration.between(start, end).compareTo(MAX_SESSION_RANGE) > 0) {
            throw new InvalidFilterException("from", "Session range must be ordered and at most 92 days.");
        }
        return new GetHealthSessionsResponse(sessionRepository.find(principal.uid(), resolvedSource, sessionType, start,
                end).stream()
                .map(session -> new HealthSessionResponse(session.sessionType(), session.startTime(), session.endTime(),
                        session.durationMinutes(), session.summary(), session.labels(),
                        session.stages().stream()
                                .map(stage -> new SessionStageResponse(stage.stage(), stage.startOffsetSeconds(),
                                        stage.durationSeconds()))
                                .toList(),
                        session.source(), session.origin()))
                .toList());
    }

    private static String source(String source) {
        String resolved = source == null || source.isBlank() ? DEFAULT_SOURCE : source.toUpperCase(Locale.ROOT);
        if (!SOURCES.contains(resolved)) {
            throw new InvalidFilterException("source", "Source is not supported.");
        }
        return resolved;
    }

    private static String origin(String origin) {
        if (origin == null || origin.isBlank()) {
            return null;
        }
        String resolved = origin.toUpperCase(Locale.ROOT);
        if (!ORIGINS.contains(resolved)) {
            throw new InvalidFilterException("origin", "Origin is not supported.");
        }
        return resolved;
    }
}
