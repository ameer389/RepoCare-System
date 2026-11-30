package com.repocare.backend.firebase.document;

import com.repocare.backend.glucose.model.GlucoseSource;
import java.time.Instant;
import java.util.List;

/**
 * One 6-hour bucket of canonical glucose readings ({@code glucoseReadings}) or treatment events
 * ({@code glucoseTreatments}) for one user and one source. Document ID:
 * {@code {uid}_{PROVIDER}_{connectionId}_{yyyyMMddHH}} of the UTC bucket start.
 *
 * @param records chronological; each record keeps its own identity, provenance and quality flags
 */
public record CanonicalBucketDocument<T>(
        String documentId,
        String uid,
        GlucoseSource source,
        Instant bucketStart,
        Instant bucketEnd,
        List<T> records,
        Instant updatedAt,
        int schemaVersion
) {

    public static final int SCHEMA_VERSION = 1;

    public CanonicalBucketDocument {
        records = records == null ? List.of() : List.copyOf(records);
    }
}
