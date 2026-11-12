package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toDouble;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toLocalDate;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;
import static com.repocare.backend.firebase.repository.FirestoreValues.await;
import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;
import static com.repocare.backend.firebase.repository.FirestoreValues.toBoolean;
import static com.repocare.backend.firebase.repository.FirestoreValues.toDoubleMap;
import static com.repocare.backend.firebase.repository.FirestoreValues.toLong;
import static com.repocare.backend.firebase.repository.FirestoreValues.toStringMap;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.WriteBatch;
import com.repocare.backend.firebase.document.DailyMetricDocument;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreDailyMetricRepository implements DailyMetricRepository {

    static final String COLLECTION_NAME = "healthDailyMetrics";

    private final Firestore firestore;

    public FirestoreDailyMetricRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void upsertAll(List<DailyMetricDocument> metrics) {
        FirestoreBatches.commit(firestore, metrics.stream()
                .<Consumer<WriteBatch>>map(metric -> {
                    Map<String, Object> data = toData(metric);
                    return batch -> batch.set(firestore.collection(COLLECTION_NAME).document(metric.documentId()), data);
                })
                .toList(), 400, "Failed to write daily health metrics.");
    }

    @Override
    public List<DailyMetricDocument> find(String uid, String source, String metric, LocalDate from,
            LocalDate toInclusive) {
        return await(firestore.collection(COLLECTION_NAME)
                .whereEqualTo("uid", uid)
                .whereEqualTo("source", source)
                .whereEqualTo("metric", metric)
                .whereGreaterThanOrEqualTo("date", from.toString())
                .whereLessThanOrEqualTo("date", toInclusive.toString())
                .orderBy("date")
                .get(), "Failed to read daily health metrics.").getDocuments().stream()
                .map(this::toDocument)
                .filter(document -> uid.equals(document.uid()))
                .sorted(Comparator.comparing(DailyMetricDocument::date))
                .toList();
    }

    @Override
    public int deleteBySource(String uid, String source, int limit) {
        return FirestoreBatches.deleteBySource(firestore, firestore.collection(COLLECTION_NAME), uid, source, limit,
                "Failed to delete daily health metrics.");
    }

    static Map<String, Object> toData(DailyMetricDocument metric) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", metric.uid());
        data.put("source", metric.source());
        data.put("metric", metric.metric());
        data.put("date", metric.date().toString());
        data.put("utcOffset", metric.utcOffset());
        data.put("origin", metric.origin());
        data.put("value", metric.value());
        data.put("unit", metric.unit());
        data.put("values", metric.values());
        data.put("labels", metric.labels());
        data.put("isFinal", metric.isFinal());
        data.put("syncedAt", timestamp(metric.syncedAt()));
        data.put("schemaVersion", metric.schemaVersion());
        return data;
    }

    private DailyMetricDocument toDocument(DocumentSnapshot snapshot) {
        Map<String, Object> data = snapshot.getData() == null ? Map.of() : snapshot.getData();
        Long schemaVersion = toLong(data.get("schemaVersion"));
        return new DailyMetricDocument(
                snapshot.getId(),
                toStringValue(data.get("uid")),
                toStringValue(data.get("source")),
                toStringValue(data.get("metric")),
                toLocalDate(data.get("date")),
                toStringValue(data.get("utcOffset")),
                toStringValue(data.get("origin")),
                toDouble(data.get("value")),
                toStringValue(data.get("unit")),
                toDoubleMap(data.get("values")),
                toStringMap(data.get("labels")),
                toBoolean(data.get("isFinal")),
                toInstant(data.get("syncedAt")),
                schemaVersion == null ? 0 : schemaVersion.intValue());
    }
}
