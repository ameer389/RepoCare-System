package com.repocare.backend.ai.knowledge.mayo.persistence;

import java.util.List;
import java.util.Optional;

public interface MayoVectorKnowledgeRepository {

    Optional<MayoKnowledgeChunkDocument> findByChunkId(String chunkId);

    MayoKnowledgeChunkDocument upsert(MayoKnowledgeChunkDocument document);

    List<MayoKnowledgeSearchResult> findNearest(double[] queryEmbedding, int topK);
}
