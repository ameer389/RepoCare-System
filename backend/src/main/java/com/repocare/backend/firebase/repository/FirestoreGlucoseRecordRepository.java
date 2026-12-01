package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreValues.await;

import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.Transaction;
import com.repocare.backend.glucose.ingest.BucketMerger;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.model.CanonicalRecord;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/**
 * Firestore storage for canonical glucose readings and treatments.
 *
 * <p>A merge is ONE transaction: it reads the target bucket, finds (through the indexed {@code recordKeyTokens}
 * array) every other bucket of the same user and source where an incoming source-id record is currently active, plans
 * the merge, and writes the target plus any bucket whose old copy became superseded history. Because the lookup is a
 * transactional read, a concurrent revision of the same record forces a retry instead of leaving two active copies.
 *
 * <p>Reads fetch exactly the bucket documents of the requested range by ID ({@code getAll}), so they are bounded,
 * ordered by construction, and need no composite index.
 */
@Repository
public class FirestoreGlucoseRecordRepository implements GlucoseRecordRepository {

    static final String READINGS = "glucoseReadings";
    static final String TREATMENTS = "glucoseTreatments";
    /** {@code array-contains-any} accepts at most 30 values per query. */
    private static final int LOOKUP_CHUNK = 30;
    /** Other buckets one merge may rewrite; keeps a transaction far under Firestore's 500-write limit. */
    static final int MAX_OTHER_BUCKETS = 100;

    private final Firestore firestore;
    private final Duration timeout;

    /**
     * @param timeout deadline of every Firestore call, so a stalled call never blocks synchronization indefinitely
     */
    public FirestoreGlucoseRecordRepository(Firestore firestore,
            @Value("${repocare.glucose.firestore-timeout:20s}") Duration timeout) {
        this.firestore = firestore;
        this.timeout = timeout;
    }

    @Override
    public BucketWrite mergeReadings(String uid, GlucoseSource source, Instant bucketStart,
            List<GlucoseReading> incoming, Instant now, GlucoseWriteFence fence) {
        BucketMerger.Limits<GlucoseReading> limits = limits(uid, FirestoreGlucoseMapper::readingData);
        return merge(READINGS, uid, source, bucketStart, incoming, FirestoreGlucoseMapper::readings,
                FirestoreGlucoseMapper::readingData, now, fence,
                (stored, others) -> BucketMerger.mergeReadings(stored, others, incoming, now, limits),
                "Failed to merge glucose readings.");
    }

    @Override
    public BucketWrite mergeTreatments(String uid, GlucoseSource source, Instant bucketStart,
            List<TreatmentEvent> incoming, Instant now, GlucoseWriteFence fence) {
        BucketMerger.Limits<TreatmentEvent> limits = limits(uid, FirestoreGlucoseMapper::treatmentData);
        return merge(TREATMENTS, uid, source, bucketStart, incoming, FirestoreGlucoseMapper::treatments,
                FirestoreGlucoseMapper::treatmentData, now, fence,
                (stored, others) -> BucketMerger.mergeTreatments(stored, others, incoming, now, limits),
                "Failed to merge glucose treatments.");
    }

    @Override
    public List<GlucoseReading> findReadings(String uid, GlucoseSource source, Instant from, Instant to) {
        return find(READINGS, uid, source, from, to, FirestoreGlucoseMapper::readings, "Failed to read glucose.");
    }

    @Override
    public List<TreatmentEvent> findTreatments(String uid, GlucoseSource source, Instant from, Instant to) {
        return find(TREATMENTS, uid, source, from, to, FirestoreGlucoseMapper::treatments,
                "Failed to read glucose treatments.");
    }

    /** The per-bucket record-count cap and byte budget, measured on exactly what is written. */
    static <T extends CanonicalRecord<T>> BucketMerger.Limits<T> limits(String uid,
            Function<T, Map<String, Object>> write) {
        return new BucketMerger.Limits<>(GlucoseBuckets.MAX_RECORDS, GlucoseBuckets.MAX_RECORD_BYTES,
                record -> FirestoreGlucoseMapper.recordBytes(uid, record, write));
    }

    private <T extends CanonicalRecord<T>> BucketWrite merge(String collectionName, String uid, GlucoseSource source,
            Instant bucketStart, List<T> incoming, BiFunction<Map<String, Object>, GlucoseSource, List<T>> read,
            Function<T, Map<String, Object>> write, Instant now, GlucoseWriteFence fence,
            BiFunction<List<T>, Map<Instant, List<T>>, BucketMerger.Plan<T>> planner, String failureMessage) {
        checkUid(uid);
        if (!GlucoseBuckets.isBucketStart(bucketStart)) {
            throw new IllegalArgumentException("bucketStart must be a bucket boundary.");
        }
        for (T record : incoming) {
            if (!GlucoseBuckets.start(record.time()).equals(bucketStart)) {
                throw new IllegalArgumentException("Every record must fall inside the bucket.");
            }
        }
        CollectionReference collection = firestore.collection(collectionName);
        String targetId = GlucoseBuckets.documentId(uid, source, bucketStart);
        DocumentReference target = collection.document(targetId);
        return fenced(() -> await(firestore.runTransaction(transaction -> {
            // Every read precedes every write, as Firestore transactions require.
            if (fence != null) {
                fence.verify(firestore, transaction, uid);
            }
            DocumentSnapshot snapshot = transaction.get(target).get();
            List<T> stored = List.of();
            if (snapshot.exists()) {
                Map<String, Object> data = snapshot.getData() == null ? Map.of() : snapshot.getData();
                if (!FirestoreGlucoseMapper.ownedBy(data, uid, source)) {
                    // Never merge into (or overwrite) a document that is not this user's bucket for this source.
                    throw new IllegalStateException("Glucose bucket ownership mismatch.");
                }
                stored = read.apply(data, source);
            }
            Map<Instant, List<T>> others = new TreeMap<>();
            Map<Instant, DocumentReference> otherReferences = new TreeMap<>();
            locate(transaction, collection, uid, source, targetId, BucketMerger.keysToLocate(stored, incoming), read,
                    others, otherReferences);
            BucketMerger.Plan<T> plan = planner.apply(stored, others);
            List<Runnable> writes = new ArrayList<>();
            if (plan.changed()) {
                writes.add(prepare(transaction, collectionName, target, uid, source, bucketStart, plan.records(), now,
                        write));
            }
            for (Map.Entry<Instant, List<T>> other : plan.changedOthers().entrySet()) {
                writes.add(prepare(transaction, collectionName, otherReferences.get(other.getKey()), uid, source,
                        other.getKey(), other.getValue(), now, write));
            }
            writes.forEach(Runnable::run);
            return new BucketWrite(plan.outcomes(), !writes.isEmpty());
        }), timeout, failureMessage));
    }

    /** Surfaces a rejected fence as itself rather than as a storage failure. */
    static <R> R fenced(java.util.function.Supplier<R> call) {
        try {
            return call.get();
        } catch (FirestorePersistenceException failure) {
            ProviderSyncLease.LeaseNotHeldException rejected = GlucoseWriteFence.rejection(failure);
            if (rejected != null) {
                throw rejected;
            }
            throw failure;
        }
    }

    /** Fills {@code others} with the buckets (other than the target) where any of {@code keys} is active. */
    private <T extends CanonicalRecord<T>> void locate(Transaction transaction, CollectionReference collection,
            String uid, GlucoseSource source, String targetId, List<String> keys,
            BiFunction<Map<String, Object>, GlucoseSource, List<T>> read, Map<Instant, List<T>> others,
            Map<Instant, DocumentReference> references) throws Exception {
        for (int from = 0; from < keys.size(); from += LOOKUP_CHUNK) {
            List<String> tokens = keys.subList(from, Math.min(from + LOOKUP_CHUNK, keys.size())).stream()
                    .map(key -> FirestoreGlucoseMapper.token(uid, key)).toList();
            for (QueryDocumentSnapshot document : transaction.get(collection.whereArrayContainsAny(
                    FirestoreGlucoseMapper.RECORD_KEY_TOKENS, tokens)).get().getDocuments()) {
                Map<String, Object> data = document.getData();
                Instant start = FirestoreDocumentMapper.toInstant(data.get("bucketStart"));
                if (document.getId().equals(targetId) || !FirestoreGlucoseMapper.ownedBy(data, uid, source)
                        || !GlucoseBuckets.isBucketStart(start)
                        || !document.getId().equals(GlucoseBuckets.documentId(uid, source, start))) {
                    continue;
                }
                if (others.putIfAbsent(start, read.apply(data, source)) == null) {
                    references.put(start, document.getReference());
                }
            }
        }
        if (others.size() > MAX_OTHER_BUCKETS) {
            throw new IllegalStateException("Too many buckets in one merge.");
        }
    }

    /** Builds the document and checks it fits the size limit BEFORE any write of this transaction is issued. */
    private static <T extends CanonicalRecord<T>> Runnable prepare(Transaction transaction, String collection,
            DocumentReference reference, String uid, GlucoseSource source, Instant bucketStart, List<T> records,
            Instant now, Function<T, Map<String, Object>> write) {
        Map<String, Object> data = FirestoreGlucoseMapper.bucketData(uid, source, bucketStart, records, now, write);
        if (FirestoreDocumentSizes.document(collection, reference.getId(), data) > GlucoseBuckets.MAX_DOCUMENT_BYTES) {
            throw new IllegalStateException("Glucose bucket would exceed its size limit.");
        }
        return () -> transaction.set(reference, data);
    }

    private <T extends CanonicalRecord<T>> List<T> find(String collection, String uid, GlucoseSource source,
            Instant from, Instant to, BiFunction<Map<String, Object>, GlucoseSource, List<T>> read,
            String failureMessage) {
        checkUid(uid);
        GlucoseBuckets.checkReadRange(from, to);
        DocumentReference[] references = GlucoseBuckets.startsOverlapping(from, to).stream()
                .map(start -> firestore.collection(collection).document(GlucoseBuckets.documentId(uid, source, start)))
                .toArray(DocumentReference[]::new);
        List<T> records = new ArrayList<>();
        for (DocumentSnapshot snapshot : await(firestore.getAll(references), timeout, failureMessage)) {
            if (!snapshot.exists() || snapshot.getData() == null
                    || !FirestoreGlucoseMapper.ownedBy(snapshot.getData(), uid, source)) {
                continue;
            }
            for (T record : read.apply(snapshot.getData(), source)) {
                if (!record.time().isBefore(from) && record.time().isBefore(to)) {
                    records.add(record);
                }
            }
        }
        return BucketMerger.latestPerKey(records);
    }

    static void checkUid(String uid) {
        if (!FirestoreDocumentIds.isDirectDocumentId(uid)) {
            throw new IllegalArgumentException("Invalid user id.");
        }
    }
}
