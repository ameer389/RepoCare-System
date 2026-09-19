package com.repocare.backend.ai.knowledge.mayo.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.ai.embedding.EmbeddingInputHash;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingProviderException;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.embedding.MayoEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocumentMapper;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class MayoKnowledgeIndexingServiceTests {

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"chunkId", "source", "sourceDocument", "sourceVersion",
            "testId", "testName", "section", "chunkPart", "pageStart", "pageEnd", "biomarkerCode", "panel",
            "text", "contentHash"})
    void mismatchedMetadataIsNeverCurrentEvenWithMatchingEmbeddingHash(String field) throws Exception {
        MayoKnowledgeChunk expected = chunk("chunk-1");
        MayoKnowledgeChunkDocument matching = currentDocument(expected);
        var components = MayoKnowledgeChunkDocument.class.getRecordComponents();
        Object[] values = new Object[components.length];
        Class<?>[] types = new Class<?>[components.length];
        for (int i = 0; i < components.length; i++) {
            var component = components[i];
            types[i] = component.getType();
            values[i] = component.getAccessor().invoke(matching);
            if (component.getName().equals(field)) {
                values[i] = component.getType() == int.class ? (Integer) values[i] + 1
                        : component.getType() == MayoSourceDocument.class ? MayoSourceDocument.INTERPRETIVE
                        : "different";
            }
        }
        MayoKnowledgeChunkDocument stale = MayoKnowledgeChunkDocument.class.getDeclaredConstructor(types).newInstance(values);
        when(repository.findByChunkId(expected.chunkId())).thenReturn(Optional.of(stale));
        var result = service.index(List.of(expected), new MayoKnowledgeIndexingOptions(1, true));
        assertThat(result.alreadyIndexed()).isZero();
        assertThat(result.wouldEmbed()).isEqualTo(1);
        verifyNoInteractions(embeddingProvider);
    }

    private final EmbeddingProvider embeddingProvider = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository repository = mock(MayoVectorKnowledgeRepository.class);
    private final MayoEmbeddingInputFormatter formatter = new MayoEmbeddingInputFormatter();
    private final MayoKnowledgeChunkDocumentMapper mapper = new MayoKnowledgeChunkDocumentMapper();
    private final MayoKnowledgeIndexingService service = new MayoKnowledgeIndexingService(
            embeddingProvider,
            repository,
            formatter,
            mapper);

    @Test
    void rejectsNullInputsAndInvalidLimits() {
        MayoKnowledgeIndexingOptions validOptions = new MayoKnowledgeIndexingOptions(1, false);

        assertThatThrownBy(() -> service.index(null, validOptions))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("chunks");
        assertThatThrownBy(() -> service.index(List.of(chunk("chunk-1")), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("options");
        assertThatThrownBy(() -> new MayoKnowledgeIndexingOptions(0, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("between 1 and 500");
        assertThatThrownBy(() -> new MayoKnowledgeIndexingOptions(501, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("between 1 and 500");
    }

    @Test
    void nullFirstConsideredChunkIsRejectedBeforeSideEffects() {
        List<MayoKnowledgeChunk> chunks = Arrays.asList((MayoKnowledgeChunk) null);

        assertThatThrownBy(() -> service.index(chunks, new MayoKnowledgeIndexingOptions(1, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("null values");

        verifyNoInteractions(repository, embeddingProvider);
    }

    @Test
    void nullAfterValidChunkWithinConsideredRangeIsRejectedBeforeSideEffects() {
        List<MayoKnowledgeChunk> chunks = Arrays.asList(chunk("chunk-1"), null);

        assertThatThrownBy(() -> service.index(chunks, new MayoKnowledgeIndexingOptions(2, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("null values");

        verifyNoInteractions(repository, embeddingProvider);
    }

    @Test
    void nullAfterConfiguredLimitDoesNotAffectInvocation() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        List<MayoKnowledgeChunk> chunks = Arrays.asList(chunk, null);
        when(repository.findByChunkId("chunk-1")).thenReturn(Optional.empty());
        when(embeddingProvider.embed(anyString())).thenReturn(embeddingResult());

        MayoKnowledgeIndexingResult result = service.index(chunks, new MayoKnowledgeIndexingOptions(1, false));

        assertThat(result.inputChunks()).isEqualTo(2);
        assertThat(result.considered()).isEqualTo(1);
        assertThat(result.alreadyIndexed()).isZero();
        assertThat(result.wouldEmbed()).isEqualTo(1);
        assertThat(result.embedded()).isEqualTo(1);
        assertThat(result.persisted()).isEqualTo(1);
        verify(repository).findByChunkId("chunk-1");
        verify(embeddingProvider).embed(anyString());
        verify(repository).upsert(any());
    }

    @Test
    void emptyInputReturnsZeroCounts() {
        MayoKnowledgeIndexingResult result = service.index(List.of(), new MayoKnowledgeIndexingOptions(500, false));

        assertThat(result.inputChunks()).isZero();
        assertThat(result.considered()).isZero();
        assertThat(result.alreadyIndexed()).isZero();
        assertThat(result.wouldEmbed()).isZero();
        assertThat(result.embedded()).isZero();
        assertThat(result.persisted()).isZero();
        verifyNoInteractions(repository, embeddingProvider);
    }

    @Test
    void enforcesLimitWithoutConsideringTheFullInput() {
        List<MayoKnowledgeChunk> chunks = chunks(10);
        when(repository.findByChunkId(anyString())).thenReturn(Optional.empty());

        MayoKnowledgeIndexingResult result = service.index(chunks, new MayoKnowledgeIndexingOptions(3, true));

        assertThat(result.inputChunks()).isEqualTo(10);
        assertThat(result.considered()).isEqualTo(3);
        assertThat(result.wouldEmbed()).isEqualTo(3);
        verify(repository).findByChunkId("chunk-1");
        verify(repository).findByChunkId("chunk-2");
        verify(repository).findByChunkId("chunk-3");
        verify(repository, never()).findByChunkId("chunk-4");
        verify(embeddingProvider, never()).embed(anyString());
        verify(repository, never()).upsert(any());
    }

    @Test
    void preservesInputOrderWhenIndexing() {
        List<MayoKnowledgeChunk> chunks = chunks(3);
        when(repository.findByChunkId(anyString())).thenReturn(Optional.empty());
        when(embeddingProvider.embed(anyString())).thenReturn(embeddingResult());

        service.index(chunks, new MayoKnowledgeIndexingOptions(3, false));

        InOrder order = inOrder(repository, embeddingProvider);
        for (MayoKnowledgeChunk chunk : chunks) {
            String preparedText = formatter.formatDocument(chunk);
            order.verify(repository).findByChunkId(chunk.chunkId());
            order.verify(embeddingProvider).embed(preparedText);
            order.verify(repository).upsert(org.mockito.ArgumentMatchers.argThat(document ->
                    chunk.chunkId().equals(document.chunkId())));
        }
    }

    @Test
    void missingChunkIsEmbeddedAndPersistedWithFormattedHash() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        when(repository.findByChunkId("chunk-1")).thenReturn(Optional.empty());
        when(embeddingProvider.embed(anyString())).thenReturn(embeddingResult());
        ArgumentCaptor<String> preparedTextCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<MayoKnowledgeChunkDocument> documentCaptor =
                ArgumentCaptor.forClass(MayoKnowledgeChunkDocument.class);

        MayoKnowledgeIndexingResult result = service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false));

        verify(embeddingProvider).embed(preparedTextCaptor.capture());
        verify(repository).upsert(documentCaptor.capture());
        String preparedText = preparedTextCaptor.getValue();
        assertThat(preparedText).isEqualTo(formatter.formatDocument(chunk));
        assertThat(documentCaptor.getValue().embeddingInputHash())
                .isEqualTo(EmbeddingInputHash.sha256(preparedText));
        assertThat(result.alreadyIndexed()).isZero();
        assertThat(result.wouldEmbed()).isEqualTo(1);
        assertThat(result.embedded()).isEqualTo(1);
        assertThat(result.persisted()).isEqualTo(1);
    }

    @Test
    void currentChunkIsSkippedWithoutProviderOrWrite() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        when(repository.findByChunkId("chunk-1")).thenReturn(Optional.of(currentDocument(chunk)));

        MayoKnowledgeIndexingResult result = service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false));

        assertThat(result.alreadyIndexed()).isEqualTo(1);
        assertThat(result.wouldEmbed()).isZero();
        assertThat(result.embedded()).isZero();
        assertThat(result.persisted()).isZero();
        verify(embeddingProvider, never()).embed(anyString());
        verify(repository, never()).upsert(any());
    }

    @Test
    void changedEmbeddingInputHashReindexes() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        when(repository.findByChunkId("chunk-1"))
                .thenReturn(Optional.of(document(chunk, "old-embedding-input-hash", "gemini-embedding-2", 1536, embedding())));
        when(embeddingProvider.embed(anyString())).thenReturn(embeddingResult());

        MayoKnowledgeIndexingResult result = service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false));

        assertThat(result.wouldEmbed()).isEqualTo(1);
        assertThat(result.embedded()).isEqualTo(1);
        assertThat(result.persisted()).isEqualTo(1);
        verify(embeddingProvider, times(1)).embed(anyString());
        verify(repository, times(1)).upsert(any());
    }

    @Test
    void staleEmbeddingModelReindexes() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        when(repository.findByChunkId("chunk-1"))
                .thenReturn(Optional.of(document(chunk, currentHash(chunk), "old-model", 1536, embedding())));
        when(embeddingProvider.embed(anyString())).thenReturn(embeddingResult());

        service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false));

        verify(embeddingProvider, times(1)).embed(anyString());
        verify(repository, times(1)).upsert(any());
    }

    @Test
    void staleEmbeddingDimensionsReindexes() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        when(repository.findByChunkId("chunk-1"))
                .thenReturn(Optional.of(document(chunk, currentHash(chunk), "gemini-embedding-2", 2, embedding(2))));
        when(embeddingProvider.embed(anyString())).thenReturn(embeddingResult());

        service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false));

        verify(embeddingProvider, times(1)).embed(anyString());
        verify(repository, times(1)).upsert(any());
    }

    @Test
    void incompleteEmbeddingReindexes() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        when(repository.findByChunkId("chunk-1"))
                .thenReturn(Optional.of(document(chunk, currentHash(chunk), "gemini-embedding-2", 1536, null)));
        when(embeddingProvider.embed(anyString())).thenReturn(embeddingResult());

        service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false));

        verify(embeddingProvider, times(1)).embed(anyString());
        verify(repository, times(1)).upsert(any());
    }

    @Test
    void dryRunForMissingChunkReportsWouldEmbedWithoutProviderOrWrite() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        when(repository.findByChunkId("chunk-1")).thenReturn(Optional.empty());

        MayoKnowledgeIndexingResult result = service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, true));

        assertThat(result.alreadyIndexed()).isZero();
        assertThat(result.wouldEmbed()).isEqualTo(1);
        assertThat(result.embedded()).isZero();
        assertThat(result.persisted()).isZero();
        verify(embeddingProvider, never()).embed(anyString());
        verify(repository, never()).upsert(any());
    }

    @Test
    void dryRunForCurrentChunkReportsSkipWithoutProviderOrWrite() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        when(repository.findByChunkId("chunk-1")).thenReturn(Optional.of(currentDocument(chunk)));

        MayoKnowledgeIndexingResult result = service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, true));

        assertThat(result.alreadyIndexed()).isEqualTo(1);
        assertThat(result.wouldEmbed()).isZero();
        assertThat(result.embedded()).isZero();
        assertThat(result.persisted()).isZero();
        verify(embeddingProvider, never()).embed(anyString());
        verify(repository, never()).upsert(any());
    }

    @Test
    void providerFailureIsNotRetriedOrPersisted() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        when(repository.findByChunkId("chunk-1")).thenReturn(Optional.empty());
        when(embeddingProvider.embed(anyString())).thenThrow(new EmbeddingProviderException(
                EmbeddingProviderException.Reason.RATE_LIMIT,
                "The embedding provider rate limit was reached."));

        assertThatThrownBy(() -> service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false)))
                .isInstanceOf(EmbeddingProviderException.class);
        verify(embeddingProvider, times(1)).embed(anyString());
        verify(repository, never()).upsert(any());
    }

    @Test
    void rerunSkipsAlreadyCurrentChunkAfterSuccessfulFirstRun() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        AtomicReference<Optional<MayoKnowledgeChunkDocument>> stored = new AtomicReference<>(Optional.empty());
        when(repository.findByChunkId("chunk-1")).thenAnswer(invocation -> stored.get());
        when(embeddingProvider.embed(anyString())).thenReturn(embeddingResult());
        when(repository.upsert(any())).thenAnswer(invocation -> {
            MayoKnowledgeChunkDocument document = invocation.getArgument(0);
            stored.set(Optional.of(document));
            return document;
        });

        MayoKnowledgeIndexingResult first = service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false));
        MayoKnowledgeIndexingResult second = service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false));

        assertThat(first.embedded()).isEqualTo(1);
        assertThat(first.persisted()).isEqualTo(1);
        assertThat(second.alreadyIndexed()).isEqualTo(1);
        assertThat(second.embedded()).isZero();
        assertThat(second.persisted()).isZero();
        verify(embeddingProvider, times(1)).embed(anyString());
        verify(repository, times(1)).upsert(any());
    }

    @Test
    void contentHashAloneIsNotFreshnessEvidence() {
        MayoKnowledgeChunk chunk = chunk("chunk-1", "Creatinine, Serum", "same-content-hash");
        MayoKnowledgeChunkDocument stale = document(
                chunk,
                "different-embedding-input-hash",
                "gemini-embedding-2",
                1536,
                embedding());
        when(repository.findByChunkId("chunk-1")).thenReturn(Optional.of(stale));
        when(embeddingProvider.embed(anyString())).thenReturn(embeddingResult());

        service.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false));

        assertThat(stale.contentHash()).isEqualTo(chunk.contentHash());
        verify(embeddingProvider, times(1)).embed(anyString());
        verify(repository, times(1)).upsert(any());
    }

    @Test
    void repeatedChunkIdWithinSameRunSkipsWhenRepositoryReflectsFirstUpsert() {
        MayoKnowledgeChunk chunk = chunk("chunk-1");
        AtomicReference<Optional<MayoKnowledgeChunkDocument>> stored = new AtomicReference<>(Optional.empty());
        when(repository.findByChunkId("chunk-1")).thenAnswer(invocation -> stored.get());
        when(embeddingProvider.embed(anyString())).thenReturn(embeddingResult());
        when(repository.upsert(any())).thenAnswer(invocation -> {
            MayoKnowledgeChunkDocument document = invocation.getArgument(0);
            stored.set(Optional.of(document));
            return document;
        });

        MayoKnowledgeIndexingResult result = service.index(
                List.of(chunk, chunk),
                new MayoKnowledgeIndexingOptions(2, false));

        assertThat(result.inputChunks()).isEqualTo(2);
        assertThat(result.considered()).isEqualTo(2);
        assertThat(result.alreadyIndexed()).isEqualTo(1);
        assertThat(result.wouldEmbed()).isEqualTo(1);
        assertThat(result.embedded()).isEqualTo(1);
        assertThat(result.persisted()).isEqualTo(1);
        verify(repository, times(2)).findByChunkId("chunk-1");
        verify(embeddingProvider, times(1)).embed(anyString());
        verify(repository, times(1)).upsert(any());
    }

    private List<MayoKnowledgeChunk> chunks(int count) {
        return java.util.stream.IntStream.rangeClosed(1, count)
                .mapToObj(index -> chunk("chunk-" + index))
                .toList();
    }

    private MayoKnowledgeChunk chunk(String chunkId) {
        return chunk(chunkId, "Creatinine, Serum", "content-hash-" + chunkId);
    }

    private MayoKnowledgeChunk chunk(String chunkId, String testName, String contentHash) {
        return new MayoKnowledgeChunk(
                chunkId,
                "MAYO_CLINIC_LABORATORIES",
                MayoSourceDocument.STANDARD,
                "2026-09-standard",
                "CRE",
                testName,
                "CLINICAL_INFORMATION",
                1,
                25,
                26,
                "CREATININE",
                "KFT",
                "Creatinine is used to assess kidney function.",
                contentHash);
    }

    private MayoKnowledgeChunkDocument currentDocument(MayoKnowledgeChunk chunk) {
        return document(chunk, currentHash(chunk), "gemini-embedding-2", 1536, embedding());
    }

    private MayoKnowledgeChunkDocument document(
            MayoKnowledgeChunk chunk,
            String embeddingInputHash,
            String embeddingModel,
            int embeddingDimensions,
            double[] embedding
    ) {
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
                embeddingModel,
                embeddingDimensions,
                embedding,
                null,
                null);
    }

    private String currentHash(MayoKnowledgeChunk chunk) {
        return EmbeddingInputHash.sha256(formatter.formatDocument(chunk));
    }

    private EmbeddingResult embeddingResult() {
        return new EmbeddingResult("gemini-embedding-2", 1536, embedding());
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
