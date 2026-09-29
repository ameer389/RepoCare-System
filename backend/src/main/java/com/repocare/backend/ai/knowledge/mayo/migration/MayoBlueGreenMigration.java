package com.repocare.backend.ai.knowledge.mayo.migration;

import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingProviderException;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.embedding.MayoEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeSource;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocumentMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Firestore/provider-independent core for the one-way Mayo r2 corpus build.
 *
 * <p>The deliberately asymmetric ports are a safety boundary: source has no mutation operation and every target
 * write carries the pinned target collection. Cutover and source deletion are intentionally absent.</p>
 */
public final class MayoBlueGreenMigration {
    public static final String PROJECT = "repocare-dev";
    public static final String DATABASE = "(default)";
    public static final String SOURCE_COLLECTION = "mayoKnowledgeChunks";
    public static final String TARGET_COLLECTION = "mayoKnowledgeChunks_r2";
    public static final String MODEL = MayoKnowledgeChunkDocumentMapper.EMBEDDING_MODEL;
    public static final int DIMENSIONS = MayoKnowledgeChunkDocumentMapper.EMBEDDING_DIMENSIONS;
    public static final String PARSER_REVISION = "mayo-parser-v2";
    public static final String CORPUS_REVISION = "r2";
    public static final String EXECUTE_ACK = "I_UNDERSTAND_REPOCARE_DEV_R2_WRITE";
    public static final int DEFAULT_BATCH_SIZE = 200;

    private MayoBlueGreenMigration() {
    }

    public enum Action { COPY_VERIFIED_VECTOR, REEMBED_CHANGED_INPUT, EMBED_NEW }
    public enum State { PLANNED, PREFLIGHT_VERIFIED, BUILDING, VERIFYING, READY, FAILED }

    public record Config(String project, String database, String sourceCollection, String targetCollection,
            String manifestHash, int expectedCount, String embeddingModel, int embeddingDimensions, int batchSize,
            boolean emulatorConfigured, boolean execute, String acknowledgement, String ownerToken) {
        public Config {
            requireNonBlank(manifestHash, "Expected manifest hash is required.");
            requireNonBlank(ownerToken, "A durable run owner token is required.");
            if (expectedCount < 1) throw new IllegalArgumentException("Expected count must be positive.");
            if (batchSize < 1 || batchSize > 250) throw new IllegalArgumentException("Batch size must be 1..250.");
        }

        public void validateStaticGuards() {
            if (!PROJECT.equals(project)) throw new MigrationFailure("WRONG_PROJECT");
            if (!DATABASE.equals(database)) throw new MigrationFailure("WRONG_DATABASE");
            if (emulatorConfigured) throw new MigrationFailure("EMULATOR_BLOCKED");
            if (!SOURCE_COLLECTION.equals(sourceCollection)) throw new MigrationFailure("WRONG_SOURCE_COLLECTION");
            if (!TARGET_COLLECTION.equals(targetCollection)) throw new MigrationFailure("WRONG_TARGET_COLLECTION");
            if (sourceCollection.equals(targetCollection)) throw new MigrationFailure("SOURCE_EQUALS_TARGET");
            if (!MODEL.equals(embeddingModel)) throw new MigrationFailure("WRONG_EMBEDDING_MODEL");
            if (DIMENSIONS != embeddingDimensions) throw new MigrationFailure("WRONG_EMBEDDING_DIMENSIONS");
            if (execute && !EXECUTE_ACK.equals(acknowledgement)) throw new MigrationFailure("EXECUTION_NOT_ACKNOWLEDGED");
        }
    }

    /** The manifest is authoritative and may be backed by a streaming/re-openable file. */
    public interface Manifest {
        String hash();
        int size();
        Iterable<Entry> entries();
        Optional<Entry> find(String chunkId);
        int sourceSize();
        Iterable<MayoKnowledgeChunk> sourceEntries();
        Optional<MayoKnowledgeChunk> findSource(String chunkId);
    }

    public record Entry(MayoKnowledgeChunk chunk, String embeddingInputHash, Action action) {
        public Entry {
            if (chunk == null) throw new IllegalArgumentException("Manifest chunk is required.");
            requireNonBlank(chunk.chunkId(), "Manifest chunk ID is required.");
            requireNonBlank(embeddingInputHash, "Embedding input hash is required.");
            if (action == null) throw new IllegalArgumentException("Migration action is required.");
        }
    }

    /** Read-only by construction. There is no source write/delete capability. */
    public interface SourceCorpusReader {
        String collection();
        List<MayoKnowledgeChunkDocument> readCandidates(String chunkId);
        SourcePage scanAfter(String exclusiveChunkId, int limit);
    }

    public record SourcePage(List<MayoKnowledgeChunkDocument> documents, String lastId, boolean hasMore) {
        public SourcePage { documents = List.copyOf(documents); }
    }

    /** All mutation is isolated behind a target-specific capability. */
    public interface TargetCorpusStore {
        String collection();
        Optional<TargetDocument> read(String chunkId);
        Page scanAfter(String exclusiveChunkId, int limit);
        void writeBatch(String collection, List<TargetDocument> documents);
    }

    public record Page(List<TargetDocument> documents, String lastId, boolean hasMore) {
        public Page { documents = List.copyOf(documents); }
    }

    public record TargetDocument(MayoKnowledgeChunk chunk, String embeddingInputHash, String embeddingModel,
            int embeddingDimensions, double[] embedding, String parserRevision, String corpusRevision,
            String manifestHash) {
        public TargetDocument {
            if (chunk == null) throw new IllegalArgumentException("Target chunk is required.");
            requireNonBlank(embeddingInputHash, "Target embedding input hash is required.");
            requireNonBlank(embeddingModel, "Target embedding model is required.");
            requireNonBlank(parserRevision, "Target parser revision is required.");
            requireNonBlank(corpusRevision, "Target corpus revision is required.");
            requireNonBlank(manifestHash, "Target manifest hash is required.");
            embedding = embedding == null ? null : embedding.clone();
        }
        @Override public double[] embedding() { return embedding == null ? null : embedding.clone(); }
    }

    public interface BuildStateStore {
        /** Must be atomic. A different owner must never acquire a non-terminal compatible build. */
        BuildState acquire(BuildIdentity identity, String ownerToken);
        BuildState update(String ownerToken, State state, Counters counters, String failureCategory, Instant now);
        BuildState current();
    }

    public record BuildIdentity(String manifestHash, String sourceCollection, String targetCollection,
            int expectedCount, String embeddingModel, int embeddingDimensions, String parserRevision,
            String corpusRevision) { }

    public record Counters(long expected, long copied, long reembedded, long newEmbedded,
            long skippedAlreadyValid, long failed, long verified) {
        /** Action totals account for every valid target document; skipped is informational only. */
        public long completed() { return copied + reembedded + newEmbedded; }
        public long remaining() { return Math.max(0, expected - completed()); }
        Counters copy() { return new Counters(expected, copied + 1, reembedded, newEmbedded, skippedAlreadyValid, failed, verified); }
        Counters reembed() { return new Counters(expected, copied, reembedded + 1, newEmbedded, skippedAlreadyValid, failed, verified); }
        Counters fresh() { return new Counters(expected, copied, reembedded, newEmbedded + 1, skippedAlreadyValid, failed, verified); }
        Counters fail() { return new Counters(expected, copied, reembedded, newEmbedded, skippedAlreadyValid, failed + 1, verified); }
        Counters verified(long count) { return new Counters(expected, copied, reembedded, newEmbedded, skippedAlreadyValid, failed, count); }
    }

    public record BuildState(BuildIdentity identity, String ownerToken, State state, Counters counters,
            Instant startedAt, Instant updatedAt, Instant completedAt, String failureCategory) { }

    public record Plan(long copy, long reembed, long embedNew, long alreadyValid, long repairVector,
            long targetDocuments) {
        public long totalActions() { return copy + reembed + embedNew; }
    }

    public interface Sleeper { void sleep(Duration duration) throws InterruptedException; }
    public static final class TransientStoreFailure extends RuntimeException {
        public TransientStoreFailure(String message) { super(message); }
    }
    public static final class MigrationFailure extends RuntimeException {
        public MigrationFailure(String category) { super(category); }
    }

    public static final class Engine {
        private static final Duration[] RETRY_DELAYS = {Duration.ZERO, Duration.ofSeconds(5),
                Duration.ofSeconds(15), Duration.ofSeconds(30), Duration.ofSeconds(60)};
        private final Config config;
        private final Manifest manifest;
        private final SourceCorpusReader source;
        private final TargetCorpusStore target;
        private final EmbeddingProvider embeddings;
        private final BuildStateStore states;
        private final Sleeper sleeper;
        private final Clock clock;
        private final Consumer<String> log;
        private final MayoEmbeddingInputFormatter formatter = new MayoEmbeddingInputFormatter();

        public Engine(Config config, Manifest manifest, SourceCorpusReader source, TargetCorpusStore target,
                EmbeddingProvider embeddings, BuildStateStore states, Sleeper sleeper, Clock clock,
                Consumer<String> log) {
            this.config = Objects.requireNonNull(config);
            this.manifest = Objects.requireNonNull(manifest);
            this.source = Objects.requireNonNull(source);
            this.target = Objects.requireNonNull(target);
            this.embeddings = embeddings;
            this.states = states;
            this.sleeper = Objects.requireNonNull(sleeper);
            this.clock = Objects.requireNonNull(clock);
            this.log = Objects.requireNonNull(log);
        }

        /** Read-only planning: never acquires state, writes a target, or invokes the provider. */
        public Plan dryRun() {
            log.accept("PREFLIGHT_STARTED");
            preflight(false);
            log.accept("TARGET_INVENTORY_STARTED");
            TargetInspection inspection = scanTargetPrecondition();
            EnumMap<Action, Long> planned = actionCounts();
            long reconciled = 0;
            for (Entry entry : manifest.entries()) {
                reconciled++;
                progress("RECONCILIATION_PROGRESS", reconciled, manifest.size());
            }
            for (Action action : Action.values()) {
                planned.compute(action, (ignored, count) -> count
                        - inspection.exact().get(action) - inspection.repair().get(action));
            }
            Plan result = new Plan(planned.get(Action.COPY_VERIFIED_VECTOR),
                    planned.get(Action.REEMBED_CHANGED_INPUT), planned.get(Action.EMBED_NEW),
                    total(inspection.exact()), total(inspection.repair()), inspection.targetDocuments());
            log.accept("DRY_RUN_COMPLETED target=" + inspection.targetDocuments()
                    + ", alreadyValid=" + result.alreadyValid() + ", repairVector=" + result.repairVector());
            return result;
        }

        private EnumMap<Action, Long> actionCounts() {
            EnumMap<Action, Long> counts = zeroActions();
            for (Entry entry : manifest.entries()) counts.compute(entry.action(), (ignored, count) -> count + 1);
            return counts;
        }

        public BuildState execute() {
            if (!config.execute()) throw new MigrationFailure("EXECUTE_FLAG_REQUIRED");
            BuildState state = null;
            Counters counters = new Counters(config.expectedCount(), 0, 0, 0, 0, 0, 0);
            try {
                preflight(true);
                BuildIdentity identity = identity();
                // Target safety is established before the first durable write, including the ledger acquisition.
                TargetInspection inspection = scanTargetPrecondition();
                state = states.acquire(identity, config.ownerToken());
                counters = reconciledCounters(inspection, state.counters());
                if (state.state() == State.READY) {
                    Verification verification = new Verifier(config, manifest, target).verify();
                    return states.update(config.ownerToken(), State.READY,
                            counters.verified(verification.verified()), null, clock.instant());
                }
                states.update(config.ownerToken(), State.PREFLIGHT_VERIFIED, counters, null, clock.instant());
                states.update(config.ownerToken(), State.BUILDING, counters, null, clock.instant());
                List<Pending> batch = new ArrayList<>(config.batchSize());
                for (Entry entry : manifest.entries()) {
                    interrupted();
                    Optional<TargetDocument> existing = retryStore(() -> target.read(entry.chunk().chunkId()));
                    if (existing.isPresent()) {
                        validateExistingMetadata(existing.get(), entry);
                        if (exact(existing.get(), entry)) {
                            continue;
                        }
                    }
                    TargetDocument document = build(entry);
                    batch.add(new Pending(document, entry.action()));
                    if (batch.size() == config.batchSize()) {
                        counters = commit(batch, counters);
                        batch.clear();
                    }
                }
                if (!batch.isEmpty()) counters = commit(batch, counters);
                states.update(config.ownerToken(), State.VERIFYING, counters, null, clock.instant());
                Verification verification = new Verifier(config, manifest, target).verify();
                counters = counters.verified(verification.verified());
                return states.update(config.ownerToken(), State.READY, counters, null, clock.instant());
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                return failState(counters, "INTERRUPTED");
            } catch (RuntimeException failure) {
                return failState(counters, safeCategory(failure));
            }
        }

        private Counters reconciledCounters(TargetInspection inspection, Counters durable) {
            return new Counters(config.expectedCount(),
                    inspection.exact().get(Action.COPY_VERIFIED_VECTOR),
                    inspection.exact().get(Action.REEMBED_CHANGED_INPUT),
                    inspection.exact().get(Action.EMBED_NEW),
                    total(inspection.exact()), durable.failed(), 0);
        }

        private BuildState failState(Counters counters, String category) {
            if (states == null) throw new MigrationFailure(category);
            try { return states.update(config.ownerToken(), State.FAILED, counters.fail(), category, clock.instant()); }
            catch (RuntimeException stateFailure) { throw new MigrationFailure(category); }
        }

        private void preflight(boolean executing) {
            config.validateStaticGuards();
            if (!config.manifestHash().equals(manifest.hash())) throw new MigrationFailure("MANIFEST_HASH_MISMATCH");
            if (manifest.size() != config.expectedCount()) throw new MigrationFailure("MANIFEST_COUNT_MISMATCH");
            if (!SOURCE_COLLECTION.equals(source.collection())) throw new MigrationFailure("SOURCE_CAPABILITY_MISMATCH");
            if (!TARGET_COLLECTION.equals(target.collection())) throw new MigrationFailure("TARGET_CAPABILITY_MISMATCH");
            validateManifest();
            scanSourcePrecondition();
            log.accept("PREFLIGHT_VERIFIED");
            if (executing && (embeddings == null || states == null)) throw new MigrationFailure("EXECUTION_DEPENDENCY_MISSING");
        }

        private void scanSourcePrecondition() {
            log.accept("SOURCE_INVENTORY_STARTED expected=" + manifest.sourceSize());
            long count = 0;
            String after = null;
            while (true) {
                String cursor = after;
                SourcePage page = retryStore(() -> source.scanAfter(cursor, config.batchSize()));
                for (MayoKnowledgeChunkDocument document : page.documents()) {
                    MayoKnowledgeChunk expected = manifest.findSource(document.chunkId())
                            .orElseThrow(() -> new MigrationFailure("SOURCE_UNKNOWN_DOCUMENT"));
                    MayoKnowledgeChunk actual = sourceChunk(document);
                    if (!expected.equals(actual)) throw new MigrationFailure("SOURCE_INVENTORY_METADATA_MISMATCH");
                    String expectedInput = com.repocare.backend.ai.embedding.EmbeddingInputHash.sha256(
                            formatter.formatDocument(expected));
                    if (!expectedInput.equals(document.embeddingInputHash()))
                        throw new MigrationFailure("SOURCE_INVENTORY_INPUT_HASH_MISMATCH");
                    if (!MODEL.equals(document.embeddingModel()) || document.embeddingDimensions() != DIMENSIONS)
                        throw new MigrationFailure("SOURCE_INVENTORY_EMBEDDING_IDENTITY_MISMATCH");
                    validateVector(document.embedding());
                    count++;
                    if (count > manifest.sourceSize()) throw new MigrationFailure("SOURCE_INVENTORY_COUNT_MISMATCH");
                }
                progress("SOURCE_INVENTORY_PROGRESS", count, manifest.sourceSize());
                if (!page.hasMore()) break;
                if (page.lastId() == null || page.lastId().equals(after))
                    throw new MigrationFailure("SOURCE_PAGING_STALLED");
                after = page.lastId();
            }
            if (count != manifest.sourceSize()) throw new MigrationFailure("SOURCE_INVENTORY_COUNT_MISMATCH");
            log.accept("SOURCE_INVENTORY_COMPLETED processed=" + count);
        }

        private void validateManifest() {
            Set<String> ids = new HashSet<>(Math.max(16, manifest.size() * 2));
            int count = 0;
            for (Entry entry : manifest.entries()) {
                count++;
                MayoKnowledgeChunk chunk = entry.chunk();
                if (!ids.add(chunk.chunkId())) throw new MigrationFailure("DUPLICATE_MANIFEST_ID");
                if (!MayoKnowledgeSource.SOURCE.equals(chunk.source()) || chunk.sourceDocument() == null
                        || chunk.sourceVersion() == null || chunk.sourceVersion().isBlank()
                        || chunk.testName() == null || chunk.testName().isBlank()
                        || chunk.section() == null || chunk.section().isBlank()
                        || chunk.text() == null || chunk.text().isBlank() || chunk.contentHash() == null
                        || chunk.chunkPart() < 1 || chunk.pageStart() < 1 || chunk.pageEnd() < chunk.pageStart()) {
                    throw new MigrationFailure("MALFORMED_MANIFEST_ENTRY");
                }
                String actualContent = com.repocare.backend.ai.embedding.EmbeddingInputHash.sha256(chunk.text());
                if (!actualContent.equals(chunk.contentHash())) throw new MigrationFailure("MANIFEST_CONTENT_HASH_MISMATCH");
                String actualInput = com.repocare.backend.ai.embedding.EmbeddingInputHash.sha256(formatter.formatDocument(chunk));
                if (!actualInput.equals(entry.embeddingInputHash())) throw new MigrationFailure("MANIFEST_INPUT_HASH_MISMATCH");
            }
            if (count != manifest.size()) throw new MigrationFailure("INCOMPLETE_MANIFEST");
        }

        private TargetInspection scanTargetPrecondition() {
            long count = 0;
            String after = null;
            String previous = null;
            EnumMap<Action, Long> exact = zeroActions();
            EnumMap<Action, Long> repair = zeroActions();
            do {
                String cursor = after;
                Page page = retryStore(() -> target.scanAfter(cursor, config.batchSize()));
                for (TargetDocument document : page.documents()) {
                    String id = document.chunk().chunkId();
                    if (previous != null && id.compareTo(previous) <= 0)
                        throw new MigrationFailure("TARGET_PAGINATION_NOT_STRICTLY_ORDERED");
                    previous = id;
                    Entry expected = manifest.find(document.chunk().chunkId())
                            .orElseThrow(() -> new MigrationFailure("TARGET_EXTRA_DOCUMENT"));
                    validateExistingMetadata(document, expected);
                    EnumMap<Action, Long> destination = exact(document, expected) ? exact : repair;
                    destination.compute(expected.action(), (ignored, value) -> value + 1);
                    count++;
                    if (count > config.expectedCount()) throw new MigrationFailure("TARGET_COUNT_EXCEEDS_MANIFEST");
                }
                progress("TARGET_INVENTORY_PROGRESS", count, config.expectedCount());
                after = page.lastId();
                if (!page.hasMore()) break;
                if (after == null || after.isBlank()) throw new MigrationFailure("TARGET_PAGING_STALLED");
            } while (true);
            log.accept("TARGET_INVENTORY_COMPLETED processed=" + count);
            return new TargetInspection(Map.copyOf(exact), Map.copyOf(repair), count);
        }

        private static EnumMap<Action, Long> zeroActions() {
            EnumMap<Action, Long> counts = new EnumMap<>(Action.class);
            for (Action action : Action.values()) counts.put(action, 0L);
            return counts;
        }

        private static long total(Map<Action, Long> counts) {
            return counts.values().stream().mapToLong(Long::longValue).sum();
        }

        private void progress(String event, long processed, long expected) {
            if (processed == 0 || processed == expected || processed % 2_000 == 0)
                log.accept(event + " processed=" + processed + ", expected=" + expected);
        }

        private TargetDocument build(Entry entry) throws InterruptedException {
            double[] vector;
            if (entry.action() == Action.COPY_VERIFIED_VECTOR) vector = validateCopy(entry).embedding();
            else vector = retryEmbedding(formatter.formatDocument(entry.chunk())).values();
            validateVector(vector);
            return new TargetDocument(entry.chunk(), entry.embeddingInputHash(), MODEL, DIMENSIONS, vector,
                    PARSER_REVISION, CORPUS_REVISION, config.manifestHash());
        }

        private MayoKnowledgeChunkDocument validateCopy(Entry entry) {
            if (entry.action() != Action.COPY_VERIFIED_VECTOR) throw new MigrationFailure("INVALID_COPY_ACTION");
            List<MayoKnowledgeChunkDocument> candidates = retryStore(() -> source.readCandidates(entry.chunk().chunkId()));
            if (candidates.size() != 1) throw new MigrationFailure(candidates.isEmpty() ? "SOURCE_DOCUMENT_MISSING" : "DUPLICATE_SOURCE_ID");
            MayoKnowledgeChunkDocument sourceDocument = candidates.get(0);
            MayoKnowledgeChunk expected = entry.chunk();
            MayoKnowledgeChunk actual = sourceChunk(sourceDocument);
            if (!expected.equals(actual)) throw new MigrationFailure("SOURCE_METADATA_MISMATCH");
            if (!entry.embeddingInputHash().equals(sourceDocument.embeddingInputHash())) throw new MigrationFailure("SOURCE_INPUT_HASH_MISMATCH");
            if (!MODEL.equals(sourceDocument.embeddingModel())) throw new MigrationFailure("SOURCE_MODEL_MISMATCH");
            if (DIMENSIONS != sourceDocument.embeddingDimensions()) throw new MigrationFailure("SOURCE_DIMENSIONS_MISMATCH");
            validateVector(sourceDocument.embedding());
            return sourceDocument;
        }

        private Counters commit(List<Pending> pending, Counters counters) {
            List<TargetDocument> documents = pending.stream().map(Pending::document).toList();
            retryStore(() -> { target.writeBatch(config.targetCollection(), documents); return null; });
            for (Pending item : pending) counters = switch (item.action()) {
                case COPY_VERIFIED_VECTOR -> counters.copy();
                case REEMBED_CHANGED_INPUT -> counters.reembed();
                case EMBED_NEW -> counters.fresh();
            };
            states.update(config.ownerToken(), State.BUILDING, counters, null, clock.instant());
            log.accept("committed=" + counters.completed() + ", remaining=" + counters.remaining());
            return counters;
        }

        private EmbeddingResult retryEmbedding(String input) throws InterruptedException {
            RuntimeException last = null;
            for (Duration delay : RETRY_DELAYS) {
                interrupted();
                if (!delay.isZero()) sleeper.sleep(delay);
                try {
                    EmbeddingResult result = embeddings.embed(input);
                    if (!MODEL.equals(result.model()) || result.dimensions() != DIMENSIONS) throw new MigrationFailure("INVALID_PROVIDER_RESULT");
                    validateVector(result.values());
                    return result;
                } catch (EmbeddingProviderException failure) {
                    last = failure;
                    if (failure.reason() != EmbeddingProviderException.Reason.RATE_LIMIT
                            && failure.reason() != EmbeddingProviderException.Reason.NETWORK_ERROR
                            && failure.reason() != EmbeddingProviderException.Reason.PROVIDER_ERROR) throw failure;
                }
            }
            throw last;
        }

        private <T> T retryStore(Operation<T> operation) {
            RuntimeException last = null;
            for (int attempt = 0; attempt < RETRY_DELAYS.length; attempt++) {
                if (attempt > 0) {
                    log.accept("FIRESTORE_RETRY_WAIT attempt=" + (attempt + 1) + ", delaySeconds="
                            + RETRY_DELAYS[attempt].toSeconds() + ", category=" + last.getMessage());
                    try { sleeper.sleep(RETRY_DELAYS[attempt]); }
                    catch (InterruptedException failure) {
                        Thread.currentThread().interrupt();
                        throw new MigrationFailure("INTERRUPTED");
                    }
                }
                try { return operation.run(); }
                catch (TransientStoreFailure failure) { last = failure; }
            }
            throw last;
        }

        private void validateExistingMetadata(TargetDocument actual, Entry expected) {
            if (!config.manifestHash().equals(actual.manifestHash())) throw new MigrationFailure("TARGET_MANIFEST_MISMATCH");
            if (!expected.chunk().equals(actual.chunk()) || !expected.embeddingInputHash().equals(actual.embeddingInputHash())
                    || !MODEL.equals(actual.embeddingModel()) || actual.embeddingDimensions() != DIMENSIONS
                    || !PARSER_REVISION.equals(actual.parserRevision()) || !CORPUS_REVISION.equals(actual.corpusRevision())) {
                throw new MigrationFailure("TARGET_METADATA_MISMATCH");
            }
        }

        private boolean exact(TargetDocument actual, Entry expected) {
            validateExistingMetadata(actual, expected);
            try { validateVector(actual.embedding()); return true; }
            catch (MigrationFailure failure) { return false; }
        }

        private static void validateVector(double[] vector) {
            if (vector == null) throw new MigrationFailure("VECTOR_MISSING");
            if (vector.length != DIMENSIONS) throw new MigrationFailure("VECTOR_DIMENSIONS_INVALID");
            for (double value : vector) if (!Double.isFinite(value)) throw new MigrationFailure("VECTOR_NON_FINITE");
        }

        private static MayoKnowledgeChunk sourceChunk(MayoKnowledgeChunkDocument document) {
            return new MayoKnowledgeChunk(document.chunkId(), document.source(), document.sourceDocument(),
                    document.sourceVersion(), document.testId(), document.testName(), document.section(),
                    document.chunkPart(), document.pageStart(), document.pageEnd(), document.biomarkerCode(),
                    document.panel(), document.text(), document.contentHash());
        }

        private BuildIdentity identity() {
            return new BuildIdentity(config.manifestHash(), config.sourceCollection(), config.targetCollection(),
                    config.expectedCount(), MODEL, DIMENSIONS, PARSER_REVISION, CORPUS_REVISION);
        }

        private static String safeCategory(RuntimeException failure) {
            return failure instanceof MigrationFailure ? failure.getMessage()
                    : failure instanceof EmbeddingProviderException provider ? "PROVIDER_" + provider.reason()
                    : failure instanceof TransientStoreFailure ? "STORE_RETRY_EXHAUSTED" : "MIGRATION_FAILURE";
        }

        private static void interrupted() throws InterruptedException {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        }

        private record Pending(TargetDocument document, Action action) { }
        private record TargetInspection(Map<Action, Long> exact, Map<Action, Long> repair,
                long targetDocuments) { }
        @FunctionalInterface private interface Operation<T> { T run(); }
    }

    /** Independent exact-set verifier. It cannot write, embed, or alter build state. */
    public static final class Verifier {
        private final Config config;
        private final Manifest manifest;
        private final TargetCorpusStore target;

        public Verifier(Config config, Manifest manifest, TargetCorpusStore target) {
            this.config = config; this.manifest = manifest; this.target = target;
        }

        public Verification verify() {
            config.validateStaticGuards();
            Set<String> seen = new HashSet<>(Math.max(16, manifest.size() * 2));
            long verified = 0;
            String after = null;
            while (true) {
                Page page = target.scanAfter(after, config.batchSize());
                for (TargetDocument actual : page.documents()) {
                    Entry expected = manifest.find(actual.chunk().chunkId())
                            .orElseThrow(() -> new MigrationFailure("VERIFY_EXTRA_ID"));
                    if (!seen.add(actual.chunk().chunkId())) throw new MigrationFailure("VERIFY_DUPLICATE_ID");
                    verifyDocument(config, expected, actual);
                    verified++;
                }
                if (!page.hasMore()) break;
                if (page.lastId() == null || page.lastId().equals(after)) throw new MigrationFailure("VERIFY_PAGING_STALLED");
                after = page.lastId();
            }
            if (verified != config.expectedCount() || seen.size() != manifest.size()) throw new MigrationFailure("VERIFY_ID_SET_MISMATCH");
            for (Entry entry : manifest.entries()) if (!seen.contains(entry.chunk().chunkId())) throw new MigrationFailure("VERIFY_MISSING_ID");
            return new Verification(verified, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        private static void verifyDocument(Config config, Entry expected, TargetDocument actual) {
            if (!expected.chunk().equals(actual.chunk())) throw new MigrationFailure("VERIFY_METADATA_MISMATCH");
            if (!expected.embeddingInputHash().equals(actual.embeddingInputHash())) throw new MigrationFailure("VERIFY_INPUT_HASH_MISMATCH");
            if (!config.manifestHash().equals(actual.manifestHash())) throw new MigrationFailure("VERIFY_MANIFEST_MISMATCH");
            if (!MODEL.equals(actual.embeddingModel())) throw new MigrationFailure("VERIFY_MODEL_MISMATCH");
            if (actual.embeddingDimensions() != DIMENSIONS) throw new MigrationFailure("VERIFY_DIMENSIONS_MISMATCH");
            if (!PARSER_REVISION.equals(actual.parserRevision())) throw new MigrationFailure("VERIFY_PARSER_REVISION_MISMATCH");
            if (!CORPUS_REVISION.equals(actual.corpusRevision())) throw new MigrationFailure("VERIFY_CORPUS_REVISION_MISMATCH");
            Engine.validateVector(actual.embedding());
        }
    }

    public record Verification(long verified, long missingIds, long extraIds, long wrongMetadata,
            long wrongContentHash, long wrongInputHash, long missingVectors, long wrongModel, long wrongDimensions) { }

    private static void requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(message);
    }
}
