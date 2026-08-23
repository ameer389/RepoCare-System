package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toDouble;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreSensorReadingReadRepository implements SensorReadingReadRepository {

    private static final String COLLECTION_NAME = "sensorReadings";
    private static final int LATEST_CANDIDATE_LIMIT = 200;

    private final Firestore firestore;

    public FirestoreSensorReadingReadRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public List<SensorReadingDocument> findByUid(
            String uid,
            String deviceId,
            String readingType,
            Instant from,
            Instant to,
            int limit
    ) {
        return execute(uid).stream()
                .filter(reading -> matches(deviceId, reading.deviceId()))
                .filter(reading -> matches(readingType, reading.readingType()))
                .filter(reading -> from == null || reading.recordedAt() != null && !reading.recordedAt().isBefore(from))
                .filter(reading -> to == null || reading.recordedAt() != null && !reading.recordedAt().isAfter(to))
                .sorted(recordedAtDescending())
                .limit(limit)
                .toList();
    }

    @Override
    public List<SensorReadingDocument> findLatestCandidatesByUid(String uid, String deviceId, String readingType, int limit) {
        int boundedLimit = Math.min(Math.max(limit, 1), LATEST_CANDIDATE_LIMIT);
        return execute(uid).stream()
                .filter(reading -> matches(deviceId, reading.deviceId()))
                .filter(reading -> matches(readingType, reading.readingType()))
                .sorted(recordedAtDescending())
                .limit(boundedLimit)
                .toList();
    }

    private List<SensorReadingDocument> execute(String uid) {
        try {
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(this::toDocument)
                    .toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading sensor readings.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read sensor readings.", exception);
        }
    }

    private SensorReadingDocument toDocument(DocumentSnapshot snapshot) {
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
                toInstant(data.get("recordedAt")),
                toInstant(data.get("receivedAt")),
                toStringValue(data.get("syncBatchId")));
    }

    private boolean matches(String filter, String value) {
        return filter == null || filter.isBlank() || filter.equals(value);
    }

    private Comparator<SensorReadingDocument> recordedAtDescending() {
        return Comparator.comparing(
                SensorReadingDocument::recordedAt,
                Comparator.nullsLast(Comparator.reverseOrder()));
    }

    private String firstPresent(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
