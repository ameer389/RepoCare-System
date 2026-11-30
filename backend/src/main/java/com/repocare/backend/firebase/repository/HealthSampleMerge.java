package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument.LatestTrend;
import java.time.Instant;
import java.util.List;

/**
 * Points to merge into ONE time bucket of {@code healthSamples} for a provider that delivers partial, overlapping
 * windows (for example a CGM cloud API). See {@link HealthSampleRepository#mergeSamples}.
 *
 * @param documentId  id of the bucket's first part; later parts use {@code documentId + "_p" + n}
 * @param points      instantaneous samples inside {@code [bucketStart, bucketEnd)}, at whole seconds
 * @param additive    whether {@code sum} is meaningful (false for glucose: only min/max/avg)
 * @param latestTrend provider-reported direction for the newest incoming point, or {@code null}
 * @param syncedAt    when the fetch that produced these points STARTED; orders concurrent or late merges, since
 *                    some providers give no per-reading revision
 */
public record HealthSampleMerge(
        String documentId,
        String uid,
        String source,
        String dataType,
        String unit,
        String origin,
        Instant bucketStart,
        Instant bucketEnd,
        String bucketSize,
        List<Point> points,
        boolean additive,
        DataProvenance provenance,
        LatestTrend latestTrend,
        Instant syncedAt
) {

    public HealthSampleMerge {
        points = points == null ? List.of() : List.copyOf(points);
    }

    public record Point(Instant time, double value) {
    }

    /**
     * What the merge did. {@code total} is the bucket's point count afterwards. {@code staleSkipped} counts collisions
     * where the incoming value came from a fetch that started before the one that last wrote the bucket: the stored
     * (newer) value was kept.
     */
    public record Result(int added, int updated, int unchanged, long total, int staleSkipped) {

        public Result(int added, int updated, int unchanged, long total) {
            this(added, updated, unchanged, total, 0);
        }

        public boolean changed() {
            return added > 0 || updated > 0;
        }
    }
}
