package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.util.List;

/**
 * Full-resolution samples of one data type for one user, source, and time bucket ({@code healthSamples}).
 *
 * <p>Samples are stored as parallel arrays: {@code offsetsSeconds[i]} from {@code bucketStart}, {@code values[i]}, and
 * for interval types {@code durationsSeconds[i]}. {@code origins} is present only when points have mixed origins.
 * A bucket holds at most {@link #MAX_POINTS} points; denser buckets continue in part documents.
 */
public record HealthSampleBucketDocument(
        String documentId,
        String uid,
        String source,
        String dataType,
        String unit,
        String origin,
        Instant bucketStart,
        Instant bucketEnd,
        String bucketSize,
        String utcOffset,
        int part,
        List<Long> offsetsSeconds,
        List<Double> values,
        List<Long> durationsSeconds,
        List<String> origins,
        long pointCount,
        Double min,
        Double max,
        Double avg,
        Double sum,
        List<DataProvenance> provenance,
        Instant syncedAt,
        int schemaVersion
) {

    public static final int MAX_POINTS = 4000;
    public static final int SCHEMA_VERSION = 1;
    public static final String ORIGIN_MIXED = "MIXED";

    public HealthSampleBucketDocument {
        offsetsSeconds = offsetsSeconds == null ? List.of() : List.copyOf(offsetsSeconds);
        values = values == null ? List.of() : List.copyOf(values);
        durationsSeconds = durationsSeconds == null ? null : List.copyOf(durationsSeconds);
        origins = origins == null ? null : List.copyOf(origins);
        provenance = provenance == null ? List.of() : List.copyOf(provenance);
    }
}
