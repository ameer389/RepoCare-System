package com.repocare.backend.ai.knowledge.mayo.persistence;

import java.util.List;
import java.util.Optional;

public interface MayoVectorKnowledgeRepository {

    /** Read-only projection; document ID and stored chunkId must agree. No vectors are loaded. */
    List<StoredChunkIdentity> listStoredChunkIdentities();

    record StoredChunkIdentity(String documentId, String chunkId, String source,
            String sourceDocument, String sourceVersion) {
    }

    Optional<MayoKnowledgeChunkDocument> findByChunkId(String chunkId);

    MayoKnowledgeChunkDocument upsert(MayoKnowledgeChunkDocument document);

    List<MayoKnowledgeSearchResult> findNearest(double[] queryEmbedding, int topK);
}
