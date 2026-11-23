package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.util.List;

/**
 * Full-resolution samples of one data type for one user, source, and time bucket ({@code healthSamples}).
 *
 * <p>Samples are stored as parallel arrays: {@code offsetsSeconds[i]} from {@code bucketStart}, {@code values[i]}, and
 * for interval types {@code durationsSeconds[i]}. {@code origins} is present only when points have mixed origins.
 * A bucket holds at most {@link #MAX_POINTS} points; denser buckets continue in part documents.
 *
 * <p>{@code latestTrend} is optional provider-reported trend information for the bucket's newest point (Medtronic
 * CareLink reports a direction for the most recent reading only). It is never inferred and is absent for providers
 * that do not report one, so their documents are unchanged.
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
        int schemaVersion,
        LatestTrend latestTrend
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

    /** Buckets without provider trend information (Google Health). */
    public HealthSampleBucketDocument(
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
        this(documentId, uid, source, dataType, unit, origin, bucketStart, bucketEnd, bucketSize, utcOffset, part,
                offsetsSeconds, values, durationsSeconds, origins, pointCount, min, max, avg, sum, provenance, syncedAt,
                schemaVersion, null);
    }

    /**
     * The provider-reported direction of the point at {@code recordedAt} (the bucket's newest point when written).
     * Readers must use it only if {@code recordedAt} equals the point they display.
     */
    public record LatestTrend(Instant recordedAt, String direction) {
    }
}
