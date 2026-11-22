package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;

import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.WriteBatch;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreSensorReadingSubmissionRepository implements SensorReadingSubmissionRepository {

    private static final String STATUS_SYNCED = "SYNCED";

    private final Firestore firestore;

    public FirestoreSensorReadingSubmissionRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void saveReadingAndMarkDeviceSynced(SensorReadingDocument reading, String deviceDocumentId,
            Instant syncedAt) {
        Map<String, Object> deviceUpdate = new LinkedHashMap<>();
        deviceUpdate.put("lastSyncAt", timestamp(syncedAt));
        deviceUpdate.put("status", STATUS_SYNCED);
        deviceUpdate.put("updatedAt", timestamp(syncedAt));

        List<Consumer<WriteBatch>> operations = List.of(
                batch -> batch.set(
                        firestore.collection(FirestoreSensorReadingWriteRepository.COLLECTION_NAME)
                                .document(reading.firestoreDocumentId()),
                        FirestoreSensorReadingWriteRepository.toFirestoreData(reading, new LinkedHashMap<>())),
                // update() fails if the device document no longer exists, and the whole batch is then rolled back.
                batch -> batch.update(
                        firestore.collection(FirestoreDeviceWriteRepository.COLLECTION_NAME).document(deviceDocumentId),
                        deviceUpdate));
        // Batch size equals the operation count, so both writes go in a single atomic commit.
        FirestoreBatches.commit(firestore, operations, operations.size(), "Failed to save sensor reading.");
    }
}
