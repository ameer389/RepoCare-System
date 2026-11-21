package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument.LatestTrend;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * The pure merge step behind {@link HealthSampleRepository#mergeSamples}: given the stored parts of one bucket and the
 * incoming points, decides exactly which part documents to write and which surplus parts to delete. No I/O, so the
 * Firestore repository (inside a transaction) and test doubles run the same code.
 *
 * <p>Invariants:
 * <ul>
 *   <li>Every stored point survives. New timestamps are always added.</li>
 *   <li>On a same-second collision with a different value, the value from the fetch that STARTED later wins
 *       (ordered by {@code syncedAt}), whatever order the merges commit in. Providers like CareLink expose no
 *       per-reading revision, so fetch start time is the only sound ordering signal.</li>
 *   <li>{@code latestTrend} describes only the bucket's newest point, and a stale fetch never replaces a trend a
 *       newer fetch reported for that same point.</li>
 *   <li>Aggregates are recomputed per part over that part's points (as Google Health writes them); parts hold at
 *       most {@link HealthSampleBucketDocument#MAX_POINTS}.</li>
 *   <li>Nothing is written unless a point, the trend, provenance, or the bucket's newest-fetch time changes.</li>
 * </ul>
 */
public final class HealthSampleMerger {

    static final int MAX_PROVENANCE_ENTRIES = 10;

    private HealthSampleMerger() {
    }

    /** Documents to write (full replacement of each part) and part ids to delete. */
    public record Plan(HealthSampleMerge.Result result, List<HealthSampleBucketDocument> writes,
            List<String> deletes) {
    }

    public static String partId(String documentId, int part) {
        return part == 1 ? documentId : documentId + "_p" + part;
    }

    /** Rejects merges that target another user's bucket or carry points outside their bucket. */
    public static void validate(HealthSampleMerge merge) {
        if (merge.uid() == null || merge.uid().isBlank() || merge.documentId() == null
                || !merge.documentId().startsWith(merge.uid() + "_")
                || merge.bucketStart() == null || merge.bucketEnd() == null
                || !merge.bucketStart().isBefore(merge.bucketEnd())) {
            throw new IllegalArgumentException("Health sample merge must target the owner's bucket.");
        }
        for (HealthSampleMerge.Point point : merge.points()) {
            if (point.time() == null || point.time().getNano() != 0 || !Double.isFinite(point.value())
                    || point.time().isBefore(merge.bucketStart()) || !point.time().isBefore(merge.bucketEnd())) {
                throw new IllegalArgumentException("Health sample point is outside its bucket or malformed.");
            }
        }
    }

    /**
     * @param stored the bucket's existing parts in part order (empty for a new bucket)
     */
    public static Plan plan(HealthSampleMerge merge, List<HealthSampleBucketDocument> stored) {
        validate(merge);
        long bucketStartSeconds = merge.bucketStart().getEpochSecond();
        TreeMap<Long, Double> points = new TreeMap<>();
        LinkedHashSet<DataProvenance> provenance = new LinkedHashSet<>();
        LatestTrend storedTrend = null;
        String utcOffset = null;
        java.time.Instant storedSyncedAt = null;
        for (HealthSampleBucketDocument bucket : stored) {
            if (!merge.uid().equals(bucket.uid()) || !merge.source().equals(bucket.source())
                    || !merge.dataType().equals(bucket.dataType())
                    || bucket.durationsSeconds() != null || bucket.origins() != null) {
                throw new IllegalStateException("Stored health sample bucket cannot be merged.");
            }
            for (int i = 0; i < bucket.offsetsSeconds().size() && i < bucket.values().size(); i++) {
                points.put(bucket.offsetsSeconds().get(i), bucket.values().get(i));
            }
            provenance.addAll(bucket.provenance());
            if (bucket.latestTrend() != null) {
                storedTrend = bucket.latestTrend();
            }
            if (utcOffset == null) {
                utcOffset = bucket.utcOffset();
            }
            if (bucket.syncedAt() != null && (storedSyncedAt == null || bucket.syncedAt().isAfter(storedSyncedAt))) {
                storedSyncedAt = bucket.syncedAt();
            }
        }

        // Ordering without revision metadata: a fetch that STARTED earlier than the one that last wrote this bucket
        // is stale. Its new timestamps are still added, but it may not overwrite a stored value or trend.
        boolean incomingIsCurrent = storedSyncedAt == null || merge.syncedAt() == null
                || !merge.syncedAt().isBefore(storedSyncedAt);
        int added = 0;
        int updated = 0;
        int unchanged = 0;
        int staleSkipped = 0;
        for (HealthSampleMerge.Point point : merge.points()) {
            long offset = point.time().getEpochSecond() - bucketStartSeconds;
            Double previous = points.get(offset);
            if (previous == null) {
                points.put(offset, point.value());
                added++;
            } else if (previous == point.value()) {
                unchanged++;
            } else if (incomingIsCurrent) {
                points.put(offset, point.value());
                updated++;
            } else {
                staleSkipped++;   // keep the value from the newer fetch
            }
        }
        HealthSampleMerge.Result result = new HealthSampleMerge.Result(added, updated, unchanged, points.size(),
                staleSkipped);
        if (points.isEmpty()) {
            return new Plan(result, List.of(), List.of());
        }

        java.time.Instant newest = merge.bucketStart().plusSeconds(points.lastKey());
        boolean incomingTrendFits = merge.latestTrend() != null && newest.equals(merge.latestTrend().recordedAt());
        boolean storedTrendFits = storedTrend != null && newest.equals(storedTrend.recordedAt());
        // A stale fetch may describe the newest point only when no newer fetch already did.
        LatestTrend trend = incomingTrendFits && (incomingIsCurrent || !storedTrendFits) ? merge.latestTrend()
                : storedTrendFits ? storedTrend : null;
        boolean provenanceChanged = merge.provenance() != null && !provenance.contains(merge.provenance())
                && provenance.size() < MAX_PROVENANCE_ENTRIES;
        if (provenanceChanged) {
            provenance.add(merge.provenance());
        }
        // The bucket remembers the newest fetch it has seen, so a later-arriving stale fetch is recognised as stale
        // even when the newer fetch changed nothing.
        java.time.Instant syncedAt = storedSyncedAt == null ? merge.syncedAt()
                : merge.syncedAt() == null || storedSyncedAt.isAfter(merge.syncedAt()) ? storedSyncedAt
                : merge.syncedAt();
        boolean newerFetch = storedSyncedAt != null && merge.syncedAt() != null
                && merge.syncedAt().isAfter(storedSyncedAt);
        if (!stored.isEmpty() && !result.changed() && !provenanceChanged && Objects.equals(trend, storedTrend)
                && !newerFetch) {
            return new Plan(result, List.of(), List.of());   // nothing new: no write
        }

        List<Map.Entry<Long, Double>> ordered = new ArrayList<>(points.entrySet());
        int partCount = (ordered.size() + HealthSampleBucketDocument.MAX_POINTS - 1)
                / HealthSampleBucketDocument.MAX_POINTS;
        List<HealthSampleBucketDocument> writes = new ArrayList<>(partCount);
        for (int part = 1; part <= partCount; part++) {
            List<Map.Entry<Long, Double>> slice = ordered.subList(
                    (part - 1) * HealthSampleBucketDocument.MAX_POINTS,
                    Math.min(part * HealthSampleBucketDocument.MAX_POINTS, ordered.size()));
            writes.add(part(merge, part, slice, utcOffset, List.copyOf(provenance), part == partCount ? trend : null,
                    syncedAt));
        }
        List<String> deletes = new ArrayList<>();
        for (int part = partCount + 1; part <= stored.size(); part++) {
            deletes.add(partId(merge.documentId(), part));
        }
        return new Plan(result, writes, deletes);
    }

    private static HealthSampleBucketDocument part(HealthSampleMerge merge, int part,
            List<Map.Entry<Long, Double>> slice, String utcOffset, List<DataProvenance> provenance,
            LatestTrend trend, java.time.Instant syncedAt) {
        List<Long> offsets = new ArrayList<>(slice.size());
        List<Double> values = new ArrayList<>(slice.size());
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        double sum = 0;
        for (Map.Entry<Long, Double> point : slice) {
            offsets.add(point.getKey());
            values.add(point.getValue());
            min = Math.min(min, point.getValue());
            max = Math.max(max, point.getValue());
            sum += point.getValue();
        }
        return new HealthSampleBucketDocument(partId(merge.documentId(), part), merge.uid(), merge.source(),
                merge.dataType(), merge.unit(), merge.origin(), merge.bucketStart(), merge.bucketEnd(),
                merge.bucketSize(), utcOffset, part, offsets, values, null, null, slice.size(), min, max,
                sum / slice.size(), merge.additive() ? sum : null, provenance, syncedAt,
                HealthSampleBucketDocument.SCHEMA_VERSION, trend);
    }
}
