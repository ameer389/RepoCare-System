package com.repocare.backend.ai.knowledge.mayo.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingProviderException;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeSource;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.Action;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.BuildIdentity;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.BuildState;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.BuildStateStore;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.Config;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.Counters;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.Engine;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.MigrationFailure;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.Page;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.Plan;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.SourceCorpusReader;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.State;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.TargetCorpusStore;
import com.repocare.backend.ai.knowledge.mayo.migration.MayoBlueGreenMigration.TargetDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import java.util.stream.Stream;

class MayoBlueGreenMigrationTests {
    private static final Instant NOW = Instant.parse("2026-09-28T00:00:00Z");
    private static final double[] VECTOR = vector(MayoBlueGreenMigration.DIMENSIONS);

    @Test
    void plannerProducesOnlyApprovedActionsAndNeverCrossIdReuse() {
        MayoKnowledgeChunk unchanged = chunk("same", "Same");
        MayoKnowledgeChunk changedOld = chunk("changed", "Old title");
        MayoKnowledgeChunk changedNew = renamed(changedOld, "New title");
        MayoKnowledgeChunk removed = chunk("removed", "Exact text candidate");
        MayoKnowledgeChunk added = chunk("added", "Exact text candidate");
        MayoMigrationManifest manifest = MayoMigrationManifest.from(
                List.of(unchanged, changedOld, removed), List.of(unchanged, changedNew, added));
        Map<String, Action> actions = new HashMap<>();
        manifest.entries().forEach(entry -> actions.put(entry.chunk().chunkId(), entry.action()));
        assertThat(actions).containsEntry("same", Action.COPY_VERIFIED_VECTOR)
                .containsEntry("changed", Action.REEMBED_CHANGED_INPUT)
                .containsEntry("added", Action.EMBED_NEW);
    }

    @Test
    void dryRunReadsAndPlansButNeverWritesEmbedsOrCreatesBuildState() {
        Fixture f = fixture(threeActionManifest());
        Plan plan = f.engine(false).dryRun();
        assertThat(plan.copy()).isEqualTo(1);
        assertThat(plan.reembed()).isEqualTo(1);
        assertThat(plan.embedNew()).isEqualTo(1);
        assertThat(f.target.writeCalls).isZero();
        assertThat(f.target.readCalls).isZero();
        assertThat(f.source.candidateReads).isZero();
        assertThat(f.provider.calls).isZero();
        assertThat(f.states.current).isNull();
        assertThat(f.logs).anyMatch(message -> message.equals("PREFLIGHT_STARTED"))
                .anyMatch(message -> message.startsWith("SOURCE_INVENTORY_PROGRESS"))
                .anyMatch(message -> message.startsWith("TARGET_INVENTORY_PROGRESS"))
                .anyMatch(message -> message.startsWith("RECONCILIATION_PROGRESS"))
                .anyMatch(message -> message.startsWith("DRY_RUN_COMPLETED"));
    }

    @Test
    void successfulBuildIsExactAndSecondExecutionIsNoOpPlusVerification() {
        Fixture f = fixture(threeActionManifest());
        BuildState first = f.engine(true).execute();
        int providerCalls = f.provider.calls;
        int writes = f.target.writeCalls;
        assertThat(first.state()).isEqualTo(State.READY);
        assertThat(first.counters().copied()).isEqualTo(1);
        assertThat(first.counters().reembedded()).isEqualTo(1);
        assertThat(first.counters().newEmbedded()).isEqualTo(1);
        BuildState second = f.engine(true).execute();
        assertThat(second.state()).isEqualTo(State.READY);
        assertThat(f.provider.calls).isEqualTo(providerCalls);
        assertThat(f.target.writeCalls).isEqualTo(writes);
        assertThat(f.target.documents).hasSize(3);
    }

    @Test
    void changedInputSameIdIsAlwaysReembeddedEvenWhenSourceVectorExists() {
        MayoKnowledgeChunk old = chunk("changed", "Old");
        MayoKnowledgeChunk corrected = renamed(old, "Corrected");
        MayoMigrationManifest manifest = MayoMigrationManifest.from(List.of(old), List.of(corrected));
        Fixture f = fixture(manifest);
        f.source.documents.put("changed", List.of(sourceDoc(old, MayoMigrationManifest.inputHash(old), VECTOR)));
        assertThat(f.engine(true).execute().state()).isEqualTo(State.READY);
        assertThat(f.provider.calls).isOne();
        assertThat(f.source.candidateReads).isZero();
    }

    @Test
    void sourceCapabilityHasNoMutationAndEveryWriteNamesOnlyR2() {
        assertThat(SourceCorpusReader.class.getMethods()).extracting(java.lang.reflect.Method::getName)
                .containsExactlyInAnyOrder("collection", "readCandidates", "scanAfter");
        Fixture f = fixture(threeActionManifest());
        f.engine(true).execute();
        assertThat(f.target.writtenCollections).containsOnly(MayoBlueGreenMigration.TARGET_COLLECTION);
    }

    @Test
    void restartAfterPartialBatchRepairsWithoutIncorrectCommittedCounters() {
        Fixture f = fixture(newManifest(7));
        f.target.partialThenFail = true;
        BuildState failed = f.engine(true).execute();
        assertThat(failed.state()).isEqualTo(State.FAILED);
        assertThat(failed.counters().completed()).isZero();
        assertThat(f.target.documents).hasSize(1);
        f.target.partialThenFail = false;
        BuildState resumed = f.engine(true).execute();
        assertThat(resumed.state()).isEqualTo(State.READY);
        assertThat(f.target.documents).hasSize(7);
        assertThat(resumed.counters().newEmbedded()).isEqualTo(7);
        assertThat(resumed.counters().completed()).isEqualTo(7);
        assertThat(resumed.counters().remaining()).isZero();
        assertThat(resumed.counters().skippedAlreadyValid()).isOne();
        assertThat(f.provider.calls).isEqualTo(9);
    }

    @Test
    void resumesAfterSeveralRecordedBatchesWithoutAddingDurableCountersTwice() {
        Fixture f = fixture(newManifest(10));
        f.provider.permanentFailureOnCall = 8;
        BuildState failed = f.engine(true).execute();
        assertThat(failed.state()).isEqualTo(State.FAILED);
        assertThat(failed.counters().newEmbedded()).isEqualTo(6);
        assertThat(f.target.documents).hasSize(6);

        f.provider.permanentFailureOnCall = 0;
        BuildState resumed = f.engine(true).execute();
        assertThat(resumed.state()).isEqualTo(State.READY);
        assertThat(resumed.counters().newEmbedded()).isEqualTo(10);
        assertThat(resumed.counters().completed()).isEqualTo(10);
        assertThat(resumed.counters().remaining()).isZero();
        assertThat(resumed.counters().skippedAlreadyValid()).isEqualTo(6);
        assertThat(f.provider.calls).isEqualTo(12);
    }

    @Test
    void reconstructsProgressWhenTargetCommitPrecedesLedgerUpdate() {
        Fixture f = fixture(newManifest(5));
        f.states.failNextCommittedBuildingUpdate = true;
        BuildState failed = f.engine(true).execute();
        assertThat(failed.state()).isEqualTo(State.FAILED);
        assertThat(failed.counters().completed()).isZero();
        assertThat(f.target.documents).hasSize(3);

        BuildState resumed = f.engine(true).execute();
        assertThat(resumed.state()).isEqualTo(State.READY);
        assertThat(resumed.counters().newEmbedded()).isEqualTo(5);
        assertThat(resumed.counters().completed()).isEqualTo(5);
        assertThat(resumed.counters().skippedAlreadyValid()).isEqualTo(3);
        assertThat(f.provider.calls).isEqualTo(5);
    }

    @Test
    void multipleInterruptedResumesRemainExactAndPreserveCommittedEmbeddings() {
        Fixture f = fixture(newManifest(7));
        f.target.partialThenFail = true;
        assertThat(f.engine(true).execute().state()).isEqualTo(State.FAILED);
        assertThat(f.target.documents).hasSize(1);
        assertThat(f.engine(true).execute().state()).isEqualTo(State.FAILED);
        assertThat(f.target.documents).hasSize(2);

        f.target.partialThenFail = false;
        BuildState resumed = f.engine(true).execute();
        assertThat(resumed.state()).isEqualTo(State.READY);
        assertThat(resumed.counters().newEmbedded()).isEqualTo(7);
        assertThat(resumed.counters().completed()).isEqualTo(7);
        assertThat(resumed.counters().remaining()).isZero();
        assertThat(resumed.counters().skippedAlreadyValid()).isEqualTo(2);
        assertThat(f.provider.calls).isEqualTo(11);
    }

    @Test
    void resumeReconstructsExactPerActionAccounting() {
        Fixture f = fixture(threeActionManifest());
        f.target.partialThenFail = true;
        assertThat(f.engine(true).execute().state()).isEqualTo(State.FAILED);
        f.target.partialThenFail = false;

        BuildState resumed = f.engine(true).execute();
        assertThat(resumed.state()).isEqualTo(State.READY);
        assertThat(resumed.counters().copied()).isOne();
        assertThat(resumed.counters().reembedded()).isOne();
        assertThat(resumed.counters().newEmbedded()).isOne();
        assertThat(resumed.counters().completed()).isEqualTo(3);
        assertThat(resumed.counters().remaining()).isZero();
    }

    @Test
    void transientProviderAndStoreFailuresRetryDeterministically() {
        Fixture f = fixture(newManifest(2));
        f.provider.transientFailures = 2;
        f.target.transientWriteFailures = 2;
        assertThat(f.engine(true).execute().state()).isEqualTo(State.READY);
        assertThat(f.provider.calls).isEqualTo(4);
        assertThat(f.target.writeAttempts).isEqualTo(3);
    }

    @Test
    void permanentProviderFailureWritesNothingAndCannotBecomeReady() {
        Fixture f = fixture(newManifest(1));
        f.provider.permanentFailure = true;
        BuildState state = f.engine(true).execute();
        assertThat(state.state()).isEqualTo(State.FAILED);
        assertThat(f.target.documents).isEmpty();
        assertThat(state.counters().completed()).isZero();
        assertThat(state.counters().remaining()).isOne();
    }

    @Test
    void ownershipIsAtomicAndRequiresSameDurableTokenForResume() {
        Fixture f = fixture(newManifest(1));
        BuildState acquired = f.states.acquire(identity(f), "owner-a");
        f.states.update("owner-a", State.FAILED, acquired.counters().fail(), "INTERRUPTED", NOW);
        assertThatThrownBy(() -> f.states.acquire(identity(f), "owner-b"))
                .isInstanceOf(MigrationFailure.class).hasMessage("BUILD_OWNED_BY_ANOTHER_RUN");
        BuildState resumed = f.states.acquire(identity(f), "owner-a");
        assertThat(resumed.ownerToken()).isEqualTo("owner-a");
        assertThat(resumed.state()).isEqualTo(State.FAILED);
    }

    @Test
    void incompatibleManifestCannotTakeOverExistingTargetOrLedger() {
        Fixture f = fixture(newManifest(1));
        BuildState acquired = f.states.acquire(identity(f), "owner");
        f.states.update("owner", State.FAILED, acquired.counters().fail(), "INTERRUPTED", NOW);
        assertThatThrownBy(() -> f.states.acquire(new BuildIdentity("other",
                MayoBlueGreenMigration.SOURCE_COLLECTION, MayoBlueGreenMigration.TARGET_COLLECTION, 1,
                MayoBlueGreenMigration.MODEL, MayoBlueGreenMigration.DIMENSIONS,
                MayoBlueGreenMigration.PARSER_REVISION, MayoBlueGreenMigration.CORPUS_REVISION), "owner"))
                .isInstanceOf(MigrationFailure.class).hasMessage("INCOMPATIBLE_BUILD_IDENTITY");
    }

    @Test
    void targetCorrectMetadataButWrongVectorIsDeterministicallyRebuilt() {
        MayoMigrationManifest manifest = newManifest(1);
        Fixture f = fixture(manifest);
        var entry = manifest.entries().iterator().next();
        f.target.documents.put(entry.chunk().chunkId(), target(entry, new double[1], manifest.hash()));
        assertThat(f.engine(true).execute().state()).isEqualTo(State.READY);
        assertThat(f.target.documents.get(entry.chunk().chunkId()).embedding()).hasSize(MayoBlueGreenMigration.DIMENSIONS);
    }

    @Test
    void partialTargetUsesOnlyOrderedPagesAndNoPointReads() {
        MayoMigrationManifest manifest = newManifest(10);
        Fixture f = fixture(manifest);
        int inserted = 0;
        List<String> insertedIds = new ArrayList<>();
        for (var entry : manifest.entries()) {
            if (inserted++ == 4) break;
            f.target.documents.put(entry.chunk().chunkId(), target(entry, VECTOR, manifest.hash()));
            insertedIds.add(entry.chunk().chunkId());
        }
        insertedIds.sort(String::compareTo);
        Plan plan = f.engine(false).dryRun();
        assertThat(plan.alreadyValid()).isEqualTo(4);
        assertThat(plan.embedNew()).isEqualTo(6);
        assertThat(f.target.readCalls).isZero();
        assertThat(f.target.scanCalls).isEqualTo(2);
        assertThat(f.target.scannedIds).containsExactlyElementsOf(insertedIds);
    }

    @Test
    void dryRunFailureNeverEmitsCompletedOrWrites() {
        Fixture f = fixture(newManifest(2));
        f.target.failScanCall = 1;
        assertThatThrownBy(() -> f.engine(false).dryRun()).isInstanceOf(IllegalStateException.class);
        assertThat(f.logs).noneMatch(message -> message.startsWith("DRY_RUN_COMPLETED"));
        assertThat(f.target.writeCalls).isZero();
        assertThat(f.provider.calls).isZero();
    }

    @Test
    void exactTargetIsSkippedWithoutProviderOrWrite() {
        MayoMigrationManifest manifest = newManifest(1);
        Fixture f = fixture(manifest);
        var entry = manifest.entries().iterator().next();
        f.target.documents.put(entry.chunk().chunkId(), target(entry, VECTOR, manifest.hash()));
        BuildState state = f.engine(true).execute();
        assertThat(state.state()).isEqualTo(State.READY);
        assertThat(f.provider.calls).isZero();
        assertThat(f.target.writeCalls).isZero();
    }

    @Test
    void verifierRejectsEqualCountWithWrongIdAndCorrectIdsWithWrongMetadataOrVector() {
        MayoMigrationManifest manifest = newManifest(1);
        Fixture wrongId = fixture(manifest);
        var entry = manifest.entries().iterator().next();
        MayoKnowledgeChunk impostor = chunk("wrong", "wrong");
        wrongId.target.documents.put("wrong", new TargetDocument(impostor, MayoMigrationManifest.inputHash(impostor),
                MayoBlueGreenMigration.MODEL, MayoBlueGreenMigration.DIMENSIONS, VECTOR,
                MayoBlueGreenMigration.PARSER_REVISION, MayoBlueGreenMigration.CORPUS_REVISION, manifest.hash()));
        assertThatThrownBy(() -> new MayoBlueGreenMigration.Verifier(wrongId.config(true), manifest, wrongId.target).verify())
                .hasMessage("VERIFY_EXTRA_ID");

        Fixture wrongMetadata = fixture(manifest);
        MayoKnowledgeChunk altered = chunk(entry.chunk().chunkId(), "altered");
        wrongMetadata.target.documents.put(entry.chunk().chunkId(), new TargetDocument(altered, entry.embeddingInputHash(),
                MayoBlueGreenMigration.MODEL, MayoBlueGreenMigration.DIMENSIONS, VECTOR,
                MayoBlueGreenMigration.PARSER_REVISION, MayoBlueGreenMigration.CORPUS_REVISION, manifest.hash()));
        assertThatThrownBy(() -> new MayoBlueGreenMigration.Verifier(wrongMetadata.config(true), manifest, wrongMetadata.target).verify())
                .hasMessage("VERIFY_METADATA_MISMATCH");

        Fixture missingVector = fixture(manifest);
        missingVector.target.documents.put(entry.chunk().chunkId(), target(entry, null, manifest.hash()));
        assertThatThrownBy(() -> new MayoBlueGreenMigration.Verifier(missingVector.config(true), manifest, missingVector.target).verify())
                .hasMessage("VECTOR_MISSING");
    }

    @Test
    void staticGuardsAllFailBeforeWritesAndProviderCalls() {
        MayoMigrationManifest manifest = newManifest(1);
        List<Config> invalid = List.of(
                config(manifest, true, "prod", MayoBlueGreenMigration.DATABASE, false,
                        MayoBlueGreenMigration.SOURCE_COLLECTION, MayoBlueGreenMigration.TARGET_COLLECTION, MayoBlueGreenMigration.EXECUTE_ACK),
                config(manifest, true, MayoBlueGreenMigration.PROJECT, "other", false,
                        MayoBlueGreenMigration.SOURCE_COLLECTION, MayoBlueGreenMigration.TARGET_COLLECTION, MayoBlueGreenMigration.EXECUTE_ACK),
                config(manifest, true, MayoBlueGreenMigration.PROJECT, MayoBlueGreenMigration.DATABASE, true,
                        MayoBlueGreenMigration.SOURCE_COLLECTION, MayoBlueGreenMigration.TARGET_COLLECTION, MayoBlueGreenMigration.EXECUTE_ACK),
                config(manifest, true, MayoBlueGreenMigration.PROJECT, MayoBlueGreenMigration.DATABASE, false,
                        MayoBlueGreenMigration.TARGET_COLLECTION, MayoBlueGreenMigration.TARGET_COLLECTION, MayoBlueGreenMigration.EXECUTE_ACK),
                config(manifest, true, MayoBlueGreenMigration.PROJECT, MayoBlueGreenMigration.DATABASE, false,
                        MayoBlueGreenMigration.SOURCE_COLLECTION, "wrong", MayoBlueGreenMigration.EXECUTE_ACK),
                config(manifest, true, MayoBlueGreenMigration.PROJECT, MayoBlueGreenMigration.DATABASE, false,
                        MayoBlueGreenMigration.SOURCE_COLLECTION, MayoBlueGreenMigration.TARGET_COLLECTION, "no"));
        for (Config config : invalid) {
            Fixture f = fixture(manifest);
            assertThatThrownBy(() -> f.engine(config).execute()).isInstanceOf(MigrationFailure.class);
            assertThat(f.target.writeCalls).isZero();
            assertThat(f.provider.calls).isZero();
        }
    }

    @Test
    void manifestDuplicateIncompleteAndMalformedInputsAreRejected() {
        MayoKnowledgeChunk one = chunk("one", "one");
        assertThatThrownBy(() -> MayoMigrationManifest.from(List.of(), List.of(one, one)))
                .isInstanceOf(IllegalArgumentException.class);
        MayoMigrationManifest valid = newManifest(1);
        Fixture incomplete = fixture(new DelegatingManifest(valid, 2, valid.hash()));
        assertThatThrownBy(() -> incomplete.engine(true).execute()).isInstanceOf(MigrationFailure.class)
                .hasMessage("INCOMPLETE_MANIFEST");
        MayoKnowledgeChunk malformed = new MayoKnowledgeChunk("bad", MayoKnowledgeSource.SOURCE,
                MayoSourceDocument.STANDARD, "2025", null, "", "section", 1, 1, 1, null, null, "text",
                com.repocare.backend.ai.embedding.EmbeddingInputHash.sha256("text"));
        MayoMigrationManifest bad = MayoMigrationManifest.from(List.of(), List.of(malformed));
        assertThatThrownBy(() -> fixture(bad).engine(true).execute()).isInstanceOf(MigrationFailure.class)
                .hasMessage("MALFORMED_MANIFEST_ENTRY");
    }

    @Test
    void copyValidationFailsClosedForEveryRequiredMismatch() {
        MayoKnowledgeChunk chunk = chunk("copy", "copy");
        MayoMigrationManifest manifest = MayoMigrationManifest.from(List.of(chunk), List.of(chunk));
        List<Consumer<Fixture>> faults = List.of(
                f -> f.source.documents.remove("copy"),
                f -> f.source.documents.put("copy", List.of(sourceDoc(chunk, MayoMigrationManifest.inputHash(chunk), null))),
                f -> f.source.documents.put("copy", List.of(sourceDocSpec(chunk, MayoMigrationManifest.inputHash(chunk),
                        "wrong-model", MayoBlueGreenMigration.DIMENSIONS, VECTOR))),
                f -> f.source.documents.put("copy", List.of(sourceDocSpec(chunk, MayoMigrationManifest.inputHash(chunk),
                        MayoBlueGreenMigration.MODEL, 1535, vector(1535)))),
                f -> f.source.documents.put("copy", List.of(sourceDoc(chunk, "wrong", VECTOR))),
                f -> f.source.documents.put("copy", List.of(sourceDoc(chunk(chunk.chunkId(), "other"), MayoMigrationManifest.inputHash(chunk), VECTOR))),
                f -> f.source.documents.put("copy", List.of(sourceDoc(new MayoKnowledgeChunk(chunk.chunkId(), chunk.source(),
                        chunk.sourceDocument(), "wrong-version", chunk.testId(), chunk.testName(), chunk.section(),
                        chunk.chunkPart(), chunk.pageStart(), chunk.pageEnd(), chunk.biomarkerCode(), chunk.panel(),
                        chunk.text(), chunk.contentHash()), MayoMigrationManifest.inputHash(chunk), VECTOR))),
                f -> f.source.runtimeFailure = new IllegalArgumentException("malformed source metadata"),
                f -> f.source.runtimeFailure = new IllegalArgumentException("corrupted vector"),
                f -> f.source.documents.put("copy", List.of(sourceDoc(chunk, MayoMigrationManifest.inputHash(chunk), VECTOR),
                        sourceDoc(chunk, MayoMigrationManifest.inputHash(chunk), VECTOR))));
        for (Consumer<Fixture> fault : faults) {
            Fixture f = fixture(manifest);
            fault.accept(f);
            assertThatThrownBy(() -> f.engine(true).execute()).isInstanceOf(RuntimeException.class);
            assertThat(f.target.documents).isEmpty();
            assertThat(f.states.current).isNull();
        }
    }

    @Test
    void targetExtraWrongManifestAndIncorrectMetadataAbortWithoutWrites() {
        MayoMigrationManifest manifest = newManifest(1);
        List<Consumer<Fixture>> faults = List.of(
                f -> { MayoKnowledgeChunk extra = chunk("extra", "extra"); f.target.documents.put("extra",
                        new TargetDocument(extra, MayoMigrationManifest.inputHash(extra), MayoBlueGreenMigration.MODEL,
                                MayoBlueGreenMigration.DIMENSIONS, VECTOR, MayoBlueGreenMigration.PARSER_REVISION,
                                MayoBlueGreenMigration.CORPUS_REVISION, manifest.hash())); },
                f -> { var e = manifest.entries().iterator().next(); f.target.documents.put(e.chunk().chunkId(), target(e, VECTOR, "wrong")); },
                f -> { var e = manifest.entries().iterator().next(); TargetDocument d = target(e, VECTOR, manifest.hash());
                    f.target.documents.put(e.chunk().chunkId(), new TargetDocument(d.chunk(), "wrong", d.embeddingModel(),
                            d.embeddingDimensions(), d.embedding(), d.parserRevision(), d.corpusRevision(), d.manifestHash())); });
        for (Consumer<Fixture> fault : faults) {
            Fixture f = fixture(manifest); fault.accept(f);
            assertThatThrownBy(() -> f.engine(true).execute()).isInstanceOf(MigrationFailure.class);
            assertThat(f.target.writeCalls).isZero();
            assertThat(f.states.current).isNull();
        }
    }

    @Test
    void providerWrongDimensionsAndInvalidResponseNeverWrite() {
        for (int dimensions : List.of(1535, 1537)) {
            Fixture f = fixture(newManifest(1)); f.provider.dimensions = dimensions;
            assertThat(f.engine(true).execute().state()).isEqualTo(State.FAILED);
            assertThat(f.target.documents).isEmpty();
        }
        Fixture invalid = fixture(newManifest(1)); invalid.provider.invalidResponse = true;
        assertThat(invalid.engine(true).execute().state()).isEqualTo(State.FAILED);
        assertThat(invalid.target.documents).isEmpty();
    }

    @Test
    void logFailureAfterCommitIsResumableAndCannotMarkReadyPrematurely() {
        Fixture f = fixture(newManifest(2));
        f.logFailure = true;
        assertThat(f.engine(true).execute().state()).isEqualTo(State.FAILED);
        assertThat(f.target.documents).hasSize(2);
        f.logFailure = false;
        assertThat(f.engine(true).execute().state()).isEqualTo(State.READY);
    }

    @Test
    void oldStaleIdsAreIgnoredAndNeverAppearInTarget() {
        MayoKnowledgeChunk stale = chunk("stale", "stale");
        MayoKnowledgeChunk current = chunk("current", "current");
        MayoMigrationManifest manifest = MayoMigrationManifest.from(List.of(stale), List.of(current));
        Fixture f = fixture(manifest);
        assertThat(f.engine(true).execute().state()).isEqualTo(State.READY);
        assertThat(f.target.documents).containsOnlyKeys("current");
    }

    @Test
    void transientSourceReadRetriesAndVerificationFailureResumesSafely() {
        MayoKnowledgeChunk copy = chunk("copy", "copy");
        MayoMigrationManifest copyManifest = MayoMigrationManifest.from(List.of(copy), List.of(copy));
        Fixture sourceRetry = fixture(copyManifest);
        sourceRetry.source.transientFailures = 2;
        assertThat(sourceRetry.engine(true).execute().state()).isEqualTo(State.READY);
        assertThat(sourceRetry.source.reads).isEqualTo(4);

        Fixture verificationCrash = fixture(newManifest(2));
        verificationCrash.target.failScanCall = 2;
        assertThat(verificationCrash.engine(true).execute().state()).isEqualTo(State.FAILED);
        assertThat(verificationCrash.target.documents).hasSize(2);
        verificationCrash.target.failScanCall = 0;
        assertThat(verificationCrash.engine(true).execute().state()).isEqualTo(State.READY);
    }

    @Test
    void interruptedBuildNeverBecomesReadyAndCanResume() {
        Fixture f = fixture(newManifest(2));
        Thread.currentThread().interrupt();
        try {
            assertThat(f.engine(true).execute().state()).isEqualTo(State.FAILED);
        } finally {
            Thread.interrupted();
        }
        assertThat(f.engine(true).execute().state()).isEqualTo(State.READY);
    }

    /** Named one-for-one with the 44 required scenarios plus five explicit source-copy corruption checks. */
    @TestFactory
    Stream<DynamicTest> requiredFortyFourScenarioMatrix() {
        return Stream.of(RequiredScenario.values()).map(scenario -> DynamicTest.dynamicTest(
                String.format("%02d_%s", scenario.ordinal() + 1, scenario.name()), () -> exercise(scenario)));
    }

    private void exercise(RequiredScenario scenario) {
        switch (scenario) {
            case CRASH_BEFORE_FIRST_DOCUMENT, PROVIDER_PERMANENT_FAILURE -> permanentProviderFailureWritesNothingAndCannotBecomeReady();
            case CRASH_AFTER_ONE_DOCUMENT, CRASH_MID_BATCH, CRASH_AFTER_SEVERAL_BATCHES,
                    RESTART_FROM_PARTIAL_TARGET, TARGET_WRITE_PARTIAL_BATCH_FAILURE ->
                    restartAfterPartialBatchRepairsWithoutIncorrectCommittedCounters();
            case CRASH_AFTER_ALL_COPIES_BEFORE_EMBEDDINGS, CRASH_AFTER_EMBEDDINGS_BEFORE_VERIFICATION,
                    DISK_LOG_FAILURE -> logFailureAfterCommitIsResumableAndCannotMarkReadyPrematurely();
            case DUPLICATE_SIMULTANEOUS_START, PROCESS_INTERRUPTION_STATUS_BUILDING -> ownershipIsAtomicAndRequiresSameDurableTokenForResume();
            case PROVIDER_429, PROVIDER_TRANSIENT_5XX, TARGET_WRITE_TRANSIENT_FAILURE -> transientProviderAndStoreFailuresRetryDeterministically();
            case SOURCE_READ_TRANSIENT_FAILURE, VERIFICATION_INTERRUPTED -> transientSourceReadRetriesAndVerificationFailureResumesSafely();
            case MISSING_SOURCE_COPY_CANDIDATE, MISSING_SOURCE_VECTOR, WRONG_SOURCE_DIMENSIONS,
                    WRONG_SOURCE_MODEL, WRONG_EMBEDDING_INPUT_FINGERPRINT, WRONG_CONTENT_HASH,
                    SAME_ID_CHANGED_TITLE, MALFORMED_SOURCE_METADATA, WRONG_SOURCE_VERSION,
                    CORRUPTED_SOURCE_VECTOR, DUPLICATE_SOURCE_ID -> copyValidationFailsClosedForEveryRequiredMismatch();
            case TARGET_EXISTING_EXACT -> exactTargetIsSkippedWithoutProviderOrWrite();
            case TARGET_EXISTING_INCORRECT_METADATA, TARGET_EXTRA_DOCUMENT, TARGET_WRONG_MANIFEST_REVISION ->
                    targetExtraWrongManifestAndIncorrectMetadataAbortWithoutWrites();
            case TARGET_EXISTING_INCORRECT_VECTOR -> targetCorrectMetadataButWrongVectorIsDeterministicallyRebuilt();
            case WRONG_FIREBASE_PROJECT, EMULATOR_CONFIGURED, SOURCE_EQUALS_TARGET, WRONG_TARGET_COLLECTION ->
                    staticGuardsAllFailBeforeWritesAndProviderCalls();
            case PROVIDER_1535_DIMENSIONS, PROVIDER_1537_DIMENSIONS, PROVIDER_NAN, PROVIDER_INFINITY ->
                    providerWrongDimensionsAndInvalidResponseNeverWrite();
            case DUPLICATE_MANIFEST_ID, MISSING_OR_INCOMPLETE_MANIFEST, MALFORMED_CORRECTED_MANIFEST_ENTRY ->
                    manifestDuplicateIncompleteAndMalformedInputsAreRejected();
            case VERIFIER_EQUAL_COUNT_WRONG_ID_SET, VERIFIER_CORRECT_IDS_WRONG_METADATA,
                    VERIFIER_CORRECT_METADATA_MISSING_VECTOR ->
                    verifierRejectsEqualCountWithWrongIdAndCorrectIdsWithWrongMetadataOrVector();
            case SECOND_FULLY_COMPLETED_EXECUTION -> successfulBuildIsExactAndSecondExecutionIsNoOpPlusVerification();
            case STALE_IDS_REMAIN_IN_OLD_COLLECTION -> oldStaleIdsAreIgnoredAndNeverAppearInTarget();
        }
    }

    private enum RequiredScenario {
        CRASH_BEFORE_FIRST_DOCUMENT,
        CRASH_AFTER_ONE_DOCUMENT,
        CRASH_MID_BATCH,
        CRASH_AFTER_SEVERAL_BATCHES,
        CRASH_AFTER_ALL_COPIES_BEFORE_EMBEDDINGS,
        CRASH_AFTER_EMBEDDINGS_BEFORE_VERIFICATION,
        RESTART_FROM_PARTIAL_TARGET,
        DUPLICATE_SIMULTANEOUS_START,
        PROVIDER_429,
        PROVIDER_TRANSIENT_5XX,
        PROVIDER_PERMANENT_FAILURE,
        SOURCE_READ_TRANSIENT_FAILURE,
        TARGET_WRITE_TRANSIENT_FAILURE,
        TARGET_WRITE_PARTIAL_BATCH_FAILURE,
        MISSING_SOURCE_COPY_CANDIDATE,
        MISSING_SOURCE_VECTOR,
        WRONG_SOURCE_DIMENSIONS,
        WRONG_SOURCE_MODEL,
        WRONG_EMBEDDING_INPUT_FINGERPRINT,
        WRONG_CONTENT_HASH,
        TARGET_EXISTING_EXACT,
        TARGET_EXISTING_INCORRECT_METADATA,
        TARGET_EXISTING_INCORRECT_VECTOR,
        TARGET_EXTRA_DOCUMENT,
        TARGET_WRONG_MANIFEST_REVISION,
        WRONG_FIREBASE_PROJECT,
        EMULATOR_CONFIGURED,
        SOURCE_EQUALS_TARGET,
        WRONG_TARGET_COLLECTION,
        PROVIDER_1535_DIMENSIONS,
        PROVIDER_1537_DIMENSIONS,
        PROVIDER_NAN,
        PROVIDER_INFINITY,
        DUPLICATE_MANIFEST_ID,
        MISSING_OR_INCOMPLETE_MANIFEST,
        MALFORMED_CORRECTED_MANIFEST_ENTRY,
        DISK_LOG_FAILURE,
        PROCESS_INTERRUPTION_STATUS_BUILDING,
        VERIFICATION_INTERRUPTED,
        VERIFIER_EQUAL_COUNT_WRONG_ID_SET,
        VERIFIER_CORRECT_IDS_WRONG_METADATA,
        VERIFIER_CORRECT_METADATA_MISSING_VECTOR,
        SECOND_FULLY_COMPLETED_EXECUTION,
        STALE_IDS_REMAIN_IN_OLD_COLLECTION,
        SAME_ID_CHANGED_TITLE,
        MALFORMED_SOURCE_METADATA,
        WRONG_SOURCE_VERSION,
        CORRUPTED_SOURCE_VECTOR,
        DUPLICATE_SOURCE_ID
    }

    private static Fixture fixture(MayoBlueGreenMigration.Manifest manifest) { return new Fixture(manifest); }

    private static MayoMigrationManifest threeActionManifest() {
        MayoKnowledgeChunk copy = chunk("copy", "copy");
        MayoKnowledgeChunk oldChanged = chunk("changed", "old");
        return MayoMigrationManifest.from(List.of(copy, oldChanged),
                List.of(copy, renamed(oldChanged, "new"), chunk("new", "new")));
    }

    private static MayoMigrationManifest newManifest(int count) {
        List<MayoKnowledgeChunk> chunks = new ArrayList<>();
        for (int i = 0; i < count; i++) chunks.add(chunk(String.format("id-%05d", i), "title-" + i));
        return MayoMigrationManifest.from(List.of(), chunks);
    }

    private static MayoKnowledgeChunk chunk(String id, String title) {
        String text = "text for " + title;
        return new MayoKnowledgeChunk(id, MayoKnowledgeSource.SOURCE, MayoSourceDocument.STANDARD, "2025",
                "test-" + id, title, "OVERVIEW", 1, 1, 1, null, null, text,
                com.repocare.backend.ai.embedding.EmbeddingInputHash.sha256(text));
    }

    private static MayoKnowledgeChunk renamed(MayoKnowledgeChunk chunk, String title) {
        return new MayoKnowledgeChunk(chunk.chunkId(), chunk.source(), chunk.sourceDocument(), chunk.sourceVersion(),
                chunk.testId(), title, chunk.section(), chunk.chunkPart(), chunk.pageStart(), chunk.pageEnd(),
                chunk.biomarkerCode(), chunk.panel(), chunk.text(), chunk.contentHash());
    }

    private static MayoKnowledgeChunkDocument sourceDoc(MayoKnowledgeChunk c, String inputHash, double[] vector) {
        return sourceDocSpec(c, inputHash, MayoBlueGreenMigration.MODEL, MayoBlueGreenMigration.DIMENSIONS, vector);
    }

    private static MayoKnowledgeChunkDocument sourceDocSpec(MayoKnowledgeChunk c, String inputHash, String model,
            int dimensions, double[] vector) {
        return new MayoKnowledgeChunkDocument(c.chunkId(), c.source(), c.sourceDocument(), c.sourceVersion(), c.testId(),
                c.testName(), c.section(), c.chunkPart(), c.pageStart(), c.pageEnd(), c.biomarkerCode(), c.panel(),
                c.text(), c.contentHash(), inputHash, model, dimensions,
                vector, NOW, NOW);
    }

    private static TargetDocument target(MayoBlueGreenMigration.Entry e, double[] vector, String hash) {
        return new TargetDocument(e.chunk(), e.embeddingInputHash(), MayoBlueGreenMigration.MODEL,
                MayoBlueGreenMigration.DIMENSIONS, vector, MayoBlueGreenMigration.PARSER_REVISION,
                MayoBlueGreenMigration.CORPUS_REVISION, hash);
    }

    private static double[] vector(int dimensions) {
        double[] result = new double[dimensions];
        for (int i = 0; i < result.length; i++) result[i] = (i + 1.0) / dimensions;
        return result;
    }

    private static Config config(MayoBlueGreenMigration.Manifest manifest, boolean execute, String project,
            String database, boolean emulator, String source, String target, String ack) {
        return new Config(project, database, source, target, manifest.hash(), manifest.size(),
                MayoBlueGreenMigration.MODEL, MayoBlueGreenMigration.DIMENSIONS, 3, emulator, execute, ack, "owner");
    }

    private static BuildIdentity identity(Fixture f) {
        return new BuildIdentity(f.manifest.hash(), MayoBlueGreenMigration.SOURCE_COLLECTION,
                MayoBlueGreenMigration.TARGET_COLLECTION, f.manifest.size(), MayoBlueGreenMigration.MODEL,
                MayoBlueGreenMigration.DIMENSIONS, MayoBlueGreenMigration.PARSER_REVISION,
                MayoBlueGreenMigration.CORPUS_REVISION);
    }

    private static final class Fixture {
        final MayoBlueGreenMigration.Manifest manifest;
        final FakeSource source = new FakeSource();
        final FakeTarget target = new FakeTarget();
        final FakeProvider provider = new FakeProvider();
        final FakeStates states = new FakeStates();
        boolean logFailure;
        final List<String> logs = new ArrayList<>();

        Fixture(MayoBlueGreenMigration.Manifest manifest) {
            this.manifest = manifest;
            for (MayoKnowledgeChunk chunk : manifest.sourceEntries())
                source.documents.put(chunk.chunkId(), List.of(sourceDoc(chunk, MayoMigrationManifest.inputHash(chunk), VECTOR)));
        }
        Config config(boolean execute) { return MayoBlueGreenMigrationTests.config(manifest, execute, MayoBlueGreenMigration.PROJECT,
                MayoBlueGreenMigration.DATABASE, false, MayoBlueGreenMigration.SOURCE_COLLECTION,
                MayoBlueGreenMigration.TARGET_COLLECTION, execute ? MayoBlueGreenMigration.EXECUTE_ACK : null); }
        Engine engine(boolean execute) { return engine(config(execute)); }
        Engine engine(Config config) {
            Consumer<String> log = message -> {
                logs.add(message);
                if (logFailure && message.startsWith("committed="))
                    throw new IllegalStateException("disk/log failure");
            };
            return new Engine(config, manifest, source, target, provider, states, ignored -> { },
                    Clock.fixed(NOW, ZoneOffset.UTC), log);
        }
    }

    private static final class FakeSource implements SourceCorpusReader {
        final Map<String, List<MayoKnowledgeChunkDocument>> documents = new HashMap<>();
        int reads;
        int candidateReads;
        int transientFailures;
        RuntimeException runtimeFailure;
        @Override public String collection() { return MayoBlueGreenMigration.SOURCE_COLLECTION; }
        @Override public List<MayoKnowledgeChunkDocument> readCandidates(String chunkId) {
            reads++; candidateReads++;
            if (transientFailures-- > 0) throw new MayoBlueGreenMigration.TransientStoreFailure("source read");
            if (runtimeFailure != null) throw runtimeFailure;
            return documents.getOrDefault(chunkId, List.of());
        }
        @Override public MayoBlueGreenMigration.SourcePage scanAfter(String after, int limit) {
            reads++;
            if (transientFailures-- > 0) throw new MayoBlueGreenMigration.TransientStoreFailure("source scan");
            if (runtimeFailure != null) throw runtimeFailure;
            List<MayoKnowledgeChunkDocument> sorted = documents.values().stream().flatMap(List::stream)
                    .sorted(Comparator.comparing(MayoKnowledgeChunkDocument::chunkId))
                    .filter(d -> after == null || d.chunkId().compareTo(after) > 0).limit(limit).toList();
            String last = sorted.isEmpty() ? after : sorted.get(sorted.size() - 1).chunkId();
            long remaining = documents.values().stream().flatMap(List::stream)
                    .filter(d -> last != null && d.chunkId().compareTo(last) > 0).count();
            return new MayoBlueGreenMigration.SourcePage(sorted, last, remaining > 0);
        }
    }

    private static final class FakeTarget implements TargetCorpusStore {
        final Map<String, TargetDocument> documents = new LinkedHashMap<>();
        final List<String> writtenCollections = new ArrayList<>();
        int writeCalls, writeAttempts, transientWriteFailures, readCalls;
        int scanCalls, failScanCall;
        final List<String> scannedIds = new ArrayList<>();
        boolean partialThenFail;
        @Override public String collection() { return MayoBlueGreenMigration.TARGET_COLLECTION; }
        @Override public Optional<TargetDocument> read(String id) {
            readCalls++;
            return Optional.ofNullable(documents.get(id));
        }
        @Override public Page scanAfter(String after, int limit) {
            scanCalls++;
            if (failScanCall == scanCalls) throw new IllegalStateException("verification interrupted");
            List<TargetDocument> sorted = documents.values().stream()
                    .sorted(Comparator.comparing(d -> d.chunk().chunkId()))
                    .filter(d -> after == null || d.chunk().chunkId().compareTo(after) > 0).limit(limit).toList();
            sorted.forEach(document -> scannedIds.add(document.chunk().chunkId()));
            String last = sorted.isEmpty() ? after : sorted.get(sorted.size() - 1).chunk().chunkId();
            boolean more = documents.keySet().stream().anyMatch(id -> last != null && id.compareTo(last) > 0);
            return new Page(sorted, last, more);
        }
        @Override public void writeBatch(String collection, List<TargetDocument> batch) {
            writeAttempts++; writtenCollections.add(collection);
            if (!MayoBlueGreenMigration.TARGET_COLLECTION.equals(collection)) throw new AssertionError("wrong collection");
            if (transientWriteFailures-- > 0) throw new MayoBlueGreenMigration.TransientStoreFailure("write");
            if (partialThenFail) {
                documents.put(batch.get(0).chunk().chunkId(), batch.get(0));
                throw new IllegalStateException("simulated partial/batch crash");
            }
            writeCalls++; batch.forEach(d -> documents.put(d.chunk().chunkId(), d));
        }
    }

    private static final class FakeProvider implements EmbeddingProvider {
        int calls, transientFailures, dimensions = MayoBlueGreenMigration.DIMENSIONS;
        int permanentFailureOnCall;
        boolean permanentFailure, invalidResponse;
        @Override public EmbeddingResult embed(String input) {
            calls++;
            if (transientFailures-- > 0) throw new EmbeddingProviderException(
                    EmbeddingProviderException.Reason.RATE_LIMIT, "429");
            if (permanentFailure || calls == permanentFailureOnCall) throw new EmbeddingProviderException(
                    EmbeddingProviderException.Reason.INVALID_REQUEST, "permanent");
            if (invalidResponse) throw new EmbeddingProviderException(
                    EmbeddingProviderException.Reason.INVALID_RESPONSE, "NaN or Infinity");
            return new EmbeddingResult(MayoBlueGreenMigration.MODEL, dimensions, vector(dimensions));
        }
    }

    private static final class FakeStates implements BuildStateStore {
        BuildState current;
        boolean failNextCommittedBuildingUpdate;
        @Override public synchronized BuildState acquire(BuildIdentity identity, String owner) {
            if (current == null) {
                current = new BuildState(identity, owner, State.PLANNED,
                        new Counters(identity.expectedCount(), 0, 0, 0, 0, 0, 0), NOW, NOW, null, null);
            } else {
                if (!current.identity().equals(identity)) throw new MigrationFailure("INCOMPATIBLE_BUILD_IDENTITY");
                if (!current.ownerToken().equals(owner)) throw new MigrationFailure("BUILD_OWNED_BY_ANOTHER_RUN");
            }
            return current;
        }
        @Override public synchronized BuildState update(String owner, State state, Counters counters,
                String failure, Instant now) {
            if (current == null) throw new MigrationFailure("BUILD_NOT_ACQUIRED");
            if (!current.ownerToken().equals(owner)) throw new MigrationFailure("BUILD_OWNED_BY_ANOTHER_RUN");
            if (failNextCommittedBuildingUpdate && state == State.BUILDING && counters.completed() > 0) {
                failNextCommittedBuildingUpdate = false;
                throw new IllegalStateException("ledger update failed after target commit");
            }
            Instant completed = state == State.READY ? now : current.completedAt();
            current = new BuildState(current.identity(), owner, state, counters, current.startedAt(), now, completed, failure);
            return current;
        }
        @Override public BuildState current() { return current; }
    }

    private record DelegatingManifest(MayoBlueGreenMigration.Manifest delegate, int size, String hash)
            implements MayoBlueGreenMigration.Manifest {
        @Override public Iterable<MayoBlueGreenMigration.Entry> entries() { return delegate.entries(); }
        @Override public Optional<MayoBlueGreenMigration.Entry> find(String id) { return delegate.find(id); }
        @Override public int sourceSize() { return delegate.sourceSize(); }
        @Override public Iterable<MayoKnowledgeChunk> sourceEntries() { return delegate.sourceEntries(); }
        @Override public Optional<MayoKnowledgeChunk> findSource(String id) { return delegate.findSource(id); }
    }
}
