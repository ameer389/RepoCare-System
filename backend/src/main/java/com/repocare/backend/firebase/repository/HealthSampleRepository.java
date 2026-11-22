package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import java.time.Instant;
import java.util.List;

public interface HealthSampleRepository {

    /**
     * Makes the stored buckets with {@code bucketStart} in {@code [windowStart, windowEnd)} exactly equal to
     * {@code buckets}: writes them and deletes stale buckets or parts in the window. Re-running is idempotent.
     */
    void replaceBuckets(String uid, String source, String dataType, Instant windowStart, Instant windowEnd,
            List<HealthSampleBucketDocument> buckets);

    /**
     * Atomically merges points into one bucket (all of its parts) in a single transaction: the union of stored and
     * incoming points keyed by timestamp, the incoming value winning on an exact-timestamp collision. Points outside
     * the incoming set are always kept — this NEVER deletes a reading, unlike {@link #replaceBuckets}. Aggregates are
     * recomputed over the merged points and parts are re-split at {@link HealthSampleBucketDocument#MAX_POINTS}.
     * Re-merging the same points is a no-op that writes nothing. Concurrent merges are serialized by the transaction.
     */
    HealthSampleMerge.Result mergeSamples(HealthSampleMerge merge);

    /**
     * {@link #mergeSamples}, fenced: the SAME transaction also reads the owner's {@code providerConnections} document
     * and commits only if {@code guard} still holds the sync lease (owner, token, unexpired) and the connection is
     * {@code CONNECTED} with a session. Because the connection document is read transactionally, a concurrent
     * disconnect, reconnect or lease takeover forces a retry, and the retry rejects. Nothing is written on rejection.
     *
     * @throws ProviderSyncLease.LeaseNotHeldException when the guard fails
     */
    HealthSampleMerge.Result mergeSamplesUnderLease(HealthSampleMerge merge, ProviderSyncLease.Guard guard);

    /**
     * Buckets overlapping {@code [from, to)}, ordered by {@code bucketStart}. With {@code summariesOnly}, the sample
     * arrays are not transferred.
     */
    List<HealthSampleBucketDocument> findBuckets(String uid, String source, String dataType, Instant from, Instant to,
            boolean summariesOnly);

    int deleteBySource(String uid, String source, int limit);
}
