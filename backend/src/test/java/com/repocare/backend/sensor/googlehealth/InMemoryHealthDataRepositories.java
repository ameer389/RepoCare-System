package com.repocare.backend.sensor.googlehealth;

import com.repocare.backend.firebase.document.DailyMetricDocument;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.HealthSessionDocument;
import com.repocare.backend.firebase.repository.DailyMetricRepository;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.HealthSessionRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** In-memory versions of the health-data repositories with the same replace/delete semantics. */
final class InMemoryHealthDataRepositories {

    private InMemoryHealthDataRepositories() {
    }

    static final class Samples implements HealthSampleRepository {

        final Map<String, HealthSampleBucketDocument> buckets = new TreeMap<>();
        int writes;

        @Override
        public com.repocare.backend.firebase.repository.HealthSampleMerge.Result mergeSamples(
                com.repocare.backend.firebase.repository.HealthSampleMerge merge) {
            // Google Health replaces whole windows; a call here would mean its sync started merging by mistake.
            throw new UnsupportedOperationException("Google Health does not merge samples");
        }

        @Override
        public com.repocare.backend.firebase.repository.HealthSampleMerge.Result mergeSamplesUnderLease(
                com.repocare.backend.firebase.repository.HealthSampleMerge merge,
                com.repocare.backend.firebase.repository.ProviderSyncLease.Guard guard) {
            throw new UnsupportedOperationException("Google Health does not merge samples");
        }

        @Override
        public void replaceBuckets(String uid, String source, String dataType, Instant windowStart, Instant windowEnd,
                List<HealthSampleBucketDocument> newBuckets) {
            buckets.values().removeIf(bucket -> bucket.uid().equals(uid) && bucket.source().equals(source)
                    && bucket.dataType().equals(dataType) && !bucket.bucketStart().isBefore(windowStart)
                    && bucket.bucketStart().isBefore(windowEnd));
            newBuckets.forEach(bucket -> buckets.put(bucket.documentId(), bucket));
            writes += newBuckets.size();
        }

        @Override
        public List<HealthSampleBucketDocument> findBuckets(String uid, String source, String dataType, Instant from,
                Instant to, boolean summariesOnly) {
            return buckets.values().stream()
                    .filter(bucket -> bucket.uid().equals(uid) && bucket.source().equals(source)
                            && bucket.dataType().equals(dataType) && bucket.bucketEnd().isAfter(from)
                            && bucket.bucketStart().isBefore(to))
                    .sorted(Comparator.comparing(HealthSampleBucketDocument::bucketStart))
                    .toList();
        }

        @Override
        public int deleteBySource(String uid, String source, int limit) {
            return deleteMatching(buckets, bucket -> bucket.uid().equals(uid) && bucket.source().equals(source), limit);
        }

        List<HealthSampleBucketDocument> of(String dataType) {
            return buckets.values().stream().filter(bucket -> bucket.dataType().equals(dataType)).toList();
        }
    }

    static final class Daily implements DailyMetricRepository {

        final Map<String, DailyMetricDocument> metrics = new TreeMap<>();

        @Override
        public void upsertAll(List<DailyMetricDocument> documents) {
            documents.forEach(document -> metrics.put(document.documentId(), document));
        }

        @Override
        public List<DailyMetricDocument> find(String uid, String source, String metric, LocalDate from,
                LocalDate toInclusive) {
            return metrics.values().stream()
                    .filter(document -> document.uid().equals(uid) && document.source().equals(source)
                            && document.metric().equals(metric) && !document.date().isBefore(from)
                            && !document.date().isAfter(toInclusive))
                    .sorted(Comparator.comparing(DailyMetricDocument::date))
                    .toList();
        }

        @Override
        public int deleteBySource(String uid, String source, int limit) {
            return deleteMatching(metrics, document -> document.uid().equals(uid) && document.source().equals(source),
                    limit);
        }

        List<DailyMetricDocument> of(String metric) {
            return metrics.values().stream().filter(document -> document.metric().equals(metric)).toList();
        }
    }

    static final class Sessions implements HealthSessionRepository {

        final Map<String, HealthSessionDocument> sessions = new TreeMap<>();

        @Override
        public void replaceSessions(String uid, String source, String sessionType, Instant windowStart,
                Instant windowEnd, List<HealthSessionDocument> newSessions) {
            sessions.values().removeIf(session -> session.uid().equals(uid) && session.source().equals(source)
                    && session.sessionType().equals(sessionType) && !session.startTime().isBefore(windowStart)
                    && session.startTime().isBefore(windowEnd));
            newSessions.forEach(session -> sessions.put(session.documentId(), session));
        }

        @Override
        public List<HealthSessionDocument> find(String uid, String source, String sessionType, Instant from,
                Instant to) {
            return sessions.values().stream()
                    .filter(session -> session.uid().equals(uid) && session.source().equals(source)
                            && session.sessionType().equals(sessionType) && !session.startTime().isBefore(from)
                            && session.startTime().isBefore(to))
                    .sorted(Comparator.comparing(HealthSessionDocument::startTime).reversed())
                    .toList();
        }

        @Override
        public int deleteBySource(String uid, String source, int limit) {
            return deleteMatching(sessions, session -> session.uid().equals(uid) && session.source().equals(source),
                    limit);
        }
    }

    private static <T> int deleteMatching(Map<String, T> store, java.util.function.Predicate<T> predicate, int limit) {
        List<String> ids = store.entrySet().stream()
                .filter(entry -> predicate.test(entry.getValue()))
                .map(Map.Entry::getKey)
                .limit(limit)
                .toList();
        ids.forEach(store::remove);
        return ids.size();
    }
}
