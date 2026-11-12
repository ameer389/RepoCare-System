package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.util.List;
import java.util.Map;

/**
 * Writes to the existing {@code sensorReadings} collection. Used only for provider "latest" documents with fixed IDs,
 * so the collection never accumulates provider snapshots.
 */
public interface SensorReadingWriteRepository {

    void upsert(SensorReadingDocument reading, Map<String, Object> metadata);

    void deleteByIds(String uid, List<String> documentIds);
}
