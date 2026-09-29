package com.repocare.backend.ai.knowledge.mayo.persistence;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.VectorValue;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

public final class MayoKnowledgeChunkDocumentMapper {

    public static final String EMBEDDING_MODEL = "gemini-embedding-2";
    public static final int EMBEDDING_DIMENSIONS = 1536;

    static final String EMBEDDING_FIELD = "embedding";
    static final String DISTANCE_RESULT_FIELD = "_vectorDistance";

    public MayoKnowledgeChunkDocument toDocument(
            MayoKnowledgeChunk chunk,
            EmbeddingResult embeddingResult,
            String embeddingInputHash
    ) {
        if (chunk == null) {
            throw new IllegalArgumentException("Mayo knowledge chunk is required.");
        }
        if (embeddingResult == null) {
            throw new IllegalArgumentException("Embedding result is required.");
        }
        if (!EMBEDDING_MODEL.equals(embeddingResult.model())) {
            throw new IllegalArgumentException("Embedding model must be gemini-embedding-2.");
        }
        if (embeddingResult.dimensions() != EMBEDDING_DIMENSIONS) {
            throw new IllegalArgumentException("Embedding dimensions must be 1536.");
        }

        return new MayoKnowledgeChunkDocument(
                chunk.chunkId(),
                chunk.source(),
                chunk.sourceDocument(),
                chunk.sourceVersion(),
                chunk.testId(),
                chunk.testName(),
                chunk.section(),
                chunk.chunkPart(),
                chunk.pageStart(),
                chunk.pageEnd(),
                chunk.biomarkerCode(),
                chunk.panel(),
                chunk.text(),
                chunk.contentHash(),
                embeddingInputHash,
                embeddingResult.model(),
                embeddingResult.dimensions(),
                embeddingResult.values(),
                null,
                null);
    }

    public Map<String, Object> toFirestoreData(MayoKnowledgeChunkDocument document) {
        if (document == null) {
            throw new IllegalArgumentException("Mayo knowledge chunk document is required.");
        }
        if (!document.hasCompleteEmbedding()) {
            throw new IllegalArgumentException("Mayo knowledge chunk document must contain a complete embedding.");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("chunkId", document.chunkId());
        data.put("source", document.source());
        data.put("sourceDocument", document.sourceDocument().name());
        data.put("sourceVersion", document.sourceVersion());
        data.put("testId", document.testId());
        data.put("testName", document.testName());
        data.put("section", document.section());
        data.put("chunkPart", document.chunkPart());
        data.put("pageStart", document.pageStart());
        data.put("pageEnd", document.pageEnd());
        data.put("biomarkerCode", document.biomarkerCode());
        data.put("panel", document.panel());
        data.put("text", document.text());
        data.put("contentHash", document.contentHash());
        data.put("embeddingInputHash", document.embeddingInputHash());
        data.put("embeddingModel", document.embeddingModel());
        data.put("embeddingDimensions", document.embeddingDimensions());
        data.put(EMBEDDING_FIELD, FieldValue.vector(document.embedding()));
        data.put("createdAt", toTimestamp(document.createdAt()));
        data.put("updatedAt", toTimestamp(document.updatedAt()));
        return data;
    }

    public MayoKnowledgeChunkDocument fromSnapshot(DocumentSnapshot snapshot) {
        Map<String, Object> data = data(snapshot, "Mayo knowledge chunk document data is empty.");
        String chunkId = chunkId(snapshot, data);
        try {
            return new MayoKnowledgeChunkDocument(
                    chunkId,
                    requiredString(data, "source"),
                    sourceDocument(data.get("sourceDocument")),
                    requiredString(data, "sourceVersion"),
                    optionalString(data.get("testId")),
                    requiredString(data, "testName"),
                    requiredString(data, "section"),
                    requiredInt(data, "chunkPart"),
                    requiredInt(data, "pageStart"),
                    requiredInt(data, "pageEnd"),
                    optionalString(data.get("biomarkerCode")),
                    optionalString(data.get("panel")),
                    requiredString(data, "text"),
                    requiredString(data, "contentHash"),
                    requiredString(data, "embeddingInputHash"),
                    requiredString(data, "embeddingModel"),
                    requiredInt(data, "embeddingDimensions"),
                    optionalEmbedding(data.get(EMBEDDING_FIELD)),
                    toInstant(data.get("createdAt")),
                    toInstant(data.get("updatedAt")));
        } catch (IllegalArgumentException exception) {
            throw new FirestorePersistenceException("Mayo knowledge chunk document data is malformed.", exception);
        }
    }

    MayoKnowledgeSearchResult toSearchResult(DocumentSnapshot snapshot) {
        Map<String, Object> data = data(snapshot, "Mayo knowledge search result data is empty.");
        String chunkId = chunkId(snapshot, data);
        try {
            return new MayoKnowledgeSearchResult(
                    chunkId,
                    requiredString(data, "source"),
                    sourceDocument(data.get("sourceDocument")),
                    requiredString(data, "sourceVersion"),
                    optionalString(data.get("testId")),
                    requiredString(data, "testName"),
                    requiredString(data, "section"),
                    requiredInt(data, "chunkPart"),
                    requiredInt(data, "pageStart"),
                    requiredInt(data, "pageEnd"),
                    optionalString(data.get("biomarkerCode")),
                    optionalString(data.get("panel")),
                    requiredString(data, "text"),
                    requiredString(data, "contentHash"),
                    optionalDouble(data.get(DISTANCE_RESULT_FIELD)));
        } catch (IllegalArgumentException exception) {
            throw new FirestorePersistenceException("Mayo knowledge search result data is malformed.", exception);
        }
    }

    Instant existingCreatedAt(DocumentSnapshot snapshot) {
        if (snapshot == null || !snapshot.exists()) {
            return null;
        }
        Map<String, Object> data = snapshot.getData();
        if (data == null) {
            return null;
        }
        return toInstant(data.get("createdAt"));
    }

    private Map<String, Object> data(DocumentSnapshot snapshot, String message) {
        if (snapshot == null) {
            throw new FirestorePersistenceException(message);
        }
        Map<String, Object> data = snapshot.getData();
        if (data == null) {
            throw new FirestorePersistenceException(message);
        }
        return data;
    }

    private String requiredString(Map<String, Object> data, String field) {
        String value = toStringValue(data.get(field));
        if (value == null || value.isBlank()) {
            throw new FirestorePersistenceException("Mayo knowledge field is missing or blank: " + field + ".");
        }
        return value;
    }

    private String optionalString(Object value) {
        String stringValue = toStringValue(value);
        return stringValue == null || stringValue.isBlank() ? null : stringValue;
    }

    private String toStringValue(Object value) {
        if (value == null) {
            return null;
        }
        return value.toString();
    }

    private int requiredInt(Map<String, Object> data, String field) {
        Object value = data.get(field);
        if (value instanceof Number number) {
            return exactInt(number, field);
        }
        throw new FirestorePersistenceException("Mayo knowledge numeric field is missing or invalid: " + field + ".");
    }

    private int exactInt(Number number, String field) {
        try {
            if (number instanceof Byte || number instanceof Short || number instanceof Integer) {
                return number.intValue();
            }
            if (number instanceof Long longValue) {
                if (longValue >= Integer.MIN_VALUE && longValue <= Integer.MAX_VALUE) {
                    return longValue.intValue();
                }
                throw invalidInt(field);
            }
            if (number instanceof BigInteger bigInteger) {
                return bigInteger.intValueExact();
            }
            if (number instanceof BigDecimal bigDecimal) {
                return bigDecimal.toBigIntegerExact().intValueExact();
            }
            if (number instanceof Float floatValue && !Float.isFinite(floatValue)) {
                throw invalidInt(field);
            }
            if (number instanceof Double doubleValue && !Double.isFinite(doubleValue)) {
                throw invalidInt(field);
            }
            return new BigDecimal(number.toString()).toBigIntegerExact().intValueExact();
        } catch (ArithmeticException | NumberFormatException exception) {
            throw invalidInt(field);
        }
    }

    private MayoSourceDocument sourceDocument(Object value) {
        String sourceDocument = toStringValue(value);
        if (sourceDocument == null || sourceDocument.isBlank()) {
            throw new FirestorePersistenceException("Mayo source document is missing.");
        }
        try {
            return MayoSourceDocument.valueOf(sourceDocument);
        } catch (IllegalArgumentException exception) {
            throw new FirestorePersistenceException("Mayo source document is invalid.", exception);
        }
    }

    private double[] optionalEmbedding(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof VectorValue vectorValue) {
            return vectorValue.toArray();
        }
        throw new FirestorePersistenceException("Mayo knowledge embedding is not a Firestore vector value.");
    }

    private Double optionalDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            double doubleValue = number.doubleValue();
            if (Double.isFinite(doubleValue)) {
                return doubleValue;
            }
        }
        throw new FirestorePersistenceException("Mayo knowledge vector distance is invalid.");
    }

    private Instant toInstant(Object value) {
        if (value instanceof Timestamp timestamp) {
            return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
        }
        if (value instanceof String stringValue && !stringValue.isBlank()) {
            try {
                return Instant.parse(stringValue);
            } catch (DateTimeParseException exception) {
                throw new FirestorePersistenceException("Mayo knowledge timestamp is invalid.", exception);
            }
        }
        return null;
    }

    private Timestamp toTimestamp(Instant instant) {
        if (instant == null) {
            return null;
        }
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    private String chunkId(DocumentSnapshot snapshot, Map<String, Object> data) {
        String documentId = toStringValue(snapshot.getId());
        if (documentId == null || documentId.isBlank()) {
            throw new FirestorePersistenceException("Mayo knowledge Firestore document ID is missing.");
        }
        String storedChunkId = optionalString(data.get("chunkId"));
        if (storedChunkId == null) {
            return documentId;
        }
        if (!storedChunkId.equals(documentId)) {
            throw new FirestorePersistenceException("Mayo knowledge chunkId does not match Firestore document ID.");
        }
        return documentId;
    }

    private FirestorePersistenceException invalidInt(String field) {
        return new FirestorePersistenceException(
                "Mayo knowledge numeric field is missing or invalid: " + field + ".");
    }
}
