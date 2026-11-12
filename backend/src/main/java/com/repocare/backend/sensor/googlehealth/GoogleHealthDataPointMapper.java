package com.repocare.backend.sensor.googlehealth;

import static com.repocare.backend.sensor.googlehealth.GoogleHealthJson.durationSeconds;
import static com.repocare.backend.sensor.googlehealth.GoogleHealthJson.instant;
import static com.repocare.backend.sensor.googlehealth.GoogleHealthJson.number;
import static com.repocare.backend.sensor.googlehealth.GoogleHealthJson.text;
import static com.repocare.backend.sensor.googlehealth.GoogleHealthJson.utcOffset;

import com.fasterxml.jackson.databind.JsonNode;
import com.repocare.backend.firebase.document.DailyMetricDocument;
import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.HealthSessionDocument;
import com.repocare.backend.sensor.googlehealth.GoogleHealthMetricCatalog.Metric;
import com.repocare.backend.sensor.googlehealth.GoogleHealthMetricCatalog.MetricValue;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Maps Google Health data points to RepoCare documents. Values are taken as reported (unit conversion only); points
 * without a value are skipped, never stored as zero.
 */
final class GoogleHealthDataPointMapper {

    static final String SOURCE = GoogleHealthScopes.PROVIDER;
    /** Daily values older than this are considered final (late device uploads settle within the lookback window). */
    static final int FINAL_AFTER_DAYS = 3;
    private static final int MAX_PROVENANCE_ENTRIES = 10;
    private static final int MAX_SLEEP_STAGES = 600;
    private static final DateTimeFormatter BUCKET_ID = DateTimeFormatter.ofPattern("yyyyMMddHH").withZone(ZoneOffset.UTC);

    private GoogleHealthDataPointMapper() {
    }

    /** One measured value at a point in time (or over an interval for interval types). */
    record SamplePoint(Instant time, double value, Long durationSeconds, String origin, DataProvenance provenance,
            String utcOffset) {
    }

    static List<SamplePoint> samples(Metric metric, List<JsonNode> dataPoints, boolean wearablesOnly) {
        List<SamplePoint> points = new ArrayList<>();
        for (JsonNode dataPoint : dataPoints) {
            JsonNode payload = dataPoint.path(metric.field());
            if (payload.isMissingNode()) {
                continue;
            }
            Instant time;
            Long duration = null;
            String offset;
            if (metric.kind() == GoogleHealthMetricCatalog.Kind.INTERVAL_SAMPLE) {
                JsonNode interval = payload.path("interval");
                time = instant(interval.path("startTime"));
                Instant end = instant(interval.path("endTime"));
                duration = time == null || end == null ? null : Math.max(0, Duration.between(time, end).getSeconds());
                offset = utcOffset(interval.path("startUtcOffset"));
            } else {
                JsonNode sampleTime = payload.path("sampleTime");
                time = instant(sampleTime.path("physicalTime"));
                offset = utcOffset(sampleTime.path("utcOffset"));
            }
            MetricValue value = metric.extractor().extract(payload);
            if (time == null || value.value() == null || !Double.isFinite(value.value())) {
                continue;
            }
            points.add(new SamplePoint(time, value.value(), duration,
                    GoogleHealthJson.origin(dataPoint, wearablesOnly), GoogleHealthJson.provenance(dataPoint), offset));
        }
        return dedupe(points);
    }

    /**
     * Groups samples into bucket documents covering {@code [windowStart, windowEnd)}. Buckets without samples are not
     * produced (the repository then removes stale ones).
     */
    static List<HealthSampleBucketDocument> buckets(String uid, Metric metric, List<SamplePoint> points,
            Instant syncedAt) {
        Duration size = metric.bucketSize().duration();
        TreeMap<Instant, List<SamplePoint>> grouped = new TreeMap<>();
        for (SamplePoint point : points) {
            Instant bucketStart = floor(point.time(), size);
            grouped.computeIfAbsent(bucketStart, ignored -> new ArrayList<>()).add(point);
        }
        List<HealthSampleBucketDocument> buckets = new ArrayList<>();
        grouped.forEach((bucketStart, bucketPoints) -> {
            int parts = (bucketPoints.size() + HealthSampleBucketDocument.MAX_POINTS - 1)
                    / HealthSampleBucketDocument.MAX_POINTS;
            for (int part = 1; part <= parts; part++) {
                List<SamplePoint> slice = bucketPoints.subList((part - 1) * HealthSampleBucketDocument.MAX_POINTS,
                        Math.min(part * HealthSampleBucketDocument.MAX_POINTS, bucketPoints.size()));
                buckets.add(bucket(uid, metric, bucketStart, bucketStart.plus(size), part, slice, syncedAt));
            }
        });
        return buckets;
    }

    static String bucketDocumentId(String uid, String dataType, Instant bucketStart, int part) {
        return uid + "_" + SOURCE + "_" + dataType + "_" + BUCKET_ID.format(bucketStart) + (part > 1 ? "_p" + part : "");
    }

    static Instant floor(Instant time, Duration size) {
        long seconds = size.getSeconds();
        return Instant.ofEpochSecond(Math.floorDiv(time.getEpochSecond(), seconds) * seconds);
    }

    private static HealthSampleBucketDocument bucket(String uid, Metric metric, Instant bucketStart, Instant bucketEnd,
            int part, List<SamplePoint> points, Instant syncedAt) {
        List<Long> offsets = new ArrayList<>(points.size());
        List<Double> values = new ArrayList<>(points.size());
        List<Long> durations = metric.kind() == GoogleHealthMetricCatalog.Kind.INTERVAL_SAMPLE
                ? new ArrayList<>(points.size()) : null;
        List<String> origins = new ArrayList<>(points.size());
        LinkedHashSet<DataProvenance> provenance = new LinkedHashSet<>();
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        double sum = 0;
        for (SamplePoint point : points) {
            offsets.add(point.time().getEpochSecond() - bucketStart.getEpochSecond());
            values.add(point.value());
            if (durations != null) {
                durations.add(point.durationSeconds() == null ? 0L : point.durationSeconds());
            }
            origins.add(point.origin());
            if (point.provenance() != null && provenance.size() < MAX_PROVENANCE_ENTRIES) {
                provenance.add(point.provenance());
            }
            min = Math.min(min, point.value());
            max = Math.max(max, point.value());
            sum += point.value();
        }
        boolean uniformOrigin = origins.stream().distinct().count() == 1;
        return new HealthSampleBucketDocument(
                bucketDocumentId(uid, metric.dataType(), bucketStart, part),
                uid,
                SOURCE,
                metric.dataType(),
                metric.unit(),
                uniformOrigin ? origins.get(0) : HealthSampleBucketDocument.ORIGIN_MIXED,
                bucketStart,
                bucketEnd,
                metric.bucketSize().code(),
                points.get(0).utcOffset(),
                part,
                offsets,
                values,
                durations,
                uniformOrigin ? null : origins,
                points.size(),
                min,
                max,
                sum / points.size(),
                metric.additive() ? sum : null,
                List.copyOf(provenance),
                syncedAt,
                HealthSampleBucketDocument.SCHEMA_VERSION);
    }

    /**
     * Raw {@code list} results can overlap (several devices or sync batches). Keep one point per timestamp and
     * duration, preferring wearable measurements.
     */
    private static List<SamplePoint> dedupe(List<SamplePoint> points) {
        Map<String, SamplePoint> unique = new LinkedHashMap<>();
        points.stream()
                .sorted(Comparator.comparing(SamplePoint::time)
                        .thenComparing(point -> GoogleHealthJson.ORIGIN_WEARABLE.equals(point.origin()) ? 0 : 1))
                .forEach(point -> unique.putIfAbsent(point.time().getEpochSecond() + ":" + point.durationSeconds(),
                        point));
        return new ArrayList<>(unique.values());
    }

    static List<DailyMetricDocument> dailyRecords(String uid, Metric metric, List<JsonNode> dataPoints,
            boolean wearablesOnly, LocalDate today, Instant syncedAt) {
        Map<LocalDate, DailyMetricDocument> byDate = new TreeMap<>();
        for (JsonNode dataPoint : dataPoints) {
            JsonNode payload = dataPoint.path(metric.field());
            LocalDate date = GoogleHealthJson.date(payload.path("date"));
            MetricValue value = payload.isMissingNode() ? null : metric.extractor().extract(payload);
            if (date == null || value == null || value.value() == null) {
                continue;
            }
            byDate.put(date, daily(uid, metric, date, null, GoogleHealthJson.origin(dataPoint, wearablesOnly), value,
                    today, syncedAt));
        }
        return new ArrayList<>(byDate.values());
    }

    static List<DailyMetricDocument> dailyRollups(String uid, Metric metric, List<JsonNode> rollupPoints,
            boolean wearablesOnly, LocalDate today, Instant syncedAt) {
        List<DailyMetricDocument> documents = new ArrayList<>();
        for (JsonNode rollup : rollupPoints) {
            LocalDate date = GoogleHealthJson.date(rollup.path("civilStartTime").path("date"));
            JsonNode payload = rollup.path(metric.field());
            if (date == null || payload.isMissingNode() || payload.isNull()) {
                // Unset rollup value = no data for the day (not zero).
                continue;
            }
            MetricValue value = metric.extractor().extract(payload);
            if (value.value() == null) {
                continue;
            }
            documents.add(daily(uid, metric, date, null,
                    wearablesOnly ? GoogleHealthJson.ORIGIN_WEARABLE : GoogleHealthJson.ORIGIN_OTHER, value, today,
                    syncedAt));
        }
        return documents;
    }

    /** Latest sample of each civil day (body measurements are typically one per day or less). */
    static List<DailyMetricDocument> dailyLatest(String uid, Metric metric, List<JsonNode> dataPoints, LocalDate today,
            Instant syncedAt) {
        Map<LocalDate, JsonNode> latestByDate = new TreeMap<>();
        Map<LocalDate, Instant> latestTime = new LinkedHashMap<>();
        for (JsonNode dataPoint : dataPoints) {
            JsonNode sampleTime = dataPoint.path(metric.field()).path("sampleTime");
            Instant time = instant(sampleTime.path("physicalTime"));
            LocalDate date = GoogleHealthJson.date(sampleTime.path("civilTime").path("date"));
            if (time == null || date == null) {
                continue;
            }
            Instant current = latestTime.get(date);
            if (current == null || time.isAfter(current)) {
                latestTime.put(date, time);
                latestByDate.put(date, dataPoint);
            }
        }
        List<DailyMetricDocument> documents = new ArrayList<>();
        latestByDate.forEach((date, dataPoint) -> {
            JsonNode payload = dataPoint.path(metric.field());
            MetricValue value = metric.extractor().extract(payload);
            if (value.value() != null) {
                documents.add(daily(uid, metric, date, utcOffset(payload.path("sampleTime").path("utcOffset")),
                        GoogleHealthJson.origin(dataPoint, false), value, today, syncedAt));
            }
        });
        return documents;
    }

    private static DailyMetricDocument daily(String uid, Metric metric, LocalDate date, String offset, String origin,
            MetricValue value, LocalDate today, Instant syncedAt) {
        return new DailyMetricDocument(
                uid + "_" + SOURCE + "_" + metric.key() + "_" + date,
                uid,
                SOURCE,
                metric.key(),
                date,
                offset,
                origin,
                value.value(),
                metric.unit(),
                value.values(),
                value.labels(),
                date.isBefore(today.minusDays(FINAL_AFTER_DAYS)),
                syncedAt,
                DailyMetricDocument.SCHEMA_VERSION);
    }

    static List<HealthSessionDocument> sleepSessions(String uid, List<JsonNode> dataPoints, Instant syncedAt) {
        List<HealthSessionDocument> sessions = new ArrayList<>();
        for (JsonNode dataPoint : dataPoints) {
            JsonNode sleep = dataPoint.path("sleep");
            JsonNode interval = sleep.path("interval");
            Instant start = instant(interval.path("startTime"));
            Instant end = instant(interval.path("endTime"));
            if (sleep.isMissingNode() || start == null || end == null) {
                continue;
            }
            JsonNode summaryNode = sleep.path("summary");
            Map<String, Double> summary = new LinkedHashMap<>();
            putIfPresent(summary, "minutesAsleep", number(summaryNode.path("minutesAsleep")));
            putIfPresent(summary, "minutesAwake", number(summaryNode.path("minutesAwake")));
            putIfPresent(summary, "minutesInSleepPeriod", number(summaryNode.path("minutesInSleepPeriod")));
            putIfPresent(summary, "minutesToFallAsleep", number(summaryNode.path("minutesToFallAsleep")));
            putIfPresent(summary, "minutesAfterWakeUp", number(summaryNode.path("minutesAfterWakeUp")));
            for (JsonNode stage : summaryNode.path("stagesSummary")) {
                String type = text(stage.path("type"));
                if (type != null) {
                    putIfPresent(summary, "stage_" + type.toLowerCase(Locale.ROOT) + "_minutes",
                            number(stage.path("minutes")));
                }
            }
            List<HealthSessionDocument.Stage> stages = new ArrayList<>();
            for (JsonNode stage : sleep.path("stages")) {
                Instant stageStart = instant(stage.path("startTime"));
                Instant stageEnd = instant(stage.path("endTime"));
                String type = text(stage.path("type"));
                if (stageStart == null || stageEnd == null || type == null || stages.size() >= MAX_SLEEP_STAGES) {
                    continue;
                }
                stages.add(new HealthSessionDocument.Stage(type, Duration.between(start, stageStart).getSeconds(),
                        Duration.between(stageStart, stageEnd).getSeconds()));
            }
            Map<String, String> labels = new LinkedHashMap<>();
            JsonNode metadata = sleep.path("metadata");
            putIfPresent(labels, "sleepType", text(sleep.path("type")));
            putIfPresent(labels, "mainSleep", metadata.has("mainSleep") ? metadata.path("mainSleep").asText() : null);
            putIfPresent(labels, "nap", metadata.has("nap") ? metadata.path("nap").asText() : null);
            putIfPresent(labels, "manuallyEdited",
                    metadata.has("manuallyEdited") ? metadata.path("manuallyEdited").asText() : null);
            sessions.add(session(uid, HealthSessionDocument.TYPE_SLEEP, dataPoint, start, end,
                    utcOffset(interval.path("startUtcOffset")), instant(sleep.path("updateTime")), summary, labels,
                    stages, syncedAt));
        }
        return sessions;
    }

    static List<HealthSessionDocument> exerciseSessions(String uid, List<JsonNode> dataPoints, Instant syncedAt) {
        List<HealthSessionDocument> sessions = new ArrayList<>();
        for (JsonNode dataPoint : dataPoints) {
            JsonNode exercise = dataPoint.path("exercise");
            JsonNode interval = exercise.path("interval");
            Instant start = instant(interval.path("startTime"));
            Instant end = instant(interval.path("endTime"));
            if (exercise.isMissingNode() || start == null || end == null) {
                continue;
            }
            JsonNode metrics = exercise.path("metricsSummary");
            Map<String, Double> summary = new LinkedHashMap<>();
            putIfPresent(summary, "calories", number(metrics.path("caloriesKcal")));
            Double distanceMm = number(metrics.path("distanceMillimeters"));
            putIfPresent(summary, "distanceMeters", distanceMm == null ? null : distanceMm / 1000.0);
            putIfPresent(summary, "steps", number(metrics.path("steps")));
            putIfPresent(summary, "avgHeartRate", number(metrics.path("averageHeartRateBeatsPerMinute")));
            putIfPresent(summary, "activeZoneMinutes", number(metrics.path("activeZoneMinutes")));
            Double elevationMm = number(metrics.path("elevationGainMillimeters"));
            putIfPresent(summary, "elevationGainMeters", elevationMm == null ? null : elevationMm / 1000.0);
            Long activeSeconds = durationSeconds(exercise.path("activeDuration"));
            putIfPresent(summary, "activeMinutes", activeSeconds == null ? null : activeSeconds / 60.0);
            Map<String, String> labels = new LinkedHashMap<>();
            putIfPresent(labels, "exerciseType", text(exercise.path("exerciseType")));
            sessions.add(session(uid, HealthSessionDocument.TYPE_EXERCISE, dataPoint, start, end,
                    utcOffset(interval.path("startUtcOffset")), instant(exercise.path("updateTime")), summary, labels,
                    List.of(), syncedAt));
        }
        return sessions;
    }

    private static HealthSessionDocument session(String uid, String type, JsonNode dataPoint, Instant start,
            Instant end, String offset, Instant updatedAt, Map<String, Double> summary, Map<String, String> labels,
            List<HealthSessionDocument.Stage> stages, Instant syncedAt) {
        String externalId = GoogleHealthJson.lastSegment(
                Objects.requireNonNullElse(text(dataPoint.path("dataPointName")), Objects.requireNonNullElse(
                        text(dataPoint.path("name")), "")));
        String idPart = externalId == null || externalId.isBlank()
                ? Long.toString(start.getEpochSecond())
                : externalId.replaceAll("[^A-Za-z0-9_-]", "_");
        return new HealthSessionDocument(
                uid + "_" + SOURCE + "_" + type + "_" + idPart,
                uid,
                SOURCE,
                type,
                externalId == null || externalId.isBlank() ? null : externalId,
                GoogleHealthJson.origin(dataPoint, false),
                start,
                end,
                offset,
                Duration.between(start, end).getSeconds() / 60.0,
                updatedAt,
                summary,
                labels,
                stages,
                GoogleHealthJson.provenance(dataPoint),
                syncedAt,
                HealthSessionDocument.SCHEMA_VERSION);
    }

    private static <T> void putIfPresent(Map<String, T> map, String key, T value) {
        if (value != null) {
            map.put(key, value);
        }
    }
}
