package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.glucose.ingest.BucketMerger;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.model.CanonicalRecord;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.TreatmentEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Test double for {@link GlucoseRecordRepository}: the real merge planner and limits, documents stored as the exact
 * maps {@link FirestoreGlucoseMapper} writes (read back through it), and the {@code recordKeyTokens} lookup emulated
 * by scanning. Bucket writes can be made to fail. It is NOT Firestore: transactions and contention are not modelled
 * (see {@link FirestoreGlucoseEmulatorIT} for those).
 */
public class InMemoryGlucoseRecordRepository implements GlucoseRecordRepository {

    /** Document ID -> stored data, per collection. */
    public final Map<String, Map<String, Object>> readingDocuments = new HashMap<>();
    public final Map<String, Map<String, Object>> treatmentDocuments = new HashMap<>();
    /** Bucket starts whose writes fail until removed from this set. */
    public final Set<Instant> failingBuckets = new HashSet<>();
    public int writes;
    public int documentReads;
    /** Runs before every bucket merge with the merge number (1, 2, ...): advance a clock, inject a takeover, ... */
    public java.util.function.IntConsumer beforeWrite = merge -> { };
    private int merges;
    /** Decides whether a fence still holds; set to {@code fence -> false} to simulate a disconnect or takeover. */
    public java.util.function.Predicate<GlucoseWriteFence> fenceHolds = fence -> true;

    /** Firestore storage size of a stored document, for size assertions in tests outside this package. */
    public static long size(String collection, String documentId, Map<String, Object> data) {
        return FirestoreDocumentSizes.document(collection, documentId, data);
    }

    @Override
    public BucketWrite mergeReadings(String uid, GlucoseSource source, Instant bucketStart,
            List<GlucoseReading> incoming, Instant now, GlucoseWriteFence fence) {
        checkFence(fence);
        BucketMerger.Limits<GlucoseReading> limits =
                FirestoreGlucoseRecordRepository.limits(uid, FirestoreGlucoseMapper::readingData);
        return merge(FirestoreGlucoseRecordRepository.READINGS, readingDocuments, uid, source, bucketStart, incoming,
                now, FirestoreGlucoseMapper::readings, FirestoreGlucoseMapper::readingData,
                (stored, others) -> BucketMerger.mergeReadings(stored, others, incoming, now, limits));
    }

    @Override
    public BucketWrite mergeTreatments(String uid, GlucoseSource source, Instant bucketStart,
            List<TreatmentEvent> incoming, Instant now, GlucoseWriteFence fence) {
        checkFence(fence);
        BucketMerger.Limits<TreatmentEvent> limits =
                FirestoreGlucoseRecordRepository.limits(uid, FirestoreGlucoseMapper::treatmentData);
        return merge(FirestoreGlucoseRecordRepository.TREATMENTS, treatmentDocuments, uid, source, bucketStart,
                incoming, now, FirestoreGlucoseMapper::treatments, FirestoreGlucoseMapper::treatmentData,
                (stored, others) -> BucketMerger.mergeTreatments(stored, others, incoming, now, limits));
    }

    private void checkFence(GlucoseWriteFence fence) {
        beforeWrite.accept(++merges);
        if (fence != null && !fenceHolds.test(fence)) {
            throw new ProviderSyncLease.LeaseNotHeldException();
        }
    }

    @Override
    public List<GlucoseReading> findReadings(String uid, GlucoseSource source, Instant from, Instant to) {
        return find(readingDocuments, uid, source, from, to, FirestoreGlucoseMapper::readings);
    }

    @Override
    public List<TreatmentEvent> findTreatments(String uid, GlucoseSource source, Instant from, Instant to) {
        return find(treatmentDocuments, uid, source, from, to, FirestoreGlucoseMapper::treatments);
    }

    private <T extends CanonicalRecord<T>> BucketWrite merge(String collection,
            Map<String, Map<String, Object>> documents, String uid, GlucoseSource source, Instant bucketStart,
            List<T> incoming, Instant now, BiFunction<Map<String, Object>, GlucoseSource, List<T>> read,
            Function<T, Map<String, Object>> write,
            BiFunction<List<T>, Map<Instant, List<T>>, BucketMerger.Plan<T>> planner) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        if (failingBuckets.contains(bucketStart)) {
            throw new FirestorePersistenceException("Injected bucket failure.");
        }
        String id = GlucoseBuckets.documentId(uid, source, bucketStart);
        Map<String, Object> data = documents.get(id);
        if (data != null && !FirestoreGlucoseMapper.ownedBy(data, uid, source)) {
            throw new FirestorePersistenceException("Ownership mismatch.");
        }
        List<T> stored = data == null ? List.of() : read.apply(data, source);
        Set<String> tokens = new HashSet<>();
        BucketMerger.keysToLocate(stored, incoming).forEach(key -> tokens.add(FirestoreGlucoseMapper.token(uid, key)));
        Map<Instant, List<T>> others = new TreeMap<>();
        Map<Instant, String> otherIds = new TreeMap<>();
        documents.forEach((documentId, document) -> {
            Object listed = document.get(FirestoreGlucoseMapper.RECORD_KEY_TOKENS);
            boolean matches = listed instanceof List<?> list && list.stream().anyMatch(tokens::contains);
            if (matches && !documentId.equals(id) && FirestoreGlucoseMapper.ownedBy(document, uid, source)) {
                Instant start = FirestoreDocumentMapper.toInstant(document.get("bucketStart"));
                others.put(start, read.apply(document, source));
                otherIds.put(start, documentId);
            }
        });
        BucketMerger.Plan<T> plan = planner.apply(stored, others);
        Map<String, Map<String, Object>> pending = new HashMap<>();
        if (plan.changed()) {
            pending.put(id, FirestoreGlucoseMapper.bucketData(uid, source, bucketStart, plan.records(), now, write));
        }
        plan.changedOthers().forEach((start, records) -> pending.put(otherIds.get(start),
                FirestoreGlucoseMapper.bucketData(uid, source, start, records, now, write)));
        pending.forEach((documentId, document) -> {
            if (FirestoreDocumentSizes.document(collection, documentId, document) > GlucoseBuckets.MAX_DOCUMENT_BYTES) {
                throw new FirestorePersistenceException("Glucose bucket would exceed its size limit.");
            }
        });
        documents.putAll(pending);
        writes += pending.size();
        return new BucketWrite(plan.outcomes(), !pending.isEmpty());
    }

    private <T extends CanonicalRecord<T>> List<T> find(Map<String, Map<String, Object>> documents, String uid,
            GlucoseSource source, Instant from, Instant to,
            BiFunction<Map<String, Object>, GlucoseSource, List<T>> read) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        GlucoseBuckets.checkReadRange(from, to);
        List<T> records = new ArrayList<>();
        for (Instant start : GlucoseBuckets.startsOverlapping(from, to)) {
            documentReads++;
            Map<String, Object> data = documents.get(GlucoseBuckets.documentId(uid, source, start));
            if (data == null || !FirestoreGlucoseMapper.ownedBy(data, uid, source)) {
                continue;
            }
            for (T record : read.apply(data, source)) {
                if (!record.time().isBefore(from) && record.time().isBefore(to)) {
                    records.add(record);
                }
            }
        }
        return BucketMerger.latestPerKey(records);
    }
}
