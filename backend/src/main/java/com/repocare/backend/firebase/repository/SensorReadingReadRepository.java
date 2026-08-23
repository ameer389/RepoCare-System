package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.time.Instant;
import java.util.List;

public interface SensorReadingReadRepository {

    List<SensorReadingDocument> findByUid(
            String uid,
            String deviceId,
            String readingType,
            Instant from,
            Instant to,
            int limit
    );

    List<SensorReadingDocument> findLatestCandidatesByUid(String uid, String deviceId, String readingType, int limit);
}
