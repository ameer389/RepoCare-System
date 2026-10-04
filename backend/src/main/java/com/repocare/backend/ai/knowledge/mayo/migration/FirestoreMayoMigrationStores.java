package com.repocare.backend.ai.knowledge.mayo.migration;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldPath;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.VectorValue;
import com.google.cloud.firestore.WriteBatch;
import com.google.api.gax.rpc.ApiException;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocumentMapper;
import java.time.Instant;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Fixed-identity Firestore adapters. No constructor accepts an arbitrary source or target collection. */
public final class FirestoreMayoMigrationStores {
    private static final String LEDGER_COLLECTION = "mayoCorpusMigrationBuilds";
    private static final String LEDGER_DOCUMENT = "mayoKnowledgeChunks_r2";
    public static final Duration DEFAULT_OPERATION_TIMEOUT = Duration.ofSeconds(30);

    private FirestoreMayoMigrationStores() { }

    public static MayoBlueGreenMigration.SourceCorpusReader source(Firestore firestore) {
        return source(firestore, DEFAULT_OPERATION_TIMEOUT);
    }

    public static MayoBlueGreenMigration.SourceCorpusReader source(Firestore firestore, Duration timeout) {
        return new Source(firestore, validateTimeout(timeout));
    }

    public static MayoBlueGreenMigration.TargetCorpusStore target(Firestore firestore) {
        return target(firestore, DEFAULT_OPERATION_TIMEOUT);
    }

    public static MayoBlueGreenMigration.TargetCorpusStore target(Firestore firestore, Duration timeout) {
        return new Target(firestore, validateTimeout(timeout));
    }

    public static MayoBlueGreenMigration.BuildStateStore states(Firestore firestore) {
        return states(firestore, DEFAULT_OPERATION_TIMEOUT);
    }

    public static MayoBlueGreenMigration.BuildStateStore states(Firestore firestore, Duration timeout) {
        return new States(firestore, validateTimeout(timeout));
    }

    private static final class Source implements MayoBlueGreenMigration.SourceCorpusReader {
        private final CollectionReference collection;
        private final Duration timeout;
        private final MayoKnowledgeChunkDocumentMapper mapper = new MayoKnowledgeChunkDocumentMapper();
        private Source(Firestore firestore, Duration timeout) {
            this.timeout = timeout;
            collection = firestore.collection(MayoBlueGreenMigration.SOURCE_COLLECTION);
            requireRoot(collection, MayoBlueGreenMigration.SOURCE_COLLECTION);
        }
        @Override public String collection() { return MayoBlueGreenMigration.SOURCE_COLLECTION; }
        @Override public List<MayoKnowledgeChunkDocument> readCandidates(String chunkId) {
            DocumentSnapshot snapshot = await(collection.document(chunkId).get(), timeout, "SOURCE_READ_FAILED");
            return snapshot.exists() ? List.of(mapper.fromSnapshot(snapshot)) : List.of();
        }
        @Override public MayoBlueGreenMigration.SourcePage scanAfter(String exclusiveChunkId, int limit) {
            if (limit < 1 || limit > 250) throw new IllegalArgumentException("Source page limit must be 1..250.");
            Query query = collection.orderBy(FieldPath.documentId()).limit(limit);
            if (exclusiveChunkId != null) query = query.startAfter(exclusiveChunkId);
            List<? extends DocumentSnapshot> snapshots = await(query.get(), timeout, "SOURCE_SCAN_FAILED").getDocuments();
            List<MayoKnowledgeChunkDocument> documents = new ArrayList<>(snapshots.size());
            for (DocumentSnapshot snapshot : snapshots) documents.add(mapper.fromSnapshot(snapshot));
            String last = snapshots.isEmpty() ? exclusiveChunkId : snapshots.get(snapshots.size() - 1).getId();
            return new MayoBlueGreenMigration.SourcePage(documents, last, snapshots.size() == limit);
        }
    }

    private static final class Target implements MayoBlueGreenMigration.TargetCorpusStore {
        private final CollectionReference collection;
        private final Duration timeout;
        private final MayoKnowledgeChunkDocumentMapper mapper = new MayoKnowledgeChunkDocumentMapper();
        private Target(Firestore firestore, Duration timeout) {
            this.timeout = timeout;
            collection = firestore.collection(MayoBlueGreenMigration.TARGET_COLLECTION);
            requireRoot(collection, MayoBlueGreenMigration.TARGET_COLLECTION);
        }
        @Override public String collection() { return MayoBlueGreenMigration.TARGET_COLLECTION; }
        @Override public Optional<MayoBlueGreenMigration.TargetDocument> read(String chunkId) {
            DocumentSnapshot snapshot = await(collection.document(chunkId).get(), timeout, "TARGET_READ_FAILED");
            return snapshot.exists() ? Optional.of(fromSnapshot(snapshot, mapper)) : Optional.empty();
        }
        @Override public MayoBlueGreenMigration.Page scanAfter(String exclusiveChunkId, int limit) {
            if (limit < 1 || limit > 250) throw new IllegalArgumentException("Target page limit must be 1..250.");
            Query query = collection.orderBy(FieldPath.documentId()).limit(limit);
            if (exclusiveChunkId != null) query = query.startAfter(exclusiveChunkId);
            List<? extends DocumentSnapshot> snapshots = await(query.get(), timeout, "TARGET_SCAN_FAILED").getDocuments();
            List<MayoBlueGreenMigration.TargetDocument> documents = new ArrayList<>(snapshots.size());
            for (DocumentSnapshot snapshot : snapshots) documents.add(fromSnapshot(snapshot, mapper));
            String last = snapshots.isEmpty() ? exclusiveChunkId : snapshots.get(snapshots.size() - 1).getId();
            return new MayoBlueGreenMigration.Page(documents, last, snapshots.size() == limit);
        }
        @Override public void writeBatch(String targetCollection, List<MayoBlueGreenMigration.TargetDocument> documents) {
            if (!MayoBlueGreenMigration.TARGET_COLLECTION.equals(targetCollection))
                throw new MayoBlueGreenMigration.MigrationFailure("TARGET_WRITE_COLLECTION_BLOCKED");
            if (documents == null || documents.isEmpty() || documents.size() > 250)
                throw new IllegalArgumentException("Target write batch must contain 1..250 documents.");
            WriteBatch batch = collection.getFirestore().batch();
            for (MayoBlueGreenMigration.TargetDocument document : documents) {
                Map<String, Object> data = toData(document, mapper);
                batch.set(collection.document(document.chunk().chunkId()), data);
            }
            await(batch.commit(), timeout, "TARGET_WRITE_FAILED");
        }
    }

    private static final class States implements MayoBlueGreenMigration.BuildStateStore {
        private final com.google.cloud.firestore.DocumentReference document;
        private final Duration timeout;
        private States(Firestore firestore, Duration timeout) {
            this.timeout = timeout;
            CollectionReference collection = firestore.collection(LEDGER_COLLECTION);
            requireRoot(collection, LEDGER_COLLECTION);
            document = collection.document(LEDGER_DOCUMENT);
        }

        @Override public MayoBlueGreenMigration.BuildState acquire(MayoBlueGreenMigration.BuildIdentity identity,
                String ownerToken) {
            return await(document.getFirestore().runTransaction(transaction -> {
                DocumentSnapshot snapshot = transaction.get(document).get();
                if (snapshot.exists()) {
                    MayoBlueGreenMigration.BuildState existing = state(snapshot);
                    if (!existing.identity().equals(identity))
                        throw new MayoBlueGreenMigration.MigrationFailure("INCOMPATIBLE_BUILD_IDENTITY");
                    if (!existing.ownerToken().equals(ownerToken))
                        throw new MayoBlueGreenMigration.MigrationFailure("BUILD_OWNED_BY_ANOTHER_RUN");
                    return existing;
                }
                Instant now = Instant.now();
                MayoBlueGreenMigration.BuildState created = new MayoBlueGreenMigration.BuildState(identity, ownerToken,
                        MayoBlueGreenMigration.State.PLANNED,
                        new MayoBlueGreenMigration.Counters(identity.expectedCount(), 0, 0, 0, 0, 0, 0),
                        now, now, null, null);
                transaction.create(document, stateData(created));
                return created;
            }), timeout, "LEDGER_ACQUIRE_FAILED");
        }

        @Override public MayoBlueGreenMigration.BuildState update(String ownerToken, MayoBlueGreenMigration.State state,
                MayoBlueGreenMigration.Counters counters, String failureCategory, Instant now) {
            return await(document.getFirestore().runTransaction(transaction -> {
                DocumentSnapshot snapshot = transaction.get(document).get();
                if (!snapshot.exists()) throw new MayoBlueGreenMigration.MigrationFailure("BUILD_NOT_ACQUIRED");
                MayoBlueGreenMigration.BuildState existing = state(snapshot);
                if (!existing.ownerToken().equals(ownerToken))
                    throw new MayoBlueGreenMigration.MigrationFailure("BUILD_OWNED_BY_ANOTHER_RUN");
                MayoBlueGreenMigration.BuildState updated = new MayoBlueGreenMigration.BuildState(existing.identity(),
                        ownerToken, state, counters, existing.startedAt(), now,
                        state == MayoBlueGreenMigration.State.READY ? now : existing.completedAt(), failureCategory);
                transaction.set(document, stateData(updated));
                return updated;
            }), timeout, "LEDGER_UPDATE_FAILED");
        }

        @Override public MayoBlueGreenMigration.BuildState current() {
            DocumentSnapshot snapshot = await(document.get(), timeout, "LEDGER_READ_FAILED");
            return snapshot.exists() ? state(snapshot) : null;
        }
    }

    private static Map<String, Object> toData(MayoBlueGreenMigration.TargetDocument document,
            MayoKnowledgeChunkDocumentMapper mapper) {
        MayoKnowledgeChunk c = document.chunk();
        MayoKnowledgeChunkDocument base = new MayoKnowledgeChunkDocument(c.chunkId(), c.source(), c.sourceDocument(),
                c.sourceVersion(), c.testId(), c.testName(), c.section(), c.chunkPart(), c.pageStart(), c.pageEnd(),
                c.biomarkerCode(), c.panel(), c.text(), c.contentHash(), document.embeddingInputHash(),
                document.embeddingModel(), document.embeddingDimensions(), document.embedding(), null, null);
        Map<String, Object> data = new java.util.LinkedHashMap<>(mapper.toFirestoreData(base));
        data.put("parserRevision", document.parserRevision());
        data.put("corpusRevision", document.corpusRevision());
        data.put("manifestHash", document.manifestHash());
        data.put("createdAt", FieldValue.serverTimestamp());
        data.put("updatedAt", FieldValue.serverTimestamp());
        return data;
    }

    private static MayoBlueGreenMigration.TargetDocument fromSnapshot(DocumentSnapshot snapshot,
            MayoKnowledgeChunkDocumentMapper mapper) {
        MayoKnowledgeChunkDocument d = mapper.fromSnapshot(snapshot);
        MayoKnowledgeChunk chunk = new MayoKnowledgeChunk(d.chunkId(), d.source(), d.sourceDocument(), d.sourceVersion(),
                d.testId(), d.testName(), d.section(), d.chunkPart(), d.pageStart(), d.pageEnd(), d.biomarkerCode(),
                d.panel(), d.text(), d.contentHash());
        return new MayoBlueGreenMigration.TargetDocument(chunk, d.embeddingInputHash(), d.embeddingModel(),
                d.embeddingDimensions(), d.embedding(), required(snapshot, "parserRevision"),
                required(snapshot, "corpusRevision"), required(snapshot, "manifestHash"));
    }

    private static MayoBlueGreenMigration.BuildState state(DocumentSnapshot snapshot) {
        Map<String, Object> d = snapshot.getData();
        if (d == null) throw new MayoBlueGreenMigration.MigrationFailure("MALFORMED_BUILD_STATE");
        try {
            MayoBlueGreenMigration.BuildIdentity identity = new MayoBlueGreenMigration.BuildIdentity(
                    string(d, "manifestHash"), string(d, "sourceCollection"), string(d, "targetCollection"),
                    integer(d, "expectedCount"), string(d, "embeddingModel"), integer(d, "embeddingDimensions"),
                    string(d, "parserRevision"), string(d, "corpusRevision"));
            MayoBlueGreenMigration.Counters counters = new MayoBlueGreenMigration.Counters(longValue(d, "expected"),
                    longValue(d, "copied"), longValue(d, "reembedded"), longValue(d, "newEmbedded"),
                    longValue(d, "skippedAlreadyValid"), longValue(d, "failed"), longValue(d, "verified"));
            return new MayoBlueGreenMigration.BuildState(identity, string(d, "ownerToken"),
                    MayoBlueGreenMigration.State.valueOf(string(d, "state")), counters, instant(d.get("startedAt")),
                    instant(d.get("updatedAt")), instantNullable(d.get("completedAt")), optional(d.get("failureCategory")));
        } catch (RuntimeException failure) {
            if (failure instanceof MayoBlueGreenMigration.MigrationFailure) throw failure;
            throw new MayoBlueGreenMigration.MigrationFailure("MALFORMED_BUILD_STATE");
        }
    }

    private static Map<String, Object> stateData(MayoBlueGreenMigration.BuildState s) {
        Map<String, Object> d = new java.util.LinkedHashMap<>();
        d.put("manifestHash", s.identity().manifestHash()); d.put("sourceCollection", s.identity().sourceCollection());
        d.put("targetCollection", s.identity().targetCollection()); d.put("expectedCount", s.identity().expectedCount());
        d.put("embeddingModel", s.identity().embeddingModel()); d.put("embeddingDimensions", s.identity().embeddingDimensions());
        d.put("parserRevision", s.identity().parserRevision()); d.put("corpusRevision", s.identity().corpusRevision());
        d.put("ownerToken", s.ownerToken()); d.put("state", s.state().name());
        d.put("expected", s.counters().expected()); d.put("copied", s.counters().copied());
        d.put("reembedded", s.counters().reembedded()); d.put("newEmbedded", s.counters().newEmbedded());
        d.put("skippedAlreadyValid", s.counters().skippedAlreadyValid()); d.put("failed", s.counters().failed());
        d.put("verified", s.counters().verified()); d.put("startedAt", Timestamp.ofTimeSecondsAndNanos(s.startedAt().getEpochSecond(), s.startedAt().getNano()));
        d.put("updatedAt", Timestamp.ofTimeSecondsAndNanos(s.updatedAt().getEpochSecond(), s.updatedAt().getNano()));
        d.put("completedAt", s.completedAt() == null ? null : Timestamp.ofTimeSecondsAndNanos(s.completedAt().getEpochSecond(), s.completedAt().getNano()));
        d.put("failureCategory", s.failureCategory());
        return d;
    }

    private static String required(DocumentSnapshot snapshot, String field) {
        Object value = snapshot.get(field);
        if (!(value instanceof String text) || text.isBlank()) throw new MayoBlueGreenMigration.MigrationFailure("MALFORMED_TARGET_DOCUMENT");
        return text;
    }
    private static String string(Map<String, Object> d, String key) {
        Object value = d.get(key); if (!(value instanceof String text) || text.isBlank()) throw new IllegalArgumentException(); return text;
    }
    private static String optional(Object value) { return value instanceof String text && !text.isBlank() ? text : null; }
    private static int integer(Map<String, Object> d, String key) { return Math.toIntExact(longValue(d, key)); }
    private static long longValue(Map<String, Object> d, String key) {
        Object value = d.get(key); if (!(value instanceof Number number)) throw new IllegalArgumentException(); return number.longValue();
    }
    private static Instant instant(Object value) { Instant instant = instantNullable(value); if (instant == null) throw new IllegalArgumentException(); return instant; }
    private static Instant instantNullable(Object value) {
        return value instanceof Timestamp t ? Instant.ofEpochSecond(t.getSeconds(), t.getNanos()) : null;
    }

    private static void requireRoot(CollectionReference collection, String expected) {
        if (!expected.equals(collection.getPath()) || collection.getParent() != null)
            throw new MayoBlueGreenMigration.MigrationFailure("COLLECTION_CAPABILITY_MISMATCH");
    }

    static <T> T await(com.google.api.core.ApiFuture<T> future, Duration timeout, String category) {
        try { return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS); }
        catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new MayoBlueGreenMigration.MigrationFailure("INTERRUPTED"); }
        catch (TimeoutException failure) {
            future.cancel(true);
            throw new MayoBlueGreenMigration.TransientStoreFailure(category + "_TIMEOUT");
        }
        catch (ExecutionException failure) {
            for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof MayoBlueGreenMigration.MigrationFailure migration) throw migration;
                if (cause instanceof ApiException api) {
                    switch (api.getStatusCode().getCode()) {
                        case UNAVAILABLE, DEADLINE_EXCEEDED, RESOURCE_EXHAUSTED, ABORTED, INTERNAL ->
                                throw new MayoBlueGreenMigration.TransientStoreFailure(category);
                        default -> throw new MayoBlueGreenMigration.MigrationFailure(category);
                    }
                }
            }
            throw new MayoBlueGreenMigration.MigrationFailure(category);
        }
    }

    private static Duration validateTimeout(Duration timeout) {
        if (timeout == null || timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofMinutes(5)) > 0)
            throw new IllegalArgumentException("Firestore operation timeout must be between 1 ms and 5 minutes.");
        return timeout;
    }
}
