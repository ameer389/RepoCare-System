package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toDouble;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;
import static com.repocare.backend.firebase.repository.FirestoreValues.await;
import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;
import static com.repocare.backend.firebase.repository.FirestoreValues.toDoubleMap;
import static com.repocare.backend.firebase.repository.FirestoreValues.toLong;
import static com.repocare.backend.firebase.repository.FirestoreValues.toMap;
import static com.repocare.backend.firebase.repository.FirestoreValues.toStringMap;

import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.WriteBatch;
import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.document.HealthSessionDocument;
import com.repocare.backend.firebase.document.HealthSessionDocument.Stage;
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
public class FirestoreHealthSessionRepository implements HealthSessionRepository {

    static final String COLLECTION_NAME = "healthSessions";

    private final Firestore firestore;

    public FirestoreHealthSessionRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public void replaceSessions(String uid, String source, String sessionType, Instant windowStart, Instant windowEnd,
            List<HealthSessionDocument> sessions) {
        Set<String> keep = new HashSet<>();
        List<Consumer<WriteBatch>> operations = new ArrayList<>();
        for (HealthSessionDocument session : sessions) {
            if (!uid.equals(session.uid())) {
                throw new IllegalArgumentException("Session belongs to a different user.");
            }
            keep.add(session.documentId());
            Map<String, Object> data = toData(session);
            operations.add(batch -> batch.set(collection().document(session.documentId()), data));
        }
        List<QueryDocumentSnapshot> existing = await(scope(uid, source, sessionType)
                .whereGreaterThanOrEqualTo("startTime", timestamp(windowStart))
                .whereLessThan("startTime", timestamp(windowEnd))
                .select("startTime")
                .get(), "Failed to read health sessions.").getDocuments();
        for (QueryDocumentSnapshot document : existing) {
            if (!keep.contains(document.getId())) {
                operations.add(batch -> batch.delete(document.getReference()));
            }
        }
        FirestoreBatches.commit(firestore, operations, 200, "Failed to write health sessions.");
    }

    @Override
    public List<HealthSessionDocument> find(String uid, String source, String sessionType, Instant from, Instant to) {
        return await(scope(uid, source, sessionType)
                .whereGreaterThanOrEqualTo("startTime", timestamp(from))
                .whereLessThan("startTime", timestamp(to))
                .orderBy("startTime", Query.Direction.DESCENDING)
                .get(), "Failed to read health sessions.").getDocuments().stream()
                .map(this::toDocument)
                .filter(session -> uid.equals(session.uid()))
                .sorted(Comparator.comparing(HealthSessionDocument::startTime).reversed())
                .toList();
    }

    @Override
    public int deleteBySource(String uid, String source, int limit) {
        return FirestoreBatches.deleteBySource(firestore, collection(), uid, source, limit,
                "Failed to delete health sessions.");
    }

    private Query scope(String uid, String source, String sessionType) {
        return collection().whereEqualTo("uid", uid).whereEqualTo("source", source)
                .whereEqualTo("sessionType", sessionType);
    }

    private CollectionReference collection() {
        return firestore.collection(COLLECTION_NAME);
    }

    static Map<String, Object> toData(HealthSessionDocument session) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", session.uid());
        data.put("source", session.source());
        data.put("sessionType", session.sessionType());
        data.put("externalId", session.externalId());
        data.put("origin", session.origin());
        data.put("startTime", timestamp(session.startTime()));
        data.put("endTime", timestamp(session.endTime()));
        data.put("utcOffset", session.utcOffset());
        data.put("durationMinutes", session.durationMinutes());
        data.put("providerUpdatedAt", timestamp(session.providerUpdatedAt()));
        data.put("summary", session.summary());
        data.put("labels", session.labels());
        List<Map<String, Object>> stages = new ArrayList<>();
        for (Stage stage : session.stages()) {
            stages.add(Map.of("stage", stage.stage(), "startOffsetSeconds", stage.startOffsetSeconds(),
                    "durationSeconds", stage.durationSeconds()));
        }
        data.put("stages", stages);
        if (session.provenance() != null) {
            Map<String, Object> provenance = new LinkedHashMap<>();
            provenance.put("platform", session.provenance().platform());
            provenance.put("deviceDisplayName", session.provenance().deviceDisplayName());
            provenance.put("recordingMethod", session.provenance().recordingMethod());
            data.put("provenance", provenance);
        }
        data.put("syncedAt", timestamp(session.syncedAt()));
        data.put("schemaVersion", session.schemaVersion());
        return data;
    }

    private HealthSessionDocument toDocument(DocumentSnapshot snapshot) {
        Map<String, Object> data = snapshot.getData() == null ? Map.of() : snapshot.getData();
        List<Stage> stages = new ArrayList<>();
        Object rawStages = data.get("stages");
        if (rawStages instanceof List<?> list) {
            for (Object item : list) {
                Map<String, Object> stage = toMap(item);
                Long start = toLong(stage.get("startOffsetSeconds"));
                Long duration = toLong(stage.get("durationSeconds"));
                stages.add(new Stage(toStringValue(stage.get("stage")), start == null ? 0 : start,
                        duration == null ? 0 : duration));
            }
        }
        Map<String, Object> provenance = toMap(data.get("provenance"));
        Long schemaVersion = toLong(data.get("schemaVersion"));
        return new HealthSessionDocument(
                snapshot.getId(),
                toStringValue(data.get("uid")),
                toStringValue(data.get("source")),
                toStringValue(data.get("sessionType")),
                toStringValue(data.get("externalId")),
                toStringValue(data.get("origin")),
                toInstant(data.get("startTime")),
                toInstant(data.get("endTime")),
                toStringValue(data.get("utcOffset")),
                toDouble(data.get("durationMinutes")),
                toInstant(data.get("providerUpdatedAt")),
                toDoubleMap(data.get("summary")),
                toStringMap(data.get("labels")),
                stages,
                provenance.isEmpty() ? null : new DataProvenance(toStringValue(provenance.get("platform")),
                        toStringValue(provenance.get("deviceDisplayName")),
                        toStringValue(provenance.get("recordingMethod"))),
                toInstant(data.get("syncedAt")),
                schemaVersion == null ? 0 : schemaVersion.intValue());
    }
}
