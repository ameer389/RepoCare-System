package com.repocare.backend.ai.knowledge.mayo.migration;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeSource;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.BuildIdentity;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.BuildState;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.BuildStateStore;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.Config;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.Counters;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.Engine;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.Page;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.State;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.TargetCorpusStore;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.TargetDocument;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Run separately with -Xmx384m; the target intentionally stores no vectors in memory. */
class MayoBlueGreenMigrationLargeSyntheticTests {
    private static final int COUNT = 42_664;
    private static final Instant NOW = Instant.parse("2026-09-28T00:00:00Z");
    private static final double[] SHARED_VECTOR = vector();

    @Test
    void buildsResumesVerifiesAndRepeatsFullSizedCorpusWithBoundedVectorMemory() {
        List<MayoKnowledgeChunk> chunks = new ArrayList<>(COUNT);
        for (int i = 0; i < COUNT; i++) chunks.add(chunk(i));
        MayoMigrationManifest manifest = MayoMigrationManifest.from(List.of(), chunks);
        CompactTarget target = new CompactTarget();
        MemoryState state = new MemoryState();
        Config config = new Config(MayoBlueGreenMigration.PROJECT, MayoBlueGreenMigration.DATABASE,
                MayoBlueGreenMigration.SOURCE_COLLECTION, MayoBlueGreenMigration.TARGET_COLLECTION,
                manifest.hash(), COUNT, MayoBlueGreenMigration.MODEL, MayoBlueGreenMigration.DIMENSIONS,
                MayoBlueGreenMigration.DEFAULT_BATCH_SIZE, false, true, MayoBlueGreenMigration.EXECUTE_ACK,
                "bounded-heap-owner");
        Engine engine = new Engine(config, manifest, new EmptySource(), target,
                ignored -> new EmbeddingResult(MayoBlueGreenMigration.MODEL, MayoBlueGreenMigration.DIMENSIONS,
                SHARED_VECTOR), state, ignored -> { }, Clock.fixed(NOW, ZoneOffset.UTC), ignored -> { });

        MayoBlueGreenMigration.Plan dryRun = engine.dryRun();
        assertThat(dryRun.embedNew()).isEqualTo(COUNT);
        assertThat(dryRun.targetDocuments()).isZero();
        assertThat(target.readCalls).isZero();
        assertThat(target.scanCalls).isOne();

        BuildState built = engine.execute();
        assertThat(built.state()).isEqualTo(State.READY);
        assertThat(built.counters().newEmbedded()).isEqualTo(COUNT);
        assertThat(built.counters().completed()).isEqualTo(COUNT);
        assertThat(built.counters().remaining()).isZero();
        assertThat(built.counters().verified()).isEqualTo(COUNT);
        assertThat(target.documents).hasSize(COUNT);
        assertThat(target.maxBatch).isLessThanOrEqualTo(MayoBlueGreenMigration.DEFAULT_BATCH_SIZE);

        int writes = target.writeCalls;
        BuildState repeated = engine.execute();
        assertThat(repeated.state()).isEqualTo(State.READY);
        assertThat(repeated.counters().newEmbedded()).isEqualTo(COUNT);
        assertThat(repeated.counters().completed()).isEqualTo(COUNT);
        assertThat(repeated.counters().skippedAlreadyValid()).isEqualTo(COUNT);
        assertThat(target.writeCalls).isEqualTo(writes);
    }

    private static MayoKnowledgeChunk chunk(int index) {
        String id = String.format("synthetic-%05d", index);
        String text = "bounded synthetic text " + index;
        return new MayoKnowledgeChunk(id, MayoKnowledgeSource.SOURCE, MayoSourceDocument.STANDARD, "2025",
                "test-" + index, "Synthetic " + index, "OVERVIEW", 1, 1, 1, null, null, text,
                com.repocare.backend.ai.embedding.EmbeddingInputHash.sha256(text));
    }

    private static double[] vector() {
        double[] values = new double[MayoBlueGreenMigration.DIMENSIONS];
        for (int i = 0; i < values.length; i++) values[i] = (i + 1.0) / values.length;
        return values;
    }

    private static final class EmptySource implements MayoBlueGreenMigration.SourceCorpusReader {
        @Override public String collection() { return MayoBlueGreenMigration.SOURCE_COLLECTION; }
        @Override public List<com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument>
                readCandidates(String id) { throw new AssertionError("new chunks must not read source"); }
        @Override public MayoBlueGreenMigration.SourcePage scanAfter(String id, int limit) {
            return new MayoBlueGreenMigration.SourcePage(List.of(), id, false);
        }
    }

    private static final class CompactTarget implements TargetCorpusStore {
        final TreeMap<String, TargetDocument> documents = new TreeMap<>();
        int writeCalls, maxBatch, readCalls, scanCalls;
        @Override public String collection() { return MayoBlueGreenMigration.TARGET_COLLECTION; }
        @Override public Optional<TargetDocument> read(String id) {
            readCalls++;
            return Optional.ofNullable(documents.get(id)).map(CompactTarget::hydrate);
        }
        @Override public Page scanAfter(String after, int limit) {
            scanCalls++;
            Map<String, TargetDocument> remaining = after == null ? documents : documents.tailMap(after, false);
            List<TargetDocument> page = remaining.values().stream().limit(limit).map(CompactTarget::hydrate).toList();
            String last = page.isEmpty() ? after : page.get(page.size() - 1).chunk().chunkId();
            boolean more = last != null && documents.higherKey(last) != null;
            return new Page(page, last, more);
        }
        @Override public void writeBatch(String collection, List<TargetDocument> batch) {
            if (!MayoBlueGreenMigration.TARGET_COLLECTION.equals(collection)) throw new AssertionError();
            writeCalls++; maxBatch = Math.max(maxBatch, batch.size());
            for (TargetDocument document : batch) documents.put(document.chunk().chunkId(), strip(document));
        }
        private static TargetDocument strip(TargetDocument d) {
            return new TargetDocument(d.chunk(), d.embeddingInputHash(), d.embeddingModel(), d.embeddingDimensions(),
                    null, d.parserRevision(), d.corpusRevision(), d.manifestHash());
        }
        private static TargetDocument hydrate(TargetDocument d) {
            return new TargetDocument(d.chunk(), d.embeddingInputHash(), d.embeddingModel(), d.embeddingDimensions(),
                    SHARED_VECTOR, d.parserRevision(), d.corpusRevision(), d.manifestHash());
        }
    }

    private static final class MemoryState implements BuildStateStore {
        BuildState value;
        @Override public BuildState acquire(BuildIdentity identity, String owner) {
            if (value == null) value = new BuildState(identity, owner, State.PLANNED,
                    new Counters(identity.expectedCount(), 0, 0, 0, 0, 0, 0), NOW, NOW, null, null);
            return value;
        }
        @Override public BuildState update(String owner, State state, Counters counters, String failure, Instant now) {
            value = new BuildState(value.identity(), owner, state, counters, value.startedAt(), now,
                    state == State.READY ? now : value.completedAt(), failure);
            return value;
        }
        @Override public BuildState current() { return value; }
    }
}
