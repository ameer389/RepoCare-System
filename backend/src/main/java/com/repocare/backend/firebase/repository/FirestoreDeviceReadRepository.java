package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInteger;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.DeviceDocument;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreDeviceReadRepository implements DeviceReadRepository {

    private static final String COLLECTION_NAME = "devices";

    private final Firestore firestore;

    public FirestoreDeviceReadRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public List<DeviceDocument> findByUidOrderByUpdatedAtDesc(String uid) {
        try {
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(this::toDocument)
                    .sorted(Comparator.comparing(
                            DeviceDocument::updatedAt,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading devices.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read devices.", exception);
        }
    }

    @Override
    public Optional<DeviceDocument> findByUidAndDeviceId(String uid, String deviceId) {
        return findByUidOrderByUpdatedAtDesc(uid).stream()
                .filter(device -> deviceId.equals(device.deviceId()))
                .findFirst();
    }

    private DeviceDocument toDocument(DocumentSnapshot snapshot) {
        Map<String, Object> data = snapshot.getData();
        if (data == null) {
            throw new FirestorePersistenceException("Device document data is empty.");
        }
        String deviceId = firstPresent(toStringValue(data.get("deviceId")), snapshot.getId());
        return new DeviceDocument(
                snapshot.getId(),
                toStringValue(data.get("uid")),
                deviceId,
                toStringValue(data.get("deviceName")),
                toStringValue(data.get("deviceType")),
                toStringValue(data.get("connectionSource")),
                toStringValue(data.get("gatewayId")),
                toStringValue(data.get("status")),
                toInteger(data.get("batteryLevel")),
                toInstant(data.get("lastSyncAt")),
                toInstant(data.get("createdAt")),
                toInstant(data.get("updatedAt")));
    }

    private String firstPresent(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
