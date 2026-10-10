package com.repocare.backend.ai.knowledge.mayo.persistence;

import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.VectorQuery;
import com.google.cloud.firestore.VectorQueryOptions;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
/** Spring-managed through {@link MayoKnowledgeRepositoryConfiguration}; explicit constructors pin a collection. */
public class FirestoreMayoVectorKnowledgeRepository implements MayoVectorKnowledgeRepository {

    static final String COLLECTION_NAME = "mayoKnowledgeChunks";
    static final String R2_COLLECTION_NAME = "mayoKnowledgeChunks_r2";
    static final int MAX_TOP_K = 1000;

    public enum CollectionIdentity {
        PRODUCTION(COLLECTION_NAME),
        VERIFIED_R2(R2_COLLECTION_NAME);

        private final String collectionName;

        CollectionIdentity(String collectionName) {
            this.collectionName = collectionName;
        }

        String collectionName() {
            return collectionName;
        }
    }

    private final Firestore firestore;
    private final MayoKnowledgeChunkDocumentMapper mapper;
    private final Clock clock;
    private final CollectionIdentity collectionIdentity;

    public FirestoreMayoVectorKnowledgeRepository(Firestore firestore) {
        this(firestore, CollectionIdentity.PRODUCTION);
    }

    public FirestoreMayoVectorKnowledgeRepository(
            Firestore firestore,
            CollectionIdentity collectionIdentity
    ) {
        this(firestore, new MayoKnowledgeChunkDocumentMapper(), Clock.systemUTC(), collectionIdentity);
    }

    FirestoreMayoVectorKnowledgeRepository(
            Firestore firestore,
            MayoKnowledgeChunkDocumentMapper mapper,
            Clock clock
    ) {
        this(firestore, mapper, clock, CollectionIdentity.PRODUCTION);
    }

    FirestoreMayoVectorKnowledgeRepository(
            Firestore firestore,
            MayoKnowledgeChunkDocumentMapper mapper,
            Clock clock,
            CollectionIdentity collectionIdentity
    ) {
        this.firestore = firestore;
        this.mapper = mapper;
        this.clock = clock;
        if (collectionIdentity == null) {
            throw new IllegalArgumentException("Mayo knowledge collection identity is required.");
        }
        this.collectionIdentity = collectionIdentity;
    }

    @Override
    public List<StoredChunkIdentity> listStoredChunkIdentities() {
        try {
            return collection().select("chunkId", "source", "sourceDocument", "sourceVersion")
                    .get().get().getDocuments().stream()
                    .map(snapshot -> new StoredChunkIdentity(snapshot.getId(),
                            identityString(snapshot, "chunkId"), identityString(snapshot, "source"),
                            identityString(snapshot, "sourceDocument"), identityString(snapshot, "sourceVersion")))
                    .toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while listing Mayo chunk identities.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to list Mayo chunk identities.", exception);
        }
    }

    private String identityString(DocumentSnapshot snapshot, String field) {
        Object value = snapshot.get(field);
        return value instanceof String text ? text : null;
    }

    @Override
    public Optional<MayoKnowledgeChunkDocument> findByChunkId(String chunkId) {
        DocumentSnapshot snapshot = getDocument(chunkId);
        if (!snapshot.exists()) {
            return Optional.empty();
        }
        return Optional.of(mapper.fromSnapshot(snapshot));
    }

    @Override
    public MayoKnowledgeChunkDocument upsert(MayoKnowledgeChunkDocument document) {
        if (document == null) {
            throw new IllegalArgumentException("Mayo knowledge chunk document is required.");
        }
        if (!document.hasCompleteEmbedding()) {
            throw new IllegalArgumentException("Mayo knowledge chunk document must contain a complete embedding.");
        }
        validateLockedEmbedding(document);

        try {
            DocumentReference documentReference = documentReference(document.chunkId());
            DocumentSnapshot existing = documentReference.get().get();
            Instant now = clock.instant();
            Instant createdAt = mapper.existingCreatedAt(existing);
            if (createdAt == null) {
                createdAt = now;
            }
            MayoKnowledgeChunkDocument persisted = document.withTimestamps(createdAt, now);
            documentReference.set(mapper.toFirestoreData(persisted)).get();
            return persisted;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while upserting Mayo knowledge chunk document.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to upsert Mayo knowledge chunk document.", exception);
        }
    }

    @Override
    public List<MayoKnowledgeSearchResult> findNearest(double[] queryEmbedding, int topK) {
        validateQueryEmbedding(queryEmbedding);
        validateTopK(topK);

        try {
            VectorQueryOptions options = VectorQueryOptions.newBuilder()
                    .setDistanceResultField(MayoKnowledgeChunkDocumentMapper.DISTANCE_RESULT_FIELD)
                    .build();
            VectorQuery vectorQuery = collection().findNearest(
                    MayoKnowledgeChunkDocumentMapper.EMBEDDING_FIELD,
                    queryEmbedding.clone(),
                    topK,
                    VectorQuery.DistanceMeasure.DOT_PRODUCT,
                    options);
            return vectorQuery.get().get().getDocuments().stream()
                    .map(mapper::toSearchResult)
                    .toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while searching Mayo knowledge vectors.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to search Mayo knowledge vectors.", exception);
        }
    }

    private DocumentSnapshot getDocument(String chunkId) {
        try {
            return documentReference(chunkId).get().get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading Mayo knowledge chunk document.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read Mayo knowledge chunk document.", exception);
        }
    }

    private DocumentReference documentReference(String chunkId) {
        if (chunkId == null || chunkId.isBlank()) {
            throw new IllegalArgumentException("Mayo knowledge chunk ID is required.");
        }
        return collection().document(chunkId);
    }

    private CollectionReference collection() {
        return firestore.collection(collectionIdentity.collectionName);
    }

    private void validateTopK(int topK) {
        if (topK < 1 || topK > MAX_TOP_K) {
            throw new IllegalArgumentException("Mayo vector search topK must be between 1 and 1000.");
        }
    }

    private void validateQueryEmbedding(double[] queryEmbedding) {
        if (queryEmbedding == null || queryEmbedding.length == 0) {
            throw new IllegalArgumentException("Query embedding is required.");
        }
        if (queryEmbedding.length != MayoKnowledgeChunkDocumentMapper.EMBEDDING_DIMENSIONS) {
            throw new IllegalArgumentException("Query embedding dimensions must be 1536.");
        }
        for (double value : queryEmbedding) {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("Query embedding values must be finite.");
            }
        }
    }

    private void validateLockedEmbedding(MayoKnowledgeChunkDocument document) {
        if (!MayoKnowledgeChunkDocumentMapper.EMBEDDING_MODEL.equals(document.embeddingModel())) {
            throw new IllegalArgumentException("Mayo knowledge embedding model must be gemini-embedding-2.");
        }
        if (document.embeddingDimensions() != MayoKnowledgeChunkDocumentMapper.EMBEDDING_DIMENSIONS) {
            throw new IllegalArgumentException("Mayo knowledge embedding dimensions must be 1536.");
        }
    }
}
