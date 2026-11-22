package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreValues.await;
import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreSensorReadingWriteRepository implements SensorReadingWriteRepository {

    static final String COLLECTION_NAME = "sensorReadings";

    private final Firestore firestore;

    public FirestoreSensorReadingWriteRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void upsert(SensorReadingDocument reading, Map<String, Object> metadata) {
        await(firestore.collection(COLLECTION_NAME).document(reading.firestoreDocumentId())
                        .set(toFirestoreData(reading, metadata)),
                "Failed to write sensor reading.");
    }

    /** The single {@code sensorReadings} field mapping, shared with {@link FirestoreSensorReadingSubmissionRepository}. */
    static Map<String, Object> toFirestoreData(SensorReadingDocument reading, Map<String, Object> metadata) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", reading.uid());
        data.put("readingId", reading.readingId());
        data.put("deviceId", reading.deviceId());
        data.put("deviceName", reading.deviceName());
        data.put("readingType", reading.readingType());
        data.put("value", reading.value());
        data.put("unit", reading.unit());
        data.put("quality", reading.quality());
        data.put("source", reading.source());
        data.put("recordedAt", timestamp(reading.recordedAt()));
        data.put("receivedAt", timestamp(reading.receivedAt()));
        data.put("syncBatchId", reading.syncBatchId());
        data.put("metadata", metadata);
        data.put("createdAt", timestamp(reading.receivedAt()));
        return data;
    }

    @Override
    public void deleteByIds(String uid, List<String> documentIds) {
        for (String documentId : documentIds) {
            DocumentReference reference = firestore.collection(COLLECTION_NAME).document(documentId);
            DocumentSnapshot snapshot = await(reference.get(), "Failed to read sensor reading.");
            // Only ever delete the caller's own documents.
            if (snapshot.exists() && uid.equals(snapshot.getString("uid"))) {
                await(reference.delete(), "Failed to delete sensor reading.");
            }
        }
    }
}
