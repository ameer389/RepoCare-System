package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.time.Instant;
import java.util.Optional;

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

    /**
     * Idempotent variant for a reading with a deterministic document id (SD-1, {@code clientReadingId}). In one
     * Firestore transaction: when a document with {@code reading.firestoreDocumentId()} already exists, nothing is
     * written and the stored reading is returned; otherwise the reading is created and the device is marked synced as
     * in {@link #saveReadingAndMarkDeviceSynced}. The check is a single document read, not a query.
     *
     * @return the reading stored earlier, or empty when {@code reading} was created now
     */
    Optional<SensorReadingDocument> createReadingIfAbsentAndMarkDeviceSynced(SensorReadingDocument reading,
            String deviceDocumentId, Instant syncedAt);
}
