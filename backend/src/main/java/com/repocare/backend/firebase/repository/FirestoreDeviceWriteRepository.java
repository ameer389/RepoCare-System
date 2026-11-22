package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreValues.await;
import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.document.DeviceDocument;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreDeviceWriteRepository implements DeviceWriteRepository {

    static final String COLLECTION_NAME = "devices";

    private final Firestore firestore;

    public FirestoreDeviceWriteRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void create(DeviceDocument device) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", device.uid());
        data.put("deviceId", device.deviceId());
        data.put("deviceName", device.deviceName());
        data.put("deviceType", device.deviceType());
        data.put("connectionSource", device.connectionSource());
        data.put("gatewayId", device.gatewayId());
        data.put("status", device.status());
        data.put("batteryLevel", device.batteryLevel());
        data.put("lastSyncAt", timestamp(device.lastSyncAt()));
        data.put("createdAt", timestamp(device.createdAt()));
        data.put("updatedAt", timestamp(device.updatedAt()));
        await(firestore.collection(COLLECTION_NAME).document(device.firestoreDocumentId()).set(data),
                "Failed to write device.");
    }
}
