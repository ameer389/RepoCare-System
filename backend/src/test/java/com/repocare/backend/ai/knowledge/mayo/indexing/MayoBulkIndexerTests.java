package com.repocare.backend.ai.knowledge.mayo.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.google.api.gax.rpc.ApiException;
import com.google.api.gax.rpc.StatusCode;
import com.repocare.backend.RepoCareBackendApplication;
import com.repocare.backend.ai.embedding.*;
import com.repocare.backend.ai.knowledge.mayo.*;
import com.repocare.backend.ai.knowledge.mayo.persistence.*;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

class MayoBulkIndexerTests {
    @TempDir Path directory;
    private final MayoKnowledgeIngestionService ingestion = mock(MayoKnowledgeIngestionService.class);
    private final MayoVectorKnowledgeRepository repository = mock(MayoVectorKnowledgeRepository.class);
    private final EmbeddingProvider provider = mock(EmbeddingProvider.class);
    private final Map<String, MayoKnowledgeChunkDocument> stored = new LinkedHashMap<>();
    private final List<Duration> waits = new ArrayList<>();
    private final List<String> output = new ArrayList<>();
    private final MayoKnowledgeChunk standard = chunk("standard", MayoSourceDocument.STANDARD);
    private final MayoKnowledgeChunk interpretive = chunk("interpretive", MayoSourceDocument.INTERPRETIVE);
    private MayoKnowledgeIndexingService indexing;
    private MayoBulkIndexer.Configuration configuration;

    @BeforeEach
    void setup() throws Exception {
        Path pdf = Files.createFile(directory.resolve("input.pdf"));
        configuration = new MayoBulkIndexer.Configuration(pdf, " v1 ", pdf, " v1 ", directory.resolve("report.txt"));
        when(ingestion.ingest(pdf, MayoSourceDocument.STANDARD, "v1")).thenReturn(List.of(standard));
        when(ingestion.ingest(pdf, MayoSourceDocument.INTERPRETIVE, "v1")).thenReturn(List.of(interpretive));
        when(repository.findByChunkId(anyString())).thenAnswer(call -> Optional.ofNullable(stored.get(call.getArgument(0))));
        when(repository.upsert(any())).thenAnswer(call -> {
            MayoKnowledgeChunkDocument document = call.getArgument(0);
            stored.put(document.chunkId(), document);
            return document;
        });
        when(repository.listStoredChunkIdentities()).thenAnswer(call -> stored.values().stream()
                .map(doc -> new MayoVectorKnowledgeRepository.StoredChunkIdentity(doc.chunkId(), doc.chunkId(),
                        doc.source(), doc.sourceDocument().name(), doc.sourceVersion())).toList());
        when(provider.embed(anyString())).thenReturn(embedding());
        indexing = new MayoKnowledgeIndexingService(provider, repository);
    }

    @Test
    void happyPathUsesBothSourcesInOrderAndVerifiesWithoutExtraEmbeddings() throws Exception {
        var result = run();
        assertThat(result.status()).isEqualTo(MayoBulkIndexer.State.COMPLETED);
        assertThat(result.expected()).isEqualTo(2);
        assertThat(result.newlyIndexed()).isEqualTo(2);
        assertThat(result.alreadyCurrent()).isZero();
        assertThat(result.verified()).isEqualTo(2);
        assertThat(result.missing()).isZero();
        assertThat(result.failedChunks()).isZero();
        assertThat(stored.keySet()).containsExactly("standard", "interpretive");
        verify(provider, times(2)).embed(anyString());
        verify(repository, times(2)).listStoredChunkIdentities();
        verify(repository, times(2)).findByChunkId("standard");
        verify(repository, times(2)).findByChunkId("interpretive");
        assertThat(waits).containsExactly(Duration.ofSeconds(5), Duration.ofSeconds(5));
        assertThat(Files.readString(configuration.reportPath())).isEqualTo(result.text());
        assertThat(result.text()).contains("Technical verification: PASS", "DEFERRED TO PHASE 9")
                .doesNotContain("PRIVATE_RAW_TEXT", "SECRET", "0.123456789");
    }

    @Test
    void allCurrentHasNoEmbeddingOrPacing() {
        stored.put(standard.chunkId(), document(standard));
        stored.put(interpretive.chunkId(), document(interpretive));
        var result = run();
        assertThat(result.status()).isEqualTo(MayoBulkIndexer.State.COMPLETED);
        assertThat(result.alreadyCurrent()).isEqualTo(2);
        assertThat(result.newlyIndexed()).isZero();
        verifyNoInteractions(provider);
        assertThat(waits).isEmpty();
    }

    @Test
    void partialResumeAndNewWorkerRestartOnlyEmbedMissingChunks() {
        stored.put(standard.chunkId(), document(standard));
        var first = run();
        var second = run();
        assertThat(first.newlyIndexed()).isEqualTo(1);
        assertThat(first.alreadyCurrent()).isEqualTo(1);
        assertThat(second.newlyIndexed()).isZero();
        assertThat(second.alreadyCurrent()).isEqualTo(2);
        verify(provider).embed(anyString());
        assertThat(waits).containsExactly(Duration.ofSeconds(5));
    }

    @Test
    void restartAfterFailedRunRetainsPersistedProgress() {
        when(provider.embed(anyString())).thenReturn(embedding()).thenThrow(failure(EmbeddingProviderException.Reason.AUTHENTICATION));
        assertThat(run().status()).isEqualTo(MayoBulkIndexer.State.FAILED);
        doReturn(embedding()).when(provider).embed(anyString());
        var result = run();
        assertThat(result.status()).isEqualTo(MayoBulkIndexer.State.COMPLETED);
        assertThat(result.alreadyCurrent()).isEqualTo(1);
        assertThat(result.newlyIndexed()).isEqualTo(1);
    }

    @Test
    void rateLimitRetriesSameChunkCapsIndefinitelyAndResetsOnSuccess() {
        AtomicInteger calls = new AtomicInteger();
        when(provider.embed(anyString())).thenAnswer(call -> {
            int n = calls.incrementAndGet();
            if (n <= 9 || n == 11) {
                assertThat(stored.size()).isEqualTo(n == 11 ? 1 : 0);
                throw failure(EmbeddingProviderException.Reason.RATE_LIMIT);
            }
            return embedding();
        });
        var result = run();
        assertThat(result.status()).isEqualTo(MayoBulkIndexer.State.COMPLETED);
        assertThat(result.rateLimitEvents()).isEqualTo(10);
        assertThat(waits).containsExactly(Duration.ofMinutes(1), Duration.ofMinutes(2), Duration.ofMinutes(5),
                Duration.ofMinutes(10), Duration.ofMinutes(30), Duration.ofMinutes(60), Duration.ofMinutes(60),
                Duration.ofMinutes(60), Duration.ofMinutes(60), Duration.ofSeconds(5), Duration.ofMinutes(1), Duration.ofSeconds(5));
        verify(repository, times(11)).findByChunkId("standard");
        verify(repository, times(3)).findByChunkId("interpretive");
    }

    @ParameterizedTest
    @EnumSource(value = EmbeddingProviderException.Reason.class, names = {"NETWORK_ERROR", "PROVIDER_ERROR"})
    void transientProviderFailuresRetryThenSucceed(EmbeddingProviderException.Reason reason) {
        when(provider.embed(anyString())).thenThrow(failure(reason)).thenReturn(embedding());
        assertThat(run().status()).isEqualTo(MayoBulkIndexer.State.COMPLETED);
        assertThat(waits).containsExactly(Duration.ofSeconds(5), Duration.ofSeconds(5), Duration.ofSeconds(5));
    }

    @ParameterizedTest
    @EnumSource(value = EmbeddingProviderException.Reason.class, names = {"NETWORK_ERROR", "PROVIDER_ERROR", "INVALID_RESPONSE"})
    void boundedRetriesFailSafely(EmbeddingProviderException.Reason reason) {
        when(provider.embed(anyString())).thenThrow(failure(reason));
        var result = run();
        assertThat(result.status()).isEqualTo(MayoBulkIndexer.State.FAILED);
        assertThat(result.failedChunks()).isEqualTo(1);
        int retries = reason == EmbeddingProviderException.Reason.INVALID_RESPONSE ? 1 : 4;
        assertThat(result.transientRetries()).isEqualTo(retries);
        verify(provider, times(retries + 1)).embed(anyString());
        assertThat(stored).isEmpty();
        assertThat(result.text()).doesNotContain("SECRET", "PRIVATE_RAW_TEXT");
        if (retries == 4) {
            assertThat(waits).containsExactly(Duration.ofSeconds(5), Duration.ofSeconds(15), Duration.ofSeconds(30), Duration.ofSeconds(60));
        }
    }

    @ParameterizedTest
    @EnumSource(value = EmbeddingProviderException.Reason.class, names = {"AUTHENTICATION", "CONFIGURATION", "INVALID_REQUEST"})
    void fatalProviderReasonsFailFast(EmbeddingProviderException.Reason reason) {
        when(provider.embed(anyString())).thenThrow(failure(reason));
        assertThat(run().status()).isEqualTo(MayoBulkIndexer.State.FAILED);
        verify(provider).embed(anyString());
        assertThat(waits).isEmpty();
    }

    @Test
    void missingPdfAndDirectoryFailBeforeAnyProviderCall() {
        for (Path bad : List.of(directory.resolve("missing.pdf"), directory)) {
            configuration = new MayoBulkIndexer.Configuration(bad, "v1", bad, "v1", configuration.reportPath());
            assertThat(run().status()).isEqualTo(MayoBulkIndexer.State.FAILED);
        }
        verifyNoInteractions(provider, ingestion, repository);
    }

    @Test
    void blankVersionFailsBeforeIngestion() {
        configuration = new MayoBulkIndexer.Configuration(configuration.standardPdf(), "  ", configuration.interpretivePdf(), "v1", configuration.reportPath());
        assertThat(run().status()).isEqualTo(MayoBulkIndexer.State.FAILED);
        verifyNoInteractions(provider, ingestion);
    }

    @Test
    void unreadableRegularPdfFailsBeforeIngestion() {
        try (var files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            files.when(() -> Files.isReadable(configuration.standardPdf())).thenReturn(false);
            assertThat(run().text()).contains("PDF must be an existing readable regular file");
            verifyNoInteractions(provider, ingestion, repository);
        }
    }

    @Test
    void reportBoundsConflictSamplesAndCountsAllConflicts() {
        var identities = java.util.stream.IntStream.range(0, 20)
                .mapToObj(i -> new MayoVectorKnowledgeRepository.StoredChunkIdentity("old-" + i,
                        "old-" + i, MayoKnowledgeSource.SOURCE, "STANDARD", "old")).toList();
        when(repository.listStoredChunkIdentities()).thenReturn(identities);
        assertThat(run().text()).contains("20; sample IDs: [old-0, old-1, old-2, old-3, old-4]")
                .doesNotContain("old-5");
        verifyNoInteractions(provider);
    }

    @Test
    void malformedDocumentFailsClosedWithoutRetryOrEmbedding() {
        when(repository.findByChunkId(anyString())).thenThrow(new FirestorePersistenceException("malformed SECRET"));
        var result = run();
        assertThat(result.status()).isEqualTo(MayoBulkIndexer.State.FAILED);
        assertThat(result.transientRetries()).isZero();
        assertThat(result.text()).doesNotContain("SECRET");
        verifyNoInteractions(provider);
    }

    @Test
    void secondIngestionFailurePreventsAllEmbeddings() {
        when(ingestion.ingest(any(), eq(MayoSourceDocument.INTERPRETIVE), anyString()))
                .thenThrow(new MayoKnowledgeIngestionException("SECRET PRIVATE_RAW_TEXT"));
        var result = run();
        assertThat(result.status()).isEqualTo(MayoBulkIndexer.State.FAILED);
        assertThat(result.text()).doesNotContain("SECRET", "PRIVATE_RAW_TEXT");
        verifyNoInteractions(provider, repository);
    }

    @Test
    void emptyIngestionFailsBeforeEmbedding() {
        when(ingestion.ingest(any(), eq(MayoSourceDocument.INTERPRETIVE), anyString())).thenReturn(List.of());
        assertThat(run().status()).isEqualTo(MayoBulkIndexer.State.FAILED);
        verifyNoInteractions(provider);
    }

    @Test
    void duplicateIdsAcrossDocumentsFailBeforeEmbedding() {
        when(ingestion.ingest(any(), eq(MayoSourceDocument.INTERPRETIVE), anyString()))
                .thenReturn(List.of(chunk("standard", MayoSourceDocument.INTERPRETIVE)));
        assertThat(run().text()).contains("Duplicate expected chunk ID");
        verifyNoInteractions(provider, repository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"version", "stale", "malformed", "idMismatch", "source", "missingId"})
    void staleAndMalformedIdentitiesFailBeforeProvider(String problem) {
        var identity = new MayoVectorKnowledgeRepository.StoredChunkIdentity(
                problem.equals("stale") ? "stale" : "standard",
                problem.equals("missingId") ? null : problem.equals("idMismatch") ? "other" : "standard",
                problem.equals("source") ? null : MayoKnowledgeSource.SOURCE,
                problem.equals("malformed") ? "UNKNOWN" : "STANDARD", problem.equals("version") ? "old" : "v1");
        when(repository.listStoredChunkIdentities()).thenReturn(List.of(identity));
        assertThat(run().text()).contains("Stored corpus conflicts", "1; sample IDs");
        verifyNoInteractions(provider);
    }

    @Test
    void finalVerificationExaminesEveryChunkAndDetectsMissingWithoutEmbedding() {
        when(repository.findByChunkId(anyString())).thenReturn(Optional.empty());
        var result = run();
        assertThat(result.status()).isEqualTo(MayoBulkIndexer.State.FAILED);
        assertThat(result.missing()).isEqualTo(2);
        assertThat(result.verified()).isZero();
        verify(provider, times(2)).embed(anyString());
        verify(repository, times(2)).findByChunkId("standard");
        verify(repository, times(2)).findByChunkId("interpretive");
    }

    @Test
    void finalIdentityScanDetectsConcurrentStaleCorpus() {
        when(repository.listStoredChunkIdentities()).thenReturn(List.of(), List.of(
                new MayoVectorKnowledgeRepository.StoredChunkIdentity("stale", "stale", MayoKnowledgeSource.SOURCE, "STANDARD", "v1")));
        assertThat(run().status()).isEqualTo(MayoBulkIndexer.State.FAILED);
    }

    @Test
    void processLockRefusesSecondRunAndIsReleasedAfterFailure() throws Exception {
        try (var channel = FileChannel.open(lockPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                var lock = channel.lock()) {
            assertThat(run().text()).contains("Another Mayo Bulk Indexer is already running.");
            verifyNoInteractions(provider, repository, ingestion);
        }
        assertThat(run().status()).isEqualTo(MayoBulkIndexer.State.COMPLETED);
    }

    @Test
    void invalidSingleChunkResultFailsWithoutAdvancing() {
        indexing = mock(MayoKnowledgeIndexingService.class);
        when(indexing.index(anyList(), any())).thenReturn(new MayoKnowledgeIndexingResult(1, 1, 0, 1, 1, 0));
        assertThat(run().text()).contains("Unexpected single-chunk indexing result");
        verify(indexing).index(List.of(standard), new MayoKnowledgeIndexingOptions(1, false));
    }

    @Test
    void transientFirestoreWriteFailureMayReembedButNeverLosesProgress() {
        AtomicInteger writes = new AtomicInteger();
        doAnswer(call -> {
            if (writes.getAndIncrement() == 0) throw persistenceFailure(StatusCode.Code.UNAVAILABLE);
            MayoKnowledgeChunkDocument doc = call.getArgument(0);
            stored.put(doc.chunkId(), doc);
            return doc;
        }).when(repository).upsert(any());
        var result = run();
        assertThat(result.status()).isEqualTo(MayoBulkIndexer.State.COMPLETED);
        assertThat(result.transientRetries()).isEqualTo(1);
        verify(provider, times(3)).embed(anyString());
    }

    @Test
    void transientIdentityReadsAreBoundedAndPermissionErrorsAreNotRetried() {
        doThrow(persistenceFailure(StatusCode.Code.UNAVAILABLE)).when(repository).listStoredChunkIdentities();
        assertThat(run().transientRetries()).isEqualTo(4);
        verify(repository, times(5)).listStoredChunkIdentities();
        doThrow(persistenceFailure(StatusCode.Code.PERMISSION_DENIED)).when(repository).listStoredChunkIdentities();
        assertThat(run().transientRetries()).isZero();
        verifyNoInteractions(provider);
    }

    @Test
    void interruptedWaitRestoresFlagAndStopsWithoutFalseCompletion() {
        when(provider.embed(anyString())).thenThrow(failure(EmbeddingProviderException.Reason.RATE_LIMIT));
        try {
            var worker = new MayoBulkIndexer(ingestion, indexing, repository, delay -> { throw new InterruptedException(); }, Clock.systemUTC(), output::add);
            assertThat(worker.run(configuration, lockPath()).status()).isEqualTo(MayoBulkIndexer.State.FAILED);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            verify(provider).embed(anyString());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void failedReportExportDoesNotInvalidateCompletedCorpus() {
        configuration = new MayoBulkIndexer.Configuration(configuration.standardPdf(), "v1", configuration.interpretivePdf(), "v1", directory);
        assertThat(run().status()).isEqualTo(MayoBulkIndexer.State.COMPLETED);
        assertThat(output).anyMatch(line -> line.contains("WARNING: TXT report export failed"));
    }

    @Test
    void environmentPathsAndVersionsAreTrimmed() {
        var config = MayoBulkIndexer.Configuration.from(Map.of("MAYO_STANDARD_PDF", " a.pdf ",
                "MAYO_STANDARD_VERSION", " v1 ", "MAYO_INTERPRETIVE_PDF", " b.pdf ", "MAYO_INTERPRETIVE_VERSION", " v2 "));
        assertThat(config.standardPdf()).isEqualTo(Path.of("a.pdf"));
        assertThat(config.interpretivePdf()).isEqualTo(Path.of("b.pdf"));
        assertThat(config.standardVersion()).isEqualTo("v1");
        assertThat(config.interpretiveVersion()).isEqualTo("v2");
        assertThat(config.reportPath()).isEqualTo(Path.of("target/mayo-bulk-indexer-report.txt"));
    }

    @Test
    void headlessLazyContextNeedsNoAnthropicOrCloudCredentialsForPreflight() {
        try (var context = new SpringApplicationBuilder(RepoCareBackendApplication.class)
                .web(WebApplicationType.NONE).lazyInitialization(true)
                .run("--ANTHROPIC_API_KEY=", "--GEMINI_API_KEY=", "--spring.profiles.active=bulk-test",
                        "--logging.level.root=WARN", "--logging.level.org.springframework.boot=OFF")) {
            assertThat(context.getBean(MayoBulkIndexer.class)).isNotNull();
            assertThat(context.getBeanFactory().containsSingleton("aiProvider")).isFalse();
            assertThat(context.getBeanFactory().containsSingleton("embeddingProvider")).isFalse();
            assertThat(context.getBeanFactory().containsSingleton("firestore")).isFalse();
        }
    }

    @Test
    void springWiredBulkRunCompletesWithoutInitializingAnthropic() {
        try (var context = new SpringApplicationBuilder(RepoCareBackendApplication.class)
                .web(WebApplicationType.NONE).lazyInitialization(true)
                .initializers(app -> app.addBeanFactoryPostProcessor(factory -> {
                    factory.registerSingleton("mayoKnowledgeIngestionService", ingestion);
                    factory.registerSingleton("firestoreMayoVectorKnowledgeRepository", repository);
                    factory.registerSingleton("embeddingProvider", provider);
                }))
                .run("--ANTHROPIC_API_KEY=", "--spring.profiles.active=bulk-test",
                        "--logging.level.org.springframework.boot=OFF")) {
            // All-current corpus exercises real Spring wiring without the production sleeper.
            stored.put(standard.chunkId(), document(standard));
            stored.put(interpretive.chunkId(), document(interpretive));
            var result = context.getBean(MayoBulkIndexer.class).run(configuration, lockPath());
            assertThat(result.status()).isEqualTo(MayoBulkIndexer.State.COMPLETED);
            assertThat(context.getBeanFactory().containsSingleton("aiProvider")).isFalse();
            assertThat(context.getBeanFactory().containsSingleton("firestore")).isFalse();
            verifyNoInteractions(provider);
        }
    }

    private MayoBulkIndexer.Report run() {
        return new MayoBulkIndexer(ingestion, indexing, repository, waits::add, Clock.systemUTC(), output::add)
                .run(configuration, lockPath());
    }

    private Path lockPath() { return directory.resolve("worker.lock"); }

    private static MayoKnowledgeChunk chunk(String id, MayoSourceDocument source) {
        return new MayoKnowledgeChunk(id, MayoKnowledgeSource.SOURCE, source, "v1", "TEST", "Test", "SECTION",
                1, 1, 1, null, null, "PRIVATE_RAW_TEXT " + id, "hash-" + id);
    }

    private static EmbeddingResult embedding() { return new EmbeddingResult("gemini-embedding-2", 1536, new double[1536]); }

    private static MayoKnowledgeChunkDocument document(MayoKnowledgeChunk chunk) {
        return new MayoKnowledgeChunkDocumentMapper().toDocument(chunk, embedding(),
                EmbeddingInputHash.sha256(new MayoEmbeddingInputFormatter().formatDocument(chunk)));
    }

    private static EmbeddingProviderException failure(EmbeddingProviderException.Reason reason) {
        return new EmbeddingProviderException(reason, "SECRET PRIVATE_RAW_TEXT 0.123456789");
    }

    private static FirestorePersistenceException persistenceFailure(StatusCode.Code code) {
        ApiException api = mock(ApiException.class);
        StatusCode status = mock(StatusCode.class);
        when(api.getStatusCode()).thenReturn(status);
        when(status.getCode()).thenReturn(code);
        return new FirestorePersistenceException("SECRET", api);
    }
}
