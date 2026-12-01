package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreValues.await;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.glucose.ingest.CheckpointAdvance;
import com.repocare.backend.glucose.ingest.CheckpointStatus;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.RunSummary;
import com.repocare.backend.glucose.model.GlucoseSource;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** Firestore storage for {@code glucoseSources}: one document per user and source, updated transactionally. */
@Repository
public class FirestoreGlucoseSourceRepository implements GlucoseSourceRepository {

    static final String COLLECTION = "glucoseSources";
    /** A user has a handful of sources; the bound only guards against runaway data. */
    private static final int MAX_SOURCES = 50;

    private final Firestore firestore;
    private final Duration timeout;

    public FirestoreGlucoseSourceRepository(Firestore firestore,
            @Value("${repocare.glucose.firestore-timeout:20s}") Duration timeout) {
        this.firestore = firestore;
        this.timeout = timeout;
    }

    @Override
    public Optional<GlucoseSourceDocument> find(String uid, GlucoseSource source) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        DocumentSnapshot snapshot = await(reference(uid, source).get(), timeout, "Failed to read glucose source.");
        return Optional.ofNullable(owned(snapshot, uid, source));
    }

    @Override
    public List<GlucoseSourceDocument> findAll(String uid) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        List<GlucoseSourceDocument> sources = new ArrayList<>();
        for (QueryDocumentSnapshot snapshot : await(firestore.collection(COLLECTION).whereEqualTo("uid", uid)
                .limit(MAX_SOURCES).get(), timeout, "Failed to read glucose sources.").getDocuments()) {
            GlucoseSourceDocument document = FirestoreGlucoseMapper.source(snapshot.getData());
            if (document != null && uid.equals(document.uid())) {
                sources.add(document);
            }
        }
        sources.sort(Comparator.comparing(document -> document.source().key()));
        return sources;
    }

    @Override
    public CheckpointStatus recordRun(String uid, GlucoseSource source, GlucoseCollection collection, RunSummary run,
            CheckpointAdvance advance, Instant now, GlucoseWriteFence fence) {
        FirestoreGlucoseRecordRepository.checkUid(uid);
        DocumentReference reference = reference(uid, source);
        return FirestoreGlucoseRecordRepository.fenced(() -> await(firestore.runTransaction(transaction -> {
            if (fence != null) {
                fence.verify(firestore, transaction, uid);
            }
            DocumentSnapshot snapshot = transaction.get(reference).get();
            GlucoseSourceDocument current;
            if (snapshot.exists()) {
                current = owned(snapshot, uid, source);
                if (current == null) {
                    throw new IllegalStateException("Glucose source ownership mismatch.");
                }
            } else {
                current = GlucoseSourceDocument.empty(uid, source, now);
            }
            GlucoseSourceDocument.Applied applied = current.withRun(collection, run, advance, now);
            transaction.set(reference, FirestoreGlucoseMapper.sourceData(applied.document()));
            return applied.checkpoint();
        }), timeout, "Failed to record glucose ingestion run."));
    }

    private DocumentReference reference(String uid, GlucoseSource source) {
        return firestore.collection(COLLECTION).document(uid + "_" + source.key());
    }

    private static GlucoseSourceDocument owned(DocumentSnapshot snapshot, String uid, GlucoseSource source) {
        if (!snapshot.exists() || snapshot.getData() == null) {
            return null;
        }
        GlucoseSourceDocument document = FirestoreGlucoseMapper.source(snapshot.getData());
        return document != null && uid.equals(document.uid()) && source.equals(document.source()) ? document : null;
    }
}
