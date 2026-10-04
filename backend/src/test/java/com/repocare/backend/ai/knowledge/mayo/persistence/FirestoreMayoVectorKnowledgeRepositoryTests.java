package com.repocare.backend.ai.knowledge.mayo.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFuture;
import com.google.api.core.ApiFutures;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.VectorQuery;
import com.google.cloud.firestore.VectorQueryOptions;
import com.google.cloud.firestore.VectorQuerySnapshot;
import com.google.cloud.firestore.WriteResult;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FirestoreMayoVectorKnowledgeRepositoryTests {

    @Test
    void defaultProductionConstructorTargetsLegacyCollection() {
        Firestore defaultFirestore = mock(Firestore.class);
        CollectionReference defaultCollection = mock(CollectionReference.class);
        DocumentReference documentReference = mock(DocumentReference.class);
        DocumentSnapshot missingSnapshot = mock(DocumentSnapshot.class);
        when(defaultFirestore.collection("mayoKnowledgeChunks")).thenReturn(defaultCollection);
        when(defaultCollection.document("missing")).thenReturn(documentReference);
        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(missingSnapshot));

        var defaultRepository = new FirestoreMayoVectorKnowledgeRepository(defaultFirestore);

        assertThat(defaultRepository.findByChunkId("missing")).isEmpty();
        verify(defaultFirestore).collection("mayoKnowledgeChunks");
    }

    @Test
    void explicitVerifiedR2ConstructorTargetsOnlyR2Collection() {
        Firestore r2Firestore = mock(Firestore.class);
        CollectionReference r2Collection = mock(CollectionReference.class);
        DocumentReference documentReference = mock(DocumentReference.class);
        DocumentSnapshot missingSnapshot = mock(DocumentSnapshot.class);
        when(r2Firestore.collection("mayoKnowledgeChunks_r2")).thenReturn(r2Collection);
        when(r2Collection.document("missing")).thenReturn(documentReference);
        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(missingSnapshot));

        var r2Repository = new FirestoreMayoVectorKnowledgeRepository(
                r2Firestore,
                FirestoreMayoVectorKnowledgeRepository.CollectionIdentity.VERIFIED_R2);

        assertThat(r2Repository.findByChunkId("missing")).isEmpty();
        verify(r2Firestore).collection("mayoKnowledgeChunks_r2");
        org.mockito.Mockito.verify(r2Firestore, org.mockito.Mockito.never()).collection("mayoKnowledgeChunks");
    }

    @Test
    void explicitConstructorRejectsMissingCollectionIdentity() {
        assertThatThrownBy(() -> new FirestoreMayoVectorKnowledgeRepository(firestore, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("collection identity");
    }

    @Test
    void identityScanProjectsOnlyMetadataAndPreservesMalformedValuesForPreflight() {
        var query = mock(com.google.cloud.firestore.Query.class);
        var snapshot = mock(com.google.cloud.firestore.QuerySnapshot.class);
        var valid = mock(QueryDocumentSnapshot.class);
        var malformed = mock(QueryDocumentSnapshot.class);
        when(firestore.collection("mayoKnowledgeChunks")).thenReturn(collection);
        when(collection.select("chunkId", "source", "sourceDocument", "sourceVersion")).thenReturn(query);
        when(query.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.getDocuments()).thenReturn(List.of(valid, malformed));
        when(valid.getId()).thenReturn("chunk-1");
        when(valid.get("chunkId")).thenReturn("chunk-1");
        when(valid.get("source")).thenReturn("MAYO_CLINIC_LABORATORIES");
        when(valid.get("sourceDocument")).thenReturn("STANDARD");
        when(valid.get("sourceVersion")).thenReturn("v1");
        when(malformed.getId()).thenReturn("malformed");
        when(malformed.get("sourceVersion")).thenReturn(17L);

        assertThat(repository.listStoredChunkIdentities()).containsExactly(
                new MayoVectorKnowledgeRepository.StoredChunkIdentity("chunk-1", "chunk-1",
                        "MAYO_CLINIC_LABORATORIES", "STANDARD", "v1"),
                new MayoVectorKnowledgeRepository.StoredChunkIdentity("malformed", null, null, null, null));
        verify(collection).select("chunkId", "source", "sourceDocument", "sourceVersion");
        org.mockito.Mockito.verify(valid, org.mockito.Mockito.never()).get("embedding");
    }

    @Test
    void identityScanWrapsExecutionFailure() {
        var query = mock(com.google.cloud.firestore.Query.class);
        when(firestore.collection("mayoKnowledgeChunks")).thenReturn(collection);
        when(collection.select("chunkId", "source", "sourceDocument", "sourceVersion")).thenReturn(query);
        when(query.get()).thenReturn(ApiFutures.immediateFailedFuture(new RuntimeException("failure")));
        assertThatThrownBy(repository::listStoredChunkIdentities)
                .isInstanceOf(FirestorePersistenceException.class).hasMessage("Failed to list Mayo chunk identities.");
    }

    @Test
    void identityScanRestoresInterruptFlag() throws Exception {
        var query = mock(com.google.cloud.firestore.Query.class);
        @SuppressWarnings("unchecked")
        ApiFuture<com.google.cloud.firestore.QuerySnapshot> future = mock(ApiFuture.class);
        when(firestore.collection("mayoKnowledgeChunks")).thenReturn(collection);
        when(collection.select("chunkId", "source", "sourceDocument", "sourceVersion")).thenReturn(query);
        when(query.get()).thenReturn(future);
        when(future.get()).thenThrow(new InterruptedException());
        try {
            assertThatThrownBy(repository::listStoredChunkIdentities).isInstanceOf(FirestorePersistenceException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    private static final Instant NOW = Instant.parse("2026-09-05T12:00:00Z");

    private final Firestore firestore = mock(Firestore.class);
    private final CollectionReference collection = mock(CollectionReference.class);
    private final MayoKnowledgeChunkDocumentMapper mapper = new MayoKnowledgeChunkDocumentMapper();
    private final FirestoreMayoVectorKnowledgeRepository repository = new FirestoreMayoVectorKnowledgeRepository(
            firestore,
            mapper,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void findByChunkIdRejectsBlankId() {
        assertThatThrownBy(() -> repository.findByChunkId(" \n "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("chunk ID");
    }

    @Test
    void findByChunkIdReadsExpectedCollectionAndDocumentId() {
        DocumentReference documentReference = mock(DocumentReference.class);
        DocumentSnapshot snapshot = snapshot("chunk-1", firestoreData());

        when(firestore.collection("mayoKnowledgeChunks")).thenReturn(collection);
        when(collection.document("chunk-1")).thenReturn(documentReference);
        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(snapshot));

        var result = repository.findByChunkId("chunk-1");

        assertThat(result).isPresent();
        assertThat(result.get().chunkId()).isEqualTo("chunk-1");
        assertThat(result.get().hasCompleteEmbedding()).isTrue();
        verify(firestore).collection("mayoKnowledgeChunks");
        verify(collection).document("chunk-1");
    }

    @Test
    void findByChunkIdReturnsEmptyWhenDocumentDoesNotExist() {
        DocumentReference documentReference = mock(DocumentReference.class);
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);

        when(firestore.collection("mayoKnowledgeChunks")).thenReturn(collection);
        when(collection.document("missing")).thenReturn(documentReference);
        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(false);

        assertThat(repository.findByChunkId("missing")).isEmpty();
    }

    @Test
    void upsertRejectsNullDocument() {
        assertThatThrownBy(() -> repository.upsert(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("document");
    }

    @Test
    void upsertRejectsIncompleteEmbedding() {
        MayoKnowledgeChunkDocument incomplete = document(null);

        assertThatThrownBy(() -> repository.upsert(incomplete))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("complete embedding");
    }

    @Test
    void upsertRejectsWrongEmbeddingModelBeforeFirestoreAccess() {
        MayoKnowledgeChunkDocument document = document("other-model", 1536, embedding(1536));

        assertThatThrownBy(() -> repository.upsert(document))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("gemini-embedding-2");
        verifyNoInteractions(firestore);
    }

    @Test
    void upsertRejectsWrongEmbeddingDimensionsBeforeFirestoreAccess() {
        MayoKnowledgeChunkDocument document = document("gemini-embedding-2", 2, embedding(2));

        assertThatThrownBy(() -> repository.upsert(document))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1536");
        verifyNoInteractions(firestore);
    }

    @Test
    void upsertUsesChunkIdAsDocumentIdAndWritesVectorData() {
        DocumentReference documentReference = mock(DocumentReference.class);
        DocumentSnapshot missingSnapshot = mock(DocumentSnapshot.class);

        when(firestore.collection("mayoKnowledgeChunks")).thenReturn(collection);
        when(collection.document("chunk-1")).thenReturn(documentReference);
        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(missingSnapshot));
        when(missingSnapshot.exists()).thenReturn(false);
        when(documentReference.set(anyMap())).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));

        MayoKnowledgeChunkDocument persisted = repository.upsert(document(embedding()));

        assertThat(persisted.createdAt()).isEqualTo(NOW);
        assertThat(persisted.updatedAt()).isEqualTo(NOW);
        verify(collection).document("chunk-1");
        verify(documentReference).set(org.mockito.ArgumentMatchers.argThat(data ->
                "chunk-1".equals(data.get("chunkId"))
                        && data.get("embedding") instanceof com.google.cloud.firestore.VectorValue
                        && "gemini-embedding-2".equals(data.get("embeddingModel"))
                        && Integer.valueOf(1536).equals(data.get("embeddingDimensions"))
                        && data.get("createdAt") instanceof Timestamp
                        && data.get("updatedAt") instanceof Timestamp));
    }

    @Test
    void upsertPreservesExistingCreatedAtAndUpdatesUpdatedAt() {
        DocumentReference documentReference = mock(DocumentReference.class);
        DocumentSnapshot existingSnapshot = snapshot("chunk-1", firestoreData());

        when(firestore.collection("mayoKnowledgeChunks")).thenReturn(collection);
        when(collection.document("chunk-1")).thenReturn(documentReference);
        when(documentReference.get()).thenReturn(ApiFutures.immediateFuture(existingSnapshot));
        when(documentReference.set(anyMap())).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));

        MayoKnowledgeChunkDocument persisted = repository.upsert(document(embedding()));

        assertThat(persisted.createdAt()).isEqualTo(Instant.parse("2026-09-05T10:15:30Z"));
        assertThat(persisted.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void invalidTopKIsRejected() {
        assertThatThrownBy(() -> repository.findNearest(embedding(), 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("topK");
        assertThatThrownBy(() -> repository.findNearest(embedding(), 1001))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("topK");
    }

    @Test
    void invalidQueryEmbeddingIsRejected() {
        assertThatThrownBy(() -> repository.findNearest(null, 5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Query embedding");
        assertThatThrownBy(() -> repository.findNearest(new double[2], 5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1536");
        double[] nonFinite = embedding();
        nonFinite[10] = Double.NaN;
        assertThatThrownBy(() -> repository.findNearest(nonFinite, 5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("finite");
    }

    @Test
    void findNearestUsesVectorQuerySettingsAndMapsSafeResults() {
        VectorQuery vectorQuery = mock(VectorQuery.class);
        VectorQuerySnapshot vectorSnapshot = mock(VectorQuerySnapshot.class);
        QueryDocumentSnapshot resultSnapshot = querySnapshot("chunk-1", searchData());
        ArgumentCaptor<VectorQueryOptions> optionsCaptor = ArgumentCaptor.forClass(VectorQueryOptions.class);

        when(firestore.collection("mayoKnowledgeChunks")).thenReturn(collection);
        when(collection.findNearest(
                eq("embedding"),
                any(double[].class),
                eq(3),
                eq(VectorQuery.DistanceMeasure.DOT_PRODUCT),
                optionsCaptor.capture()))
                .thenReturn(vectorQuery);
        when(vectorQuery.get()).thenReturn(ApiFutures.immediateFuture(vectorSnapshot));
        when(vectorSnapshot.getDocuments()).thenReturn(List.of(resultSnapshot));

        List<MayoKnowledgeSearchResult> results = repository.findNearest(embedding(), 3);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).chunkId()).isEqualTo("chunk-1");
        assertThat(results.get(0).vectorDistance()).isEqualTo(0.125d);
        assertThat(optionsCaptor.getValue().getDistanceResultField()).isNotNull();
        verify(firestore).collection("mayoKnowledgeChunks");
        verify(collection).findNearest(
                eq("embedding"),
                any(double[].class),
                eq(3),
                eq(VectorQuery.DistanceMeasure.DOT_PRODUCT),
                any(VectorQueryOptions.class));
    }

    @Test
    void searchWrapsExecutionFailure() {
        VectorQuery vectorQuery = mock(VectorQuery.class);

        when(firestore.collection("mayoKnowledgeChunks")).thenReturn(collection);
        when(collection.findNearest(
                eq("embedding"),
                any(double[].class),
                eq(3),
                eq(VectorQuery.DistanceMeasure.DOT_PRODUCT),
                any(VectorQueryOptions.class)))
                .thenReturn(vectorQuery);
        when(vectorQuery.get()).thenReturn(ApiFutures.immediateFailedFuture(
                new ExecutionException("search failed", new RuntimeException("boom"))));

        assertThatThrownBy(() -> repository.findNearest(embedding(), 3))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to search Mayo knowledge vectors.");
    }

    @Test
    void searchRestoresInterruptWhenVectorQueryIsInterrupted() throws Exception {
        Thread.interrupted();
        VectorQuery vectorQuery = mock(VectorQuery.class);
        @SuppressWarnings("unchecked")
        ApiFuture<VectorQuerySnapshot> interruptedFuture = mock(ApiFuture.class);

        when(firestore.collection("mayoKnowledgeChunks")).thenReturn(collection);
        when(collection.findNearest(
                eq("embedding"),
                any(double[].class),
                eq(3),
                eq(VectorQuery.DistanceMeasure.DOT_PRODUCT),
                any(VectorQueryOptions.class)))
                .thenReturn(vectorQuery);
        when(vectorQuery.get()).thenReturn(interruptedFuture);
        when(interruptedFuture.get()).thenThrow(new InterruptedException("interrupted"));

        try {
            assertThatThrownBy(() -> repository.findNearest(embedding(), 3))
                    .isInstanceOf(FirestorePersistenceException.class)
                    .hasMessage("Interrupted while searching Mayo knowledge vectors.");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    private MayoKnowledgeChunkDocument document(double[] embedding) {
        return document("gemini-embedding-2", 1536, embedding);
    }

    private MayoKnowledgeChunkDocument document(String embeddingModel, int embeddingDimensions, double[] embedding) {
        return new MayoKnowledgeChunkDocument(
                "chunk-1",
                "MAYO_CLINIC_LABORATORIES",
                MayoSourceDocument.STANDARD,
                "2026-09-standard",
                "CRE",
                "Creatinine, Serum",
                "CLINICAL_INFORMATION",
                1,
                25,
                26,
                "CREATININE",
                "KFT",
                "Creatinine is used to assess kidney function.",
                "content-hash",
                "embedding-input-hash",
                embeddingModel,
                embeddingDimensions,
                embedding,
                null,
                null);
    }

    private Map<String, Object> firestoreData() {
        Map<String, Object> data = searchData();
        data.put("embeddingInputHash", "embedding-input-hash");
        data.put("embeddingModel", "gemini-embedding-2");
        data.put("embeddingDimensions", 1536);
        data.put("embedding", com.google.cloud.firestore.FieldValue.vector(embedding()));
        data.put("createdAt", timestamp("2026-09-05T10:15:30Z"));
        data.put("updatedAt", timestamp("2026-09-05T10:45:30Z"));
        return data;
    }

    private Map<String, Object> searchData() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("chunkId", "chunk-1");
        data.put("source", "MAYO_CLINIC_LABORATORIES");
        data.put("sourceDocument", "STANDARD");
        data.put("sourceVersion", "2026-09-standard");
        data.put("testId", "CRE");
        data.put("testName", "Creatinine, Serum");
        data.put("section", "CLINICAL_INFORMATION");
        data.put("chunkPart", 1);
        data.put("pageStart", 25);
        data.put("pageEnd", 26);
        data.put("biomarkerCode", "CREATININE");
        data.put("panel", "KFT");
        data.put("text", "Creatinine is used to assess kidney function.");
        data.put("contentHash", "content-hash");
        data.put("_vectorDistance", 0.125d);
        return data;
    }

    private DocumentSnapshot snapshot(String id, Map<String, Object> data) {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(data);
        when(snapshot.exists()).thenReturn(true);
        return snapshot;
    }

    private QueryDocumentSnapshot querySnapshot(String id, Map<String, Object> data) {
        QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(data);
        return snapshot;
    }

    private Timestamp timestamp(String value) {
        Instant instant = Instant.parse(value);
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    private double[] embedding() {
        return embedding(1536);
    }

    private double[] embedding(int dimensions) {
        double[] values = new double[dimensions];
        Arrays.setAll(values, index -> index / (double) dimensions);
        return values;
    }
}
