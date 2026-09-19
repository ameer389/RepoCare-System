package com.repocare.backend.ai.knowledge.mayo.indexing;

import com.repocare.backend.ai.embedding.EmbeddingInputHash;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.embedding.MayoEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocumentMapper;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!test")
public class MayoKnowledgeIndexingService {

    private final EmbeddingProvider embeddingProvider;
    private final MayoVectorKnowledgeRepository repository;
    private final MayoEmbeddingInputFormatter formatter;
    private final MayoKnowledgeChunkDocumentMapper mapper;

    @Autowired
    public MayoKnowledgeIndexingService(
            EmbeddingProvider embeddingProvider,
            MayoVectorKnowledgeRepository repository
    ) {
        this(embeddingProvider, repository, new MayoEmbeddingInputFormatter(), new MayoKnowledgeChunkDocumentMapper());
    }

    MayoKnowledgeIndexingService(
            EmbeddingProvider embeddingProvider,
            MayoVectorKnowledgeRepository repository,
            MayoEmbeddingInputFormatter formatter,
            MayoKnowledgeChunkDocumentMapper mapper
    ) {
        this.embeddingProvider = embeddingProvider;
        this.repository = repository;
        this.formatter = formatter;
        this.mapper = mapper;
    }

    public MayoKnowledgeIndexingResult index(
            List<MayoKnowledgeChunk> chunks,
            MayoKnowledgeIndexingOptions options
    ) {
        if (chunks == null) {
            throw new IllegalArgumentException("Mayo knowledge chunks are required.");
        }
        if (options == null) {
            throw new IllegalArgumentException("Mayo knowledge indexing options are required.");
        }

        int considered = Math.min(chunks.size(), options.limit());
        validateConsideredChunks(chunks.subList(0, considered));

        int alreadyIndexed = 0;
        int wouldEmbed = 0;
        int embedded = 0;
        int persisted = 0;

        for (MayoKnowledgeChunk chunk : chunks.subList(0, considered)) {
            String preparedText = formatter.formatDocument(chunk);
            String embeddingInputHash = EmbeddingInputHash.sha256(preparedText);
            Optional<MayoKnowledgeChunkDocument> existing = repository.findByChunkId(chunk.chunkId());
            if (isCurrent(existing, chunk, embeddingInputHash)) {
                alreadyIndexed++;
                continue;
            }

            wouldEmbed++;
            if (options.dryRun()) {
                continue;
            }

            EmbeddingResult embedding = embeddingProvider.embed(preparedText);
            MayoKnowledgeChunkDocument document = mapper.toDocument(chunk, embedding, embeddingInputHash);
            repository.upsert(document);
            embedded++;
            persisted++;
        }

        return new MayoKnowledgeIndexingResult(
                chunks.size(),
                considered,
                alreadyIndexed,
                wouldEmbed,
                embedded,
                persisted);
    }

    private boolean isCurrent(Optional<MayoKnowledgeChunkDocument> existing, MayoKnowledgeChunk expected,
            String embeddingInputHash) {
        return existing
                .filter(document -> expected.equals(new MayoKnowledgeChunk(
                        document.chunkId(), document.source(), document.sourceDocument(), document.sourceVersion(),
                        document.testId(), document.testName(), document.section(), document.chunkPart(),
                        document.pageStart(), document.pageEnd(), document.biomarkerCode(), document.panel(),
                        document.text(), document.contentHash())))
                .filter(MayoKnowledgeChunkDocument::hasCompleteEmbedding)
                .filter(document -> embeddingInputHash.equals(document.embeddingInputHash()))
                .filter(document -> MayoKnowledgeChunkDocumentMapper.EMBEDDING_MODEL.equals(document.embeddingModel()))
                .filter(document -> document.embeddingDimensions() == MayoKnowledgeChunkDocumentMapper.EMBEDDING_DIMENSIONS)
                .isPresent();
    }

    private void validateConsideredChunks(List<MayoKnowledgeChunk> chunks) {
        for (MayoKnowledgeChunk chunk : chunks) {
            if (chunk == null) {
                throw new IllegalArgumentException(
                        "Mayo knowledge chunks must not contain null values in the considered indexing range.");
            }
        }
    }
}
