package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.glucose.ingest.CheckpointAdvance;
import com.repocare.backend.glucose.ingest.CheckpointStatus;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.RunSummary;
import com.repocare.backend.glucose.model.GlucoseSource;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Test double for {@link GlucoseSourceRepository}; stores mapper output and applies the real run rules. */
public class InMemoryGlucoseSourceRepository implements GlucoseSourceRepository {

    public final Map<String, Map<String, Object>> documents = new LinkedHashMap<>();
    public boolean failRecordRun;
    /** Decides whether a fence still holds; shared with the record double in fencing tests. */
    public java.util.function.Predicate<GlucoseWriteFence> fenceHolds = fence -> true;

    @Override
    public Optional<GlucoseSourceDocument> find(String uid, GlucoseSource source) {
        Map<String, Object> data = documents.get(uid + "_" + source.key());
        return data == null ? Optional.empty() : Optional.ofNullable(FirestoreGlucoseMapper.source(data))
                .filter(document -> uid.equals(document.uid()));
    }

    @Override
    public List<GlucoseSourceDocument> findAll(String uid) {
        List<GlucoseSourceDocument> result = new ArrayList<>();
        for (Map<String, Object> data : documents.values()) {
            GlucoseSourceDocument document = FirestoreGlucoseMapper.source(data);
            if (document != null && uid.equals(document.uid())) {
                result.add(document);
            }
        }
        return result;
    }

    @Override
    public CheckpointStatus recordRun(String uid, GlucoseSource source, GlucoseCollection collection, RunSummary run,
            CheckpointAdvance advance, Instant now, GlucoseWriteFence fence) {
        if (fence != null && !fenceHolds.test(fence)) {
            throw new ProviderSyncLease.LeaseNotHeldException();
        }
        if (failRecordRun) {
            throw new FirestorePersistenceException("Injected run summary failure.");
        }
        GlucoseSourceDocument current = find(uid, source).orElseGet(() -> GlucoseSourceDocument.empty(uid, source,
                now));
        GlucoseSourceDocument.Applied applied = current.withRun(collection, run, advance, now);
        documents.put(uid + "_" + source.key(), FirestoreGlucoseMapper.sourceData(applied.document()));
        return applied.checkpoint();
    }
}
