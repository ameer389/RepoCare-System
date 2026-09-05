package com.repocare.backend.ai.knowledge.mayo.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.VectorValue;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MayoKnowledgeChunkDocumentMapperTests {

    private final MayoKnowledgeChunkDocumentMapper mapper = new MayoKnowledgeChunkDocumentMapper();

    @Test
    void mapsChunkEmbeddingAndInputHashToDocument() {
        double[] embedding = embedding();

        MayoKnowledgeChunkDocument document = mapper.toDocument(
                chunk("chunk-1", "CRE", "CREATININE", "KFT"),
                new EmbeddingResult("gemini-embedding-2", 1536, embedding),
                "embedding-input-hash");

        assertThat(document.chunkId()).isEqualTo("chunk-1");
        assertThat(document.source()).isEqualTo("MAYO_CLINIC_LABORATORIES");
        assertThat(document.sourceDocument()).isEqualTo(MayoSourceDocument.STANDARD);
        assertThat(document.sourceVersion()).isEqualTo("2026-09-standard");
        assertThat(document.testId()).isEqualTo("CRE");
        assertThat(document.testName()).isEqualTo("Creatinine, Serum");
        assertThat(document.section()).isEqualTo("CLINICAL_INFORMATION");
        assertThat(document.chunkPart()).isEqualTo(1);
        assertThat(document.pageStart()).isEqualTo(25);
        assertThat(document.pageEnd()).isEqualTo(26);
        assertThat(document.biomarkerCode()).isEqualTo("CREATININE");
        assertThat(document.panel()).isEqualTo("KFT");
        assertThat(document.text()).isEqualTo("Creatinine is used to assess kidney function.");
        assertThat(document.contentHash()).isEqualTo("content-hash");
        assertThat(document.embeddingInputHash()).isEqualTo("embedding-input-hash");
        assertThat(document.embeddingModel()).isEqualTo("gemini-embedding-2");
        assertThat(document.embeddingDimensions()).isEqualTo(1536);
        assertThat(document.embedding()).containsExactly(embedding);
        assertThat(document.hasCompleteEmbedding()).isTrue();
    }

    @Test
    void firestoreDataUsesVectorValueAndPreservesAllFields() {
        Instant createdAt = Instant.parse("2026-09-05T10:15:30Z");
        Instant updatedAt = Instant.parse("2026-09-05T10:45:30Z");
        MayoKnowledgeChunkDocument document = mapper.toDocument(
                chunk("chunk-1", "CRE", "CREATININE", "KFT"),
                new EmbeddingResult("gemini-embedding-2", 1536, embedding()),
                "embedding-input-hash")
                .withTimestamps(createdAt, updatedAt);

        Map<String, Object> data = mapper.toFirestoreData(document);

        assertThat(data).containsEntry("chunkId", "chunk-1");
        assertThat(data).containsEntry("sourceDocument", "STANDARD");
        assertThat(data).containsEntry("sourceVersion", "2026-09-standard");
        assertThat(data).containsEntry("testId", "CRE");
        assertThat(data).containsEntry("testName", "Creatinine, Serum");
        assertThat(data).containsEntry("section", "CLINICAL_INFORMATION");
        assertThat(data).containsEntry("chunkPart", 1);
        assertThat(data).containsEntry("pageStart", 25);
        assertThat(data).containsEntry("pageEnd", 26);
        assertThat(data).containsEntry("biomarkerCode", "CREATININE");
        assertThat(data).containsEntry("panel", "KFT");
        assertThat(data).containsEntry("text", "Creatinine is used to assess kidney function.");
        assertThat(data).containsEntry("contentHash", "content-hash");
        assertThat(data).containsEntry("embeddingInputHash", "embedding-input-hash");
        assertThat(data).containsEntry("embeddingModel", "gemini-embedding-2");
        assertThat(data).containsEntry("embeddingDimensions", 1536);
        assertThat(data.get("embedding")).isInstanceOf(VectorValue.class);
        assertThat(data.get("embedding")).isNotInstanceOf(List.class);
        assertThat(((VectorValue) data.get("embedding")).toArray()).containsExactly(document.embedding());
        assertThat(data.get("createdAt")).isInstanceOf(Timestamp.class);
        assertThat(data.get("updatedAt")).isInstanceOf(Timestamp.class);
    }

    @Test
    void optionalMayoMetadataCanRemainNull() {
        MayoKnowledgeChunkDocument document = mapper.toDocument(
                chunk("chunk-1", null, null, null),
                new EmbeddingResult("gemini-embedding-2", 1536, embedding()),
                "embedding-input-hash");

        Map<String, Object> data = mapper.toFirestoreData(
                document.withTimestamps(Instant.parse("2026-09-05T10:15:30Z"), Instant.parse("2026-09-05T10:45:30Z")));

        assertThat(document.testId()).isNull();
        assertThat(document.biomarkerCode()).isNull();
        assertThat(document.panel()).isNull();
        assertThat(data).containsEntry("testId", null);
        assertThat(data).containsEntry("biomarkerCode", null);
        assertThat(data).containsEntry("panel", null);
    }

    @Test
    void rejectsEmbeddingDimensionsOtherThanLocked1536() {
        assertThatThrownBy(() -> mapper.toDocument(
                chunk("chunk-1", "CRE", "CREATININE", "KFT"),
                new EmbeddingResult("gemini-embedding-2", 2, new double[] {0.1, 0.2}),
                "embedding-input-hash"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1536");
    }

    @Test
    void readsStoredFirestoreVectorAndExposesCompleteness() {
        double[] embedding = embedding();

        MayoKnowledgeChunkDocument document = mapper.fromSnapshot(snapshot("chunk-1", firestoreData(embedding)));

        assertThat(document.chunkId()).isEqualTo("chunk-1");
        assertThat(document.embedding()).containsExactly(embedding);
        assertThat(document.hasCompleteEmbedding()).isTrue();
        assertThat(document.createdAt()).isEqualTo(Instant.parse("2026-09-05T10:15:30Z"));
    }

    @Test
    void readDocumentFallsBackToFirestoreDocumentIdWhenStoredChunkIdIsMissing() {
        Map<String, Object> data = firestoreData(embedding());
        data.remove("chunkId");

        MayoKnowledgeChunkDocument document = mapper.fromSnapshot(snapshot("chunk-from-document-id", data));

        assertThat(document.chunkId()).isEqualTo("chunk-from-document-id");
    }

    @Test
    void readDocumentAcceptsStoredChunkIdMatchingFirestoreDocumentId() {
        MayoKnowledgeChunkDocument document = mapper.fromSnapshot(snapshot("chunk-1", firestoreData(embedding())));

        assertThat(document.chunkId()).isEqualTo("chunk-1");
    }

    @Test
    void readDocumentRejectsStoredChunkIdMismatch() {
        Map<String, Object> data = firestoreData(embedding());
        data.put("chunkId", "different-chunk");

        assertThatThrownBy(() -> mapper.fromSnapshot(snapshot("chunk-1", data)))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessageContaining("does not match");
    }

    @Test
    void readsMetadataOnlyDocumentAsIncompleteEmbedding() {
        Map<String, Object> data = firestoreData(null);

        MayoKnowledgeChunkDocument document = mapper.fromSnapshot(snapshot("chunk-1", data));

        assertThat(document.embedding()).isNull();
        assertThat(document.hasCompleteEmbedding()).isFalse();
    }

    @Test
    void rejectsStoredEmbeddingThatIsNotFirestoreVectorType() {
        Map<String, Object> data = firestoreData(null);
        data.put("embedding", Arrays.asList(0.1, 0.2));

        assertThatThrownBy(() -> mapper.fromSnapshot(snapshot("chunk-1", data)))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessageContaining("Firestore vector");
    }

    @Test
    void mapsSearchResultWithoutEmbeddingArray() {
        Map<String, Object> data = firestoreData(null);
        data.put("_vectorDistance", 0.125d);

        MayoKnowledgeSearchResult result = mapper.toSearchResult(snapshot("chunk-1", data));

        assertThat(result.chunkId()).isEqualTo("chunk-1");
        assertThat(result.testName()).isEqualTo("Creatinine, Serum");
        assertThat(result.text()).isEqualTo("Creatinine is used to assess kidney function.");
        assertThat(result.vectorDistance()).isEqualTo(0.125d);
    }

    @Test
    void searchResultFallsBackToFirestoreDocumentIdWhenStoredChunkIdIsMissing() {
        Map<String, Object> data = firestoreData(null);
        data.remove("chunkId");

        MayoKnowledgeSearchResult result = mapper.toSearchResult(snapshot("chunk-from-document-id", data));

        assertThat(result.chunkId()).isEqualTo("chunk-from-document-id");
    }

    @Test
    void searchResultRejectsStoredChunkIdMismatch() {
        Map<String, Object> data = firestoreData(null);
        data.put("chunkId", "different-chunk");

        assertThatThrownBy(() -> mapper.toSearchResult(snapshot("chunk-1", data)))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessageContaining("does not match");
    }

    @Test
    void readsFirestoreStyleIntegerAndLongValues() {
        Map<String, Object> data = firestoreData(embedding());
        data.put("chunkPart", 1L);
        data.put("pageStart", 25);
        data.put("pageEnd", 26L);

        MayoKnowledgeChunkDocument document = mapper.fromSnapshot(snapshot("chunk-1", data));

        assertThat(document.chunkPart()).isEqualTo(1);
        assertThat(document.pageStart()).isEqualTo(25);
        assertThat(document.pageEnd()).isEqualTo(26);
    }

    @Test
    void rejectsFractionalNumericReadBackValue() {
        Map<String, Object> data = firestoreData(embedding());
        data.put("pageStart", 25.5d);

        assertThatThrownBy(() -> mapper.fromSnapshot(snapshot("chunk-1", data)))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessageContaining("pageStart");
    }

    @Test
    void rejectsOutOfRangeNumericReadBackValue() {
        Map<String, Object> data = firestoreData(embedding());
        data.put("pageEnd", Long.valueOf(Integer.MAX_VALUE) + 1L);

        assertThatThrownBy(() -> mapper.fromSnapshot(snapshot("chunk-1", data)))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessageContaining("pageEnd");
    }

    private MayoKnowledgeChunk chunk(String chunkId, String testId, String biomarkerCode, String panel) {
        return new MayoKnowledgeChunk(
                chunkId,
                "MAYO_CLINIC_LABORATORIES",
                MayoSourceDocument.STANDARD,
                "2026-09-standard",
                testId,
                "Creatinine, Serum",
                "CLINICAL_INFORMATION",
                1,
                25,
                26,
                biomarkerCode,
                panel,
                "Creatinine is used to assess kidney function.",
                "content-hash");
    }

    private Map<String, Object> firestoreData(double[] embedding) {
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
        data.put("embeddingInputHash", "embedding-input-hash");
        data.put("embeddingModel", "gemini-embedding-2");
        data.put("embeddingDimensions", 1536);
        if (embedding != null) {
            data.put("embedding", FieldValue.vector(embedding));
        }
        data.put("createdAt", timestamp("2026-09-05T10:15:30Z"));
        data.put("updatedAt", timestamp("2026-09-05T10:45:30Z"));
        return data;
    }

    private DocumentSnapshot snapshot(String id, Map<String, Object> data) {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(data);
        when(snapshot.exists()).thenReturn(true);
        return snapshot;
    }

    private Timestamp timestamp(String value) {
        Instant instant = Instant.parse(value);
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    private double[] embedding() {
        double[] values = new double[1536];
        Arrays.setAll(values, index -> index / 1536.0d);
        return values;
    }
}
