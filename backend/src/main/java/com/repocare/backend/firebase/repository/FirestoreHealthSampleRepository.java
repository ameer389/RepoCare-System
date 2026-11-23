package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toDouble;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;
import static com.repocare.backend.firebase.repository.FirestoreValues.await;
import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;
import static com.repocare.backend.firebase.repository.FirestoreValues.toDoubleList;
import static com.repocare.backend.firebase.repository.FirestoreValues.toLong;
import static com.repocare.backend.firebase.repository.FirestoreValues.toLongList;
import static com.repocare.backend.firebase.repository.FirestoreValues.toMap;
import static com.repocare.backend.firebase.repository.FirestoreValues.toStringList;

import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.WriteBatch;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument.LatestTrend;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreHealthSampleRepository implements HealthSampleRepository {

    static final String COLLECTION_NAME = "healthSamples";
    /** A full 1-hour heart-rate bucket is ~60–70 KB; 50 per batch stays far under the 10 MiB request limit. */
    private static final int WRITE_BATCH_SIZE = 50;
    private static final Duration MAX_BUCKET_SIZE = Duration.ofDays(1);
    /** Upper bound on parts read per merge (a day of 5-minute glucose is 288 points: one part). */
    private static final int MAX_MERGE_PARTS = 20;
    private static final String[] SUMMARY_FIELDS = {"uid", "source", "dataType", "unit", "origin", "bucketStart",
            "bucketEnd", "bucketSize", "utcOffset", "part", "pointCount", "min", "max", "avg", "sum", "syncedAt",
            "schemaVersion"};

    private final Firestore firestore;

    public FirestoreHealthSampleRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void replaceBuckets(String uid, String source, String dataType, Instant windowStart, Instant windowEnd,
            List<HealthSampleBucketDocument> buckets) {
        Set<String> keep = new HashSet<>();
        List<Consumer<WriteBatch>> operations = new ArrayList<>();
        for (HealthSampleBucketDocument bucket : buckets) {
            if (!uid.equals(bucket.uid())) {
                throw new IllegalArgumentException("Bucket belongs to a different user.");
            }
            keep.add(bucket.documentId());
            Map<String, Object> data = toData(bucket);
            operations.add(batch -> batch.set(collection().document(bucket.documentId()), data));
        }
        List<QueryDocumentSnapshot> existing = await(scope(uid, source, dataType)
                .whereGreaterThanOrEqualTo("bucketStart", timestamp(windowStart))
                .whereLessThan("bucketStart", timestamp(windowEnd))
                .select("part")
                .get(), "Failed to read health sample buckets.").getDocuments();
        for (QueryDocumentSnapshot document : existing) {
            if (!keep.contains(document.getId())) {
                operations.add(batch -> batch.delete(document.getReference()));
            }
        }
        FirestoreBatches.commit(firestore, operations, WRITE_BATCH_SIZE, "Failed to write health sample buckets.");
    }

    @Override
    public HealthSampleMerge.Result mergeSamples(HealthSampleMerge merge) {
        HealthSampleMerger.validate(merge);
        return await(firestore.runTransaction(transaction -> {
            // Every read precedes every write, as Firestore transactions require: all existing parts of the bucket.
            List<HealthSampleBucketDocument> stored = new ArrayList<>();
            for (int part = 1; part <= MAX_MERGE_PARTS; part++) {
                DocumentSnapshot snapshot = transaction.get(
                        collection().document(HealthSampleMerger.partId(merge.documentId(), part))).get();
                if (!snapshot.exists()) {
                    break;
                }
                stored.add(toDocument(snapshot));
            }
            HealthSampleMerger.Plan plan = HealthSampleMerger.plan(merge, stored);
            for (HealthSampleBucketDocument bucket : plan.writes()) {
                transaction.set(collection().document(bucket.documentId()), toData(bucket));
            }
            for (String partId : plan.deletes()) {
                transaction.delete(collection().document(partId));
            }
            return plan.result();
        }), "Failed to merge health samples.");
    }

    @Override
    public HealthSampleMerge.Result mergeSamplesUnderLease(HealthSampleMerge merge, ProviderSyncLease.Guard guard) {
        HealthSampleMerger.validate(merge);
        DocumentReference connection =
                FirestoreProviderConnectionRepository.connectionReference(firestore, merge.uid(), guard.provider());
        try {
            return guardedMerge(merge, guard, connection);
        } catch (FirestorePersistenceException failure) {
            // The SDK delivers an exception thrown inside the transaction as the failed future's cause; surface a
            // rejected lease as such rather than as a storage error.
            for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof ProviderSyncLease.LeaseNotHeldException leaseLost) {
                    throw leaseLost;
                }
            }
            throw failure;
        }
    }

    private HealthSampleMerge.Result guardedMerge(HealthSampleMerge merge, ProviderSyncLease.Guard guard,
            DocumentReference connection) {
        return await(firestore.runTransaction(transaction -> {
            // Read the lease INSIDE this transaction (before any write). Firestore tracks this read: if the connection
            // document changes before commit (disconnect, reconnect, takeover), the transaction is retried and this
            // check runs again against the new state, so a stale worker can never commit.
            DocumentSnapshot lease = transaction.get(connection).get();
            if (!FirestoreProviderConnectionRepository.leaseValid(lease, merge.uid(), guard)) {
                throw new ProviderSyncLease.LeaseNotHeldException();
            }
            List<HealthSampleBucketDocument> stored = new ArrayList<>();
            for (int part = 1; part <= MAX_MERGE_PARTS; part++) {
                DocumentSnapshot snapshot = transaction.get(
                        collection().document(HealthSampleMerger.partId(merge.documentId(), part))).get();
                if (!snapshot.exists()) {
                    break;
                }
                stored.add(toDocument(snapshot));
            }
            HealthSampleMerger.Plan plan = HealthSampleMerger.plan(merge, stored);
            for (HealthSampleBucketDocument bucket : plan.writes()) {
                transaction.set(collection().document(bucket.documentId()), toData(bucket));
            }
            for (String partId : plan.deletes()) {
                transaction.delete(collection().document(partId));
            }
            return plan.result();
        }), "Failed to merge health samples.");
    }

    @Override
    public List<HealthSampleBucketDocument> findBuckets(String uid, String source, String dataType, Instant from,
            Instant to, boolean summariesOnly) {
        Query query = scope(uid, source, dataType)
                .whereGreaterThanOrEqualTo("bucketStart", timestamp(from.minus(MAX_BUCKET_SIZE)))
                .whereLessThan("bucketStart", timestamp(to))
                .orderBy("bucketStart");
        if (summariesOnly) {
            query = query.select(SUMMARY_FIELDS);
        }
        return await(query.get(), "Failed to read health samples.").getDocuments().stream()
                .map(this::toDocument)
                .filter(bucket -> uid.equals(bucket.uid()))
                .filter(bucket -> bucket.bucketEnd() == null || bucket.bucketEnd().isAfter(from))
                .sorted(Comparator.comparing(HealthSampleBucketDocument::bucketStart)
                        .thenComparingInt(HealthSampleBucketDocument::part))
                .toList();
    }

    @Override
    public int deleteBySource(String uid, String source, int limit) {
        return FirestoreBatches.deleteBySource(firestore, collection(), uid, source, limit,
                "Failed to delete health samples.");
    }

    private Query scope(String uid, String source, String dataType) {
        return collection().whereEqualTo("uid", uid).whereEqualTo("source", source).whereEqualTo("dataType", dataType);
    }

    private CollectionReference collection() {
        return firestore.collection(COLLECTION_NAME);
    }

    static Map<String, Object> toData(HealthSampleBucketDocument bucket) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", bucket.uid());
        data.put("source", bucket.source());
        data.put("dataType", bucket.dataType());
        data.put("unit", bucket.unit());
        data.put("origin", bucket.origin());
        data.put("bucketStart", timestamp(bucket.bucketStart()));
        data.put("bucketEnd", timestamp(bucket.bucketEnd()));
        data.put("bucketSize", bucket.bucketSize());
        data.put("utcOffset", bucket.utcOffset());
        data.put("part", bucket.part());
        data.put("t", bucket.offsetsSeconds());
        data.put("v", bucket.values());
        if (bucket.durationsSeconds() != null) {
            data.put("d", bucket.durationsSeconds());
        }
        if (bucket.origins() != null) {
            data.put("o", bucket.origins());
        }
        data.put("pointCount", bucket.pointCount());
        data.put("min", bucket.min());
        data.put("max", bucket.max());
        data.put("avg", bucket.avg());
        data.put("sum", bucket.sum());
        List<Map<String, Object>> provenance = new ArrayList<>();
        for (DataProvenance item : bucket.provenance()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("platform", item.platform());
            entry.put("deviceDisplayName", item.deviceDisplayName());
            entry.put("recordingMethod", item.recordingMethod());
            provenance.add(entry);
        }
        data.put("provenance", provenance);
        data.put("syncedAt", timestamp(bucket.syncedAt()));
        data.put("schemaVersion", bucket.schemaVersion());
        if (bucket.latestTrend() != null) {
            // Only providers that report a trend write it, so other buckets keep their exact shape.
            Map<String, Object> trend = new LinkedHashMap<>();
            trend.put("recordedAt", timestamp(bucket.latestTrend().recordedAt()));
            trend.put("direction", bucket.latestTrend().direction());
            data.put("latestTrend", trend);
        }
        return data;
    }

    private HealthSampleBucketDocument toDocument(DocumentSnapshot snapshot) {
        Map<String, Object> data = snapshot.getData() == null ? Map.of() : snapshot.getData();
        List<DataProvenance> provenance = new ArrayList<>();
        Object rawProvenance = data.get("provenance");
        if (rawProvenance instanceof List<?> list) {
            for (Object item : list) {
                Map<String, Object> entry = toMap(item);
                provenance.add(new DataProvenance(toStringValue(entry.get("platform")),
                        toStringValue(entry.get("deviceDisplayName")), toStringValue(entry.get("recordingMethod"))));
            }
        }
        Long part = toLong(data.get("part"));
        Long pointCount = toLong(data.get("pointCount"));
        Long schemaVersion = toLong(data.get("schemaVersion"));
        Map<String, Object> rawTrend = toMap(data.get("latestTrend"));
        Instant trendAt = toInstant(rawTrend.get("recordedAt"));
        String trendDirection = toStringValue(rawTrend.get("direction"));
        LatestTrend latestTrend = trendAt == null || trendDirection == null ? null
                : new LatestTrend(trendAt, trendDirection);
        return new HealthSampleBucketDocument(
                snapshot.getId(),
                toStringValue(data.get("uid")),
                toStringValue(data.get("source")),
                toStringValue(data.get("dataType")),
                toStringValue(data.get("unit")),
                toStringValue(data.get("origin")),
                toInstant(data.get("bucketStart")),
                toInstant(data.get("bucketEnd")),
                toStringValue(data.get("bucketSize")),
                toStringValue(data.get("utcOffset")),
                part == null ? 1 : part.intValue(),
                toLongList(data.get("t")),
                toDoubleList(data.get("v")),
                data.containsKey("d") ? toLongList(data.get("d")) : null,
                data.containsKey("o") ? toStringList(data.get("o")) : null,
                pointCount == null ? 0 : pointCount,
                toDouble(data.get("min")),
                toDouble(data.get("max")),
                toDouble(data.get("avg")),
                toDouble(data.get("sum")),
                provenance,
                toInstant(data.get("syncedAt")),
                schemaVersion == null ? 0 : schemaVersion.intValue(),
                latestTrend);
    }
}
