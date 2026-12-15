package com.repocare.backend.ai.healthdata;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.DailyMetricDocument;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.HealthSessionDocument;
import com.repocare.backend.firebase.repository.DailyMetricRepository;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.HealthSessionRepository;
import com.repocare.backend.sensor.HealthDataReadService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Synthetic Google Health storage behind the real {@link HealthDataReadService}: the fake repositories apply the same
 * UID, source, type and range filters as the Firestore queries, and record every UID they were asked for.
 */
public final class GoogleHealthTestStore {

    public final List<DailyMetricDocument> daily = new ArrayList<>();
    public final List<HealthSampleBucketDocument> buckets = new ArrayList<>();
    public final List<HealthSessionDocument> sessions = new ArrayList<>();
    public final List<String> queriedUids = new ArrayList<>();
    public final DailyMetricRepository dailyRepository = mock(DailyMetricRepository.class);
    public final HealthSampleRepository sampleRepository = mock(HealthSampleRepository.class);
    public final HealthSessionRepository sessionRepository = mock(HealthSessionRepository.class);

    public GoogleHealthTestStore() {
        when(dailyRepository.find(any(), any(), any(), any(), any())).thenAnswer(call -> {
            String uid = call.getArgument(0), source = call.getArgument(1), metric = call.getArgument(2);
            LocalDate from = call.getArgument(3), to = call.getArgument(4);
            queriedUids.add(uid);
            return daily.stream().filter(d -> d.uid().equals(uid) && d.source().equals(source) && d.metric().equals(metric)
                    && !d.date().isBefore(from) && !d.date().isAfter(to))
                    .sorted(Comparator.comparing(DailyMetricDocument::date)).toList();
        });
        when(sampleRepository.findBuckets(any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenAnswer(call -> {
                    String uid = call.getArgument(0), source = call.getArgument(1), type = call.getArgument(2);
                    Instant from = call.getArgument(3), to = call.getArgument(4);
                    queriedUids.add(uid);
                    // Same as FirestoreHealthSampleRepository: started at most a day before, before the end, and
                    // ending after the start.
                    return buckets.stream().filter(b -> b.uid().equals(uid) && b.source().equals(source)
                            && b.dataType().equals(type) && !b.bucketStart().isBefore(from.minus(Duration.ofDays(1)))
                            && b.bucketStart().isBefore(to) && (b.bucketEnd() == null || b.bucketEnd().isAfter(from)))
                            .sorted(Comparator.comparing(HealthSampleBucketDocument::bucketStart)).toList();
                });
        when(sessionRepository.find(any(), any(), any(), any(), any())).thenAnswer(call -> {
            String uid = call.getArgument(0), source = call.getArgument(1), type = call.getArgument(2);
            Instant from = call.getArgument(3), to = call.getArgument(4);
            queriedUids.add(uid);
            return sessions.stream().filter(s -> s.uid().equals(uid) && s.source().equals(source)
                    && s.sessionType().equals(type) && !s.startTime().isBefore(from) && s.startTime().isBefore(to))
                    .sorted(Comparator.comparing(HealthSessionDocument::startTime).reversed()).toList();
        });
    }

    public HealthDataReadService readService(Clock clock) {
        return new HealthDataReadService(dailyRepository, sampleRepository, sessionRepository, clock);
    }

    public void daily(String uid, String metric, LocalDate date, Double value) {
        daily.add(new DailyMetricDocument(uid + metric + date + daily.size(), uid, "GOOGLE_HEALTH", metric, date,
                "+03:00", "WEARABLE", value, null, Map.of(), Map.of(), true, Instant.EPOCH, 1));
    }

    /** A heart-rate bucket with only summary values. */
    public void heartRateBucket(String uid, Instant start, Instant end, long count, Double min, Double max, Double avg,
            Double sum) {
        buckets.add(new HealthSampleBucketDocument("b" + buckets.size(), uid, "GOOGLE_HEALTH", "heart-rate", "bpm",
                "WEARABLE", start, end, "PT1H", "+03:00", 0, List.of(), List.of(), null, null, count, min, max, avg, sum,
                List.of(), Instant.EPOCH, 1));
    }

    /** A heart-rate bucket with raw points (offsets from start) and matching summary values. */
    public void heartRatePoints(String uid, Instant start, Instant end, List<Long> offsets, List<Double> values) {
        double sum = values.stream().mapToDouble(Double::doubleValue).sum();
        buckets.add(new HealthSampleBucketDocument("b" + buckets.size(), uid, "GOOGLE_HEALTH", "heart-rate", "bpm",
                "WEARABLE", start, end, "PT1H", "+03:00", 0, offsets, values, null, null, values.size(),
                values.stream().min(Double::compare).orElse(null), values.stream().max(Double::compare).orElse(null),
                sum / values.size(), sum, List.of(), Instant.EPOCH, 1));
    }

    public void sleep(String uid, Instant start, Instant end, Map<String, Double> summary, Map<String, String> labels,
            List<HealthSessionDocument.Stage> stages) {
        sessions.add(new HealthSessionDocument("s" + sessions.size(), uid, "GOOGLE_HEALTH", "SLEEP", "ext" + sessions.size(),
                "WEARABLE", start, end, "+03:00", (double) Duration.between(start, end).toMinutes(), Instant.EPOCH,
                summary, labels, stages, null, Instant.EPOCH, 1));
    }

    public void exercise(String uid, Instant start, Instant end) {
        sessions.add(new HealthSessionDocument("s" + sessions.size(), uid, "GOOGLE_HEALTH", "EXERCISE",
                "ext" + sessions.size(), "WEARABLE", start, end, "+03:00",
                (double) Duration.between(start, end).toMinutes(), Instant.EPOCH, Map.of(), Map.of(), List.of(), null,
                Instant.EPOCH, 1));
    }
}
