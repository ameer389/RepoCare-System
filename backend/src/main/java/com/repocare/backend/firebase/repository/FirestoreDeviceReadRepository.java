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

    /**
     * Reads the device by its document ID (registration creates the document with document ID = deviceId). Only when
     * that does not yield an owned device, one UID-scoped equality query on the deviceId field covers documents whose
     * ID differs from their deviceId. Equality-only filters: no composite index. The owner is checked before a
     * document is mapped, so another user's device is never parsed or returned.
     */
    @Override
    public Optional<DeviceDocument> findByUidAndDeviceId(String uid, String deviceId) {
        if (uid == null || uid.isBlank() || deviceId == null || deviceId.isBlank()) {
            return Optional.empty();
        }
        try {
            if (FirestoreDocumentIds.isDirectDocumentId(deviceId)) {
                DocumentSnapshot snapshot = firestore.collection(COLLECTION_NAME).document(deviceId).get().get();
                Optional<DeviceDocument> direct = owned(uid, deviceId, snapshot);
                if (direct.isPresent()) {
                    return direct;
                }
            }
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .whereEqualTo("deviceId", deviceId)
                    .limit(1)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(snapshot -> owned(uid, deviceId, snapshot))
                    .flatMap(Optional::stream)
                    .findFirst();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading device.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read device.", exception);
        }
    }

    /** Equality-only query (uid, deviceType, connectionSource) with limit 1: no composite index, at most one read. */
    @Override
    public boolean existsByUidAndDeviceTypeAndConnectionSource(String uid, String deviceType, String connectionSource) {
        if (uid == null || uid.isBlank() || deviceType == null || connectionSource == null) {
            return false;
        }
        try {
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .whereEqualTo("deviceType", deviceType)
                    .whereEqualTo("connectionSource", connectionSource)
                    .limit(1)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .anyMatch(snapshot -> uid.equals(toStringValue(snapshot.get("uid")))
                            && deviceType.equals(toStringValue(snapshot.get("deviceType")))
                            && connectionSource.equals(toStringValue(snapshot.get("connectionSource"))));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading devices.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read devices.", exception);
        }
    }

    /** The mapped device when the snapshot exists, belongs to uid and is that deviceId. */
    private Optional<DeviceDocument> owned(String uid, String deviceId, DocumentSnapshot snapshot) {
        if (snapshot == null || !snapshot.exists() || !uid.equals(toStringValue(snapshot.get("uid")))) {
            return Optional.empty();
        }
        DeviceDocument device = toDocument(snapshot);
        return uid.equals(device.uid()) && deviceId.equals(device.deviceId()) ? Optional.of(device) : Optional.empty();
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
