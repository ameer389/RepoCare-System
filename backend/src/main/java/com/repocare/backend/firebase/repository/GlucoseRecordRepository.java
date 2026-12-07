package com.repocare.backend.firebase.repository;

import com.repocare.backend.glucose.ingest.RecordOutcome;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.TreatmentEvent;
import java.time.Instant;
import java.util.List;

/**
 * Canonical glucose readings ({@code glucoseReadings}) and treatment events ({@code glucoseTreatments}), stored in
 * 6-hour buckets per user and source. Every method is scoped to one user; documents of another user are never read
 * into a result and never written.
 */
public interface GlucoseRecordRepository {

    /**
     * Atomically merges {@code incoming} (all inside the bucket starting at {@code bucketStart}) into that bucket, in
     * one transaction (see {@code BucketMerger}). Idempotent: merging the same records again writes nothing.
     *
     * @param fence when not {@code null}, the same transaction verifies it and writes nothing if it no longer holds
     * @throws com.repocare.backend.firebase.FirestorePersistenceException when the transaction fails or times out;
     *         retrying is safe (a timed-out transaction may still have committed, and the merge is idempotent)
     * @throws ProviderSyncLease.LeaseNotHeldException when {@code fence} no longer holds (nothing was written)
     */
    BucketWrite mergeReadings(String uid, GlucoseSource source, Instant bucketStart, List<GlucoseReading> incoming,
            Instant now, GlucoseWriteFence fence);

    /** {@link #mergeReadings} for treatment events. */
    BucketWrite mergeTreatments(String uid, GlucoseSource source, Instant bucketStart, List<TreatmentEvent> incoming,
            Instant now, GlucoseWriteFence fence);

    /**
     * Readings with {@code observedAt} in {@code [from, to)}, chronological, one per canonical key (the latest
     * revision). Includes records excluded from analytics: callers check {@code countable()}. At most 92 days.
     */
    List<GlucoseReading> findReadings(String uid, GlucoseSource source, Instant from, Instant to);

    /** {@link #findReadings} for treatment events, by {@code occurredAt}. */
    List<TreatmentEvent> findTreatments(String uid, GlucoseSource source, Instant from, Instant to);

    /** What one bucket merge did: one outcome per incoming record, in order, and whether the bucket was written. */
    record BucketWrite(List<RecordOutcome> outcomes, boolean written) {

        public BucketWrite {
            outcomes = List.copyOf(outcomes);
        }
    }
}
