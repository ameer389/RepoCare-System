package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.DeviceDocument;
import java.util.List;
import java.util.Optional;

public interface DeviceReadRepository {

    /** Every device of the user, updatedAt DESC (nulls last). Reads all of the user's devices. */
    List<DeviceDocument> findByUidOrderByUpdatedAtDesc(String uid);

    /**
     * One device owned by the user, or empty for a missing or foreign device. Bounded: the Firestore implementation
     * reads the device by its document ID and never reads the user's other devices.
     */
    Optional<DeviceDocument> findByUidAndDeviceId(String uid, String deviceId);

    /** True when the user already has a device with this exact deviceType and connectionSource. Reads at most one. */
    default boolean existsByUidAndDeviceTypeAndConnectionSource(String uid, String deviceType, String connectionSource) {
        return findByUidOrderByUpdatedAtDesc(uid).stream()
                .anyMatch(device -> deviceType.equals(device.deviceType())
                        && connectionSource.equals(device.connectionSource()));
    }
}
