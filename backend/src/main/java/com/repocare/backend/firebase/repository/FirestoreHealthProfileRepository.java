package com.repocare.backend.firebase.repository;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreHealthProfileRepository implements HealthProfileRepository {

    private static final Logger LOGGER = LoggerFactory.getLogger(FirestoreHealthProfileRepository.class);
    private static final String COLLECTION_NAME = "healthProfiles";

    private final Firestore firestore;

    public FirestoreHealthProfileRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public Optional<HealthProfileDocument> findByUid(String uid) {
        DocumentSnapshot snapshot = getDocument(uid);

        if (!snapshot.exists()) {
            return Optional.empty();
        }

        return Optional.of(toDocument(snapshot.getId(), snapshot.getData()));
    }

    @Override
    public boolean existsByUid(String uid) {
        return getDocument(uid).exists();
    }

    @Override
    public HealthProfileDocument save(HealthProfileDocument healthProfileDocument) {
        try {
            document(healthProfileDocument.getUid()).set(toFirestoreData(healthProfileDocument)).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while saving health profile document.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to save health profile document.", exception);
        }

        return healthProfileDocument;
    }

    private DocumentSnapshot getDocument(String uid) {
        try {
            return document(uid).get().get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading health profile document.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read health profile document.", exception);
        }
    }

    private DocumentReference document(String uid) {
        if (uid == null || uid.isBlank()) {
            throw new IllegalArgumentException("Firebase UID is required.");
        }

        return firestore.collection(COLLECTION_NAME).document(uid);
    }

    private Map<String, Object> toFirestoreData(HealthProfileDocument healthProfileDocument) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", healthProfileDocument.getUid());
        data.put("age", healthProfileDocument.getAge());
        data.put("gender", healthProfileDocument.getGender());
        data.put("heightCm", healthProfileDocument.getHeightCm());
        data.put("weightKg", healthProfileDocument.getWeightKg());
        data.put("chronicConditions", healthProfileDocument.getChronicConditions());
        data.put("healthGoals", healthProfileDocument.getHealthGoals());
        data.put("allergies", healthProfileDocument.getAllergies());
        data.put("medications", healthProfileDocument.getMedications());
        data.put("updatedAt", toTimestamp(healthProfileDocument.getUpdatedAt()));
        return data;
    }

    private HealthProfileDocument toDocument(String uid, Map<String, Object> data) {
        if (data == null) {
            throw new FirestorePersistenceException("Health profile document data is empty.");
        }

        return new HealthProfileDocument(
                uid,
                toInteger(data.get("age")),
                (String) data.get("gender"),
                toDouble(data.get("heightCm")),
                toDouble(data.get("weightKg")),
                toStringList(uid, data.get("chronicConditions")),
                toStringList(uid, data.get("healthGoals")),
                toStringList(uid, data.get("allergies")),
                toStringList(uid, data.get("medications")),
                toInstant(data.get("updatedAt")));
    }

    private Timestamp toTimestamp(Instant instant) {
        if (instant == null) {
            return null;
        }

        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    private Instant toInstant(Object value) {
        if (value instanceof Timestamp timestamp) {
            return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
        }

        return null;
    }

    private Integer toInteger(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }

        return null;
    }

    private Double toDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }

        return null;
    }

    /**
     * Null or blank items (stored before the AP-2 list rules) are dropped, so an old profile stays readable and can be
     * repaired with PUT /api/v1/profile. Logged with the uid only, never the values.
     */
    private List<String> toStringList(String uid, Object value) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof List<?> values)) {
            throw new FirestorePersistenceException("Invalid health profile list data.");
        }
        List<String> strings = new ArrayList<>(values.size());
        int dropped = 0;
        for (Object element : values) {
            if (element == null || (element instanceof String blank && blank.isBlank())) {
                dropped++;
                continue;
            }
            if (!(element instanceof String string)) {
                throw new FirestorePersistenceException("Invalid health profile list data.");
            }
            strings.add(string);
        }
        if (dropped > 0) {
            LOGGER.warn("Dropped {} null or blank health profile list items uid={}", dropped, uid);
        }
        return List.copyOf(strings);
    }
}
