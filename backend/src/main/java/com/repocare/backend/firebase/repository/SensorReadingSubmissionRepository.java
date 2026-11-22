package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.time.Instant;

/**
 * Stores a submitted sensor reading and marks its device as synced in one atomic write: either both documents change
 * or neither does.
 */
public interface SensorReadingSubmissionRepository {

    /**
     * Creates {@code reading} in {@code sensorReadings} and sets {@code lastSyncAt} and {@code updatedAt} to
     * {@code syncedAt} and {@code status} to {@code SYNCED} on the device.
     *
     * @param deviceDocumentId Firestore document ID of a device already read for the owning uid. It can differ from
     *                         the device's {@code deviceId} field on older documents.
     */
    void saveReadingAndMarkDeviceSynced(SensorReadingDocument reading, String deviceDocumentId, Instant syncedAt);
}
