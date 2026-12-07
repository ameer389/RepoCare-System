package com.repocare.backend.glucose.ingest;

import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseRecordRepository.BucketWrite;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.firebase.repository.GlucoseWriteFence;
import com.repocare.backend.glucose.ingest.IngestionReport.RecordResult;
import com.repocare.backend.glucose.model.CanonicalRecord;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.Normalized;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import com.repocare.backend.glucose.normalize.RejectionReason;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Repository-level ingestion of canonical glucose data, for any provider adapter (Nightscout sync, CareLink CSV
 * import). Deterministic and LLM-free.
 *
 * <p>One call: normalize every record, merge the valid ones bucket by bucket (one transaction each, oldest first),
 * then save the run summary and, only if every bucket was stored, move the checkpoint. A storage failure in one
 * bucket does not stop the others; because every merge is idempotent, re-running the same input after a failure is
 * always safe and only fills in what is missing.
 *
 * <p>The caller supplies the authenticated user's Firebase UID (or a server-side job's owner UID); every read and
 * write is scoped to it.
 */
public class GlucoseIngestionService {

    private static final Logger log = LoggerFactory.getLogger(GlucoseIngestionService.class);

    private final GlucoseNormalizer glucoseNormalizer;
    private final TreatmentNormalizer treatmentNormalizer;
    private final GlucoseRecordRepository records;
    private final GlucoseSourceRepository sources;
    private final Clock clock;

    public GlucoseIngestionService(GlucoseNormalizer glucoseNormalizer, TreatmentNormalizer treatmentNormalizer,
            GlucoseRecordRepository records, GlucoseSourceRepository sources, Clock clock) {
        this.glucoseNormalizer = glucoseNormalizer;
        this.treatmentNormalizer = treatmentNormalizer;
        this.records = records;
        this.sources = sources;
        this.clock = clock;
    }

    /**
     * Ingests glucose records of one source.
     *
     * @param advance checkpoint to move if everything is stored, or {@code null} (CSV imports need none)
     */
    public IngestionReport ingestReadings(String uid, GlucoseSource source, List<RawGlucoseRecord> raws,
            CheckpointAdvance advance) {
        return ingestReadings(uid, source, raws, advance, (GlucoseWriteFence) null);
    }

    /**
     * {@link #ingestReadings(String, GlucoseSource, List, CheckpointAdvance)} for a synchronization worker: every
     * bucket write and the checkpoint are fenced by {@code fence}.
     *
     * @throws com.repocare.backend.firebase.repository.ProviderSyncLease.LeaseNotHeldException when the fence stops
     *         holding (a disconnect, reconnect or lease takeover); the run is abandoned and the checkpoint unchanged
     */
    public IngestionReport ingestReadings(String uid, GlucoseSource source, List<RawGlucoseRecord> raws,
            CheckpointAdvance advance, GlucoseWriteFence fence) {
        return ingestReadings(uid, source, raws, advance, FenceProvider.fixed(fence));
    }

    /**
     * Fenced ingestion for a long-running worker: {@code fences} is asked for a fresh fence before EVERY bucket write
     * and before the checkpoint, so it can renew the lease and stamp the current time. Anything it throws (a lost
     * lease, an exhausted run budget) stops the ingestion at once: later buckets and the checkpoint are not written.
     */
    public IngestionReport ingestReadings(String uid, GlucoseSource source, List<RawGlucoseRecord> raws,
            CheckpointAdvance advance, FenceProvider fences) {
        Instant now = now();
        List<Normalized<GlucoseReading>> normalized = new ArrayList<>(raws.size());
        for (RawGlucoseRecord raw : raws) {
            normalized.add(glucoseNormalizer.normalize(source, raw, now));
        }
        return ingest(GlucoseCollection.READINGS, uid, source, normalized, advance, now, fences,
                (start, batch, fence) -> records.mergeReadings(uid, source, start, batch, now, fence));
    }

    /** Ingests treatment events of one source. Pass a whole source page at once (see {@code CanonicalIds}). */
    public IngestionReport ingestTreatments(String uid, GlucoseSource source, List<RawTreatmentRecord> raws,
            CheckpointAdvance advance) {
        return ingestTreatments(uid, source, raws, advance, (GlucoseWriteFence) null);
    }

    /** {@link #ingestTreatments(String, GlucoseSource, List, CheckpointAdvance)}, fenced. */
    public IngestionReport ingestTreatments(String uid, GlucoseSource source, List<RawTreatmentRecord> raws,
            CheckpointAdvance advance, GlucoseWriteFence fence) {
        return ingestTreatments(uid, source, raws, advance, FenceProvider.fixed(fence));
    }

    /** {@link #ingestReadings(String, GlucoseSource, List, CheckpointAdvance, FenceProvider)} for treatments. */
    public IngestionReport ingestTreatments(String uid, GlucoseSource source, List<RawTreatmentRecord> raws,
            CheckpointAdvance advance, FenceProvider fences) {
        Instant now = now();
        return ingest(GlucoseCollection.TREATMENTS, uid, source, treatmentNormalizer.normalize(source, raws, now),
                advance, now, fences,
                (start, batch, fence) -> records.mergeTreatments(uid, source, start, batch, now, fence));
    }

    /** Supplies the fence for each write; {@code null} fences mean unfenced writes. */
    @FunctionalInterface
    public interface FenceProvider {

        GlucoseWriteFence current();

        static FenceProvider fixed(GlucoseWriteFence fence) {
            return () -> fence;
        }
    }

    private interface BucketWriter<T> {
        BucketWrite write(Instant bucketStart, List<T> batch, GlucoseWriteFence fence);
    }

    private <T extends CanonicalRecord<T>> IngestionReport ingest(GlucoseCollection collection, String uid,
            GlucoseSource source, List<Normalized<T>> normalized, CheckpointAdvance advance, Instant now,
            FenceProvider fences, BucketWriter<T> writer) {
        RecordResult[] results = new RecordResult[normalized.size()];
        Map<RejectionReason, Integer> reasons = new EnumMap<>(RejectionReason.class);
        // Bucket start -> positions of its records, oldest bucket first.
        Map<Instant, List<Integer>> buckets = new TreeMap<>();
        for (int i = 0; i < normalized.size(); i++) {
            Normalized<T> item = normalized.get(i);
            if (item.isAccepted()) {
                buckets.computeIfAbsent(GlucoseBuckets.start(item.value().time()), start -> new ArrayList<>()).add(i);
            } else {
                results[i] = new RecordResult(i, null, RecordOutcome.REJECTED, item.rejection());
                reasons.merge(item.rejection(), 1, Integer::sum);
            }
        }
        int failedBuckets = 0;
        Instant coverageFrom = null;
        Instant coverageTo = null;
        for (Map.Entry<Instant, List<Integer>> bucket : buckets.entrySet()) {
            List<Integer> positions = bucket.getValue();
            List<T> batch = positions.stream().map(position -> normalized.get(position).value()).toList();
            List<RecordOutcome> outcomes;
            try {
                outcomes = writer.write(bucket.getKey(), batch, fences.current()).outcomes();
            } catch (FirestorePersistenceException failure) {
                failedBuckets++;
                log.warn("Glucose bucket merge failed: collection={}, records={}", collection, batch.size());
                outcomes = batch.stream().map(record -> RecordOutcome.FAILED).toList();
            }
            for (int j = 0; j < positions.size(); j++) {
                int position = positions.get(j);
                T record = batch.get(j);
                RecordOutcome outcome = outcomes.get(j);
                RejectionReason rejection = outcome == RecordOutcome.REJECTED ? RejectionReason.BUCKET_CAPACITY : null;
                if (rejection != null) {
                    reasons.merge(rejection, 1, Integer::sum);
                }
                results[position] = new RecordResult(position, record.recordKey(), outcome, rejection);
                if (outcome != RecordOutcome.REJECTED && outcome != RecordOutcome.FAILED) {
                    coverageFrom = coverageFrom == null || record.time().isBefore(coverageFrom) ? record.time()
                            : coverageFrom;
                    coverageTo = coverageTo == null || record.time().isAfter(coverageTo) ? record.time() : coverageTo;
                }
            }
        }
        IngestionStatus status = failedBuckets == 0 ? IngestionStatus.SUCCEEDED
                : failedBuckets == buckets.size() ? IngestionStatus.FAILED : IngestionStatus.PARTIAL_FAILURE;
        List<RecordResult> list = List.of(results);
        RunSummary summary = summarize(now, status, list, failedBuckets, reasons, coverageFrom, coverageTo);
        CheckpointStatus checkpoint;
        try {
            checkpoint = sources.recordRun(uid, source, collection, summary, advance, now, fences.current());
        } catch (FirestorePersistenceException failure) {
            log.warn("Glucose run summary could not be saved: collection={}", collection);
            checkpoint = CheckpointStatus.NOT_RECORDED;
        }
        log.info("Glucose ingestion: collection={}, status={}, received={}, accepted={}, updated={}, duplicate={}, "
                        + "stale={}, conflicting={}, rejected={}, failed={}, checkpoint={}", collection, status,
                summary.received(), summary.accepted(), summary.updated(), summary.duplicate(), summary.stale(),
                summary.conflicting(), summary.rejected(), summary.failed(), checkpoint);
        return new IngestionReport(collection, summary, checkpoint, list);
    }

    private static RunSummary summarize(Instant now, IngestionStatus status, List<RecordResult> results,
            int failedBuckets, Map<RejectionReason, Integer> reasons, Instant coverageFrom, Instant coverageTo) {
        Map<RecordOutcome, Integer> counts = new EnumMap<>(RecordOutcome.class);
        results.forEach(result -> counts.merge(result.outcome(), 1, Integer::sum));
        Map<String, Integer> reasonNames = new TreeMap<>();
        reasons.forEach((reason, count) -> reasonNames.put(reason.name(), count));
        return new RunSummary(now, status, results.size(), counts.getOrDefault(RecordOutcome.ACCEPTED, 0),
                counts.getOrDefault(RecordOutcome.UPDATED, 0), counts.getOrDefault(RecordOutcome.DUPLICATE, 0),
                counts.getOrDefault(RecordOutcome.STALE, 0), counts.getOrDefault(RecordOutcome.CONFLICTING, 0),
                counts.getOrDefault(RecordOutcome.REJECTED, 0), counts.getOrDefault(RecordOutcome.FAILED, 0),
                failedBuckets, reasonNames, coverageFrom, coverageTo,
                status == IngestionStatus.SUCCEEDED ? null : "STORAGE_FAILURE");
    }

    /** Microsecond precision: what Firestore stores, so a re-read record equals what was written. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
