package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toDouble;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;
import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

/**
 * Reads {@code sensorReadings} with queries that run in Firestore, so a request never loads all of a user's readings.
 *
 * <p>Only two composite indexes are used (docs/DEPLOYMENT.md, Firestore Console Checklist):
 * <ul>
 *   <li>{@code uid ASC, recordedAt DESC}</li>
 *   <li>{@code uid ASC, readingType ASC, recordedAt DESC}</li>
 * </ul>
 * There is no index on {@code deviceId}, so a device filter is applied in memory after an over-fetched query (see
 * {@link #fetchLimit}). Ordering by {@code recordedAt} excludes documents without it; every writer sets it.
 */
@Repository
public class FirestoreSensorReadingReadRepository implements SensorReadingReadRepository {

    private static final String COLLECTION_NAME = "sensorReadings";
    private static final String RECORDED_AT = "recordedAt";
    private static final int LATEST_CANDIDATE_LIMIT = 200;
    /** Newest readings fetched per reading type for {@link #findLatestCandidatesByUid}. */
    static final int LATEST_PER_TYPE_LIMIT = 20;
    /** With a device filter, fetch this many times the requested count, so other devices' readings can be skipped. */
    static final int DEVICE_FILTER_OVERFETCH_FACTOR = 5;
    /** Upper bound on one over-fetched query. A requested limit above it is fetched as is. */
    static final int DEVICE_FILTER_MAX_FETCH = 2000;
    /** The shared reading types (shared/domain/sensor-readings.md). */
    static final List<String> READING_TYPES = List.of("heartRate", "spo2", "bodyTemperature", "stressLevel", "glucose");

    private final Firestore firestore;

    public FirestoreSensorReadingReadRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    /**
     * Readings newest first. {@code readingType}, {@code from}, {@code to}, the order, and the limit run in Firestore.
     * With a {@code deviceId}, the result is that device's readings among the user's newest {@link #fetchLimit}
     * matching readings, so a device whose readings are rare among many others can return fewer than {@code limit}.
     */
    @Override
    public List<SensorReadingDocument> findByUid(
            String uid,
            String deviceId,
            String readingType,
            Instant from,
            Instant to,
            int limit
    ) {
        if (limit <= 0) {
            return List.of();
        }
        Query query = firestore.collection(COLLECTION_NAME).whereEqualTo("uid", uid);
        if (hasText(readingType)) {
            query = query.whereEqualTo("readingType", readingType);
        }
        if (from != null) {
            query = query.whereGreaterThanOrEqualTo(RECORDED_AT, timestamp(from));
        }
        if (to != null) {
            query = query.whereLessThanOrEqualTo(RECORDED_AT, timestamp(to));
        }
        query = query.orderBy(RECORDED_AT, Query.Direction.DESCENDING).limit(fetchLimit(limit, deviceId));
        return run(query).stream()
                .filter(reading -> matches(deviceId, reading.deviceId()))
                .limit(limit)
                .toList();
    }

    /**
     * Latest-reading candidates, newest first: one small query per reading type (the requested type, or every shared
     * type), merged and sorted by {@code recordedAt} descending.
     */
    @Override
    public List<SensorReadingDocument> findLatestCandidatesByUid(String uid, String deviceId, String readingType, int limit) {
        int boundedLimit = Math.min(Math.max(limit, 1), LATEST_CANDIDATE_LIMIT);
        List<String> readingTypes = hasText(readingType) ? List.of(readingType) : READING_TYPES;
        int perTypeFetch = fetchLimit(LATEST_PER_TYPE_LIMIT, deviceId);

        List<SensorReadingDocument> candidates = new ArrayList<>();
        for (String type : readingTypes) {
            Query query = firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .whereEqualTo("readingType", type)
                    .orderBy(RECORDED_AT, Query.Direction.DESCENDING)
                    .limit(perTypeFetch);
            run(query).stream()
                    .filter(reading -> matches(deviceId, reading.deviceId()))
                    .limit(LATEST_PER_TYPE_LIMIT)
                    .forEach(candidates::add);
        }
        return candidates.stream()
                .sorted(recordedAtDescending())
                .limit(boundedLimit)
                .toList();
    }

    /** How many documents to fetch: {@code limit}, or a bounded over-fetch when {@code deviceId} is filtered in memory. */
    static int fetchLimit(int limit, String deviceId) {
        if (!hasText(deviceId)) {
            return limit;
        }
        long overFetched = (long) limit * DEVICE_FILTER_OVERFETCH_FACTOR;
        return (int) Math.max(limit, Math.min(overFetched, DEVICE_FILTER_MAX_FETCH));
    }

    private List<SensorReadingDocument> run(Query query) {
        try {
            return query.get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(FirestoreSensorReadingReadRepository::toDocument)
                    .toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading sensor readings.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read sensor readings.", exception);
        }
    }

    /** Also used by the submission repository to return a reading stored earlier with the same id (SD-1). */
    static SensorReadingDocument toDocument(DocumentSnapshot snapshot) {
        Map<String, Object> data = snapshot.getData();
        if (data == null) {
            throw new FirestorePersistenceException("Sensor reading document data is empty.");
        }
        String readingId = firstPresent(toStringValue(data.get("readingId")), snapshot.getId());
        return new SensorReadingDocument(
                snapshot.getId(),
                toStringValue(data.get("uid")),
                readingId,
                toStringValue(data.get("deviceId")),
                toStringValue(data.get("deviceName")),
                toStringValue(data.get("readingType")),
                toDouble(data.get("value")),
                toStringValue(data.get("unit")),
                toStringValue(data.get("quality")),
                toStringValue(data.get("source")),
                toInstant(data.get(RECORDED_AT)),
                toInstant(data.get("receivedAt")),
                toStringValue(data.get("syncBatchId")));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private boolean matches(String filter, String value) {
        return !hasText(filter) || filter.equals(value);
    }

    private Comparator<SensorReadingDocument> recordedAtDescending() {
        return Comparator.comparing(
                SensorReadingDocument::recordedAt,
                Comparator.nullsLast(Comparator.reverseOrder()));
    }

    private static String firstPresent(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
