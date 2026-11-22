package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.DeviceDocument;

/**
 * Writes to the existing {@code devices} collection. Callers must have verified ownership before calling.
 * The device sync update after a reading submission lives in {@link SensorReadingSubmissionRepository}, so it commits
 * atomically with the reading.
 */
public interface DeviceWriteRepository {

    void create(DeviceDocument device);
}
