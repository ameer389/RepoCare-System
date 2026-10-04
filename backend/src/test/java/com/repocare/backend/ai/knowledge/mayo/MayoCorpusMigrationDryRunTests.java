package com.repocare.backend.ai.knowledge.mayo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MayoCorpusMigrationDryRunTests {
    @TempDir Path directory;

    @Test
    void reconcilesEveryOldAndCorrectedChunkExactlyOnce() {
        var unchanged = chunk("same", "Same title", "same text", 1, null);
        var changedOld = chunk("changed", "Old title", "changed text", 2, null);
        var changedNew = chunk("changed", "New title", "changed text", 2, null);
        var metadataOld = chunk("metadata", "Metadata title", "metadata text", 3, null);
        var metadataNew = chunk("metadata", "Metadata title", "metadata text", 3, "CBC");
        var stale = chunk("stale", "Stale title", "reusable text", 4, null);
        var reusableNew = chunk("new-reuse", "Stale title", "reusable text", 8, null);
        var newEmbedding = chunk("new", "New title", "new text", 5, null);

        var result = MayoCorpusMigrationDryRun.reconcile(
                List.of(unchanged, changedOld, metadataOld, stale),
                List.of(newEmbedding, metadataNew, reusableNew, changedNew, unchanged));

        assertThat(result.entries()).hasSize(6);
        assertThat(result.entries()).extracting(MayoCorpusMigrationDryRun.Entry::category)
                .containsExactlyInAnyOrder(
                        MayoCorpusMigrationDryRun.Category.UNCHANGED,
                        MayoCorpusMigrationDryRun.Category.SAME_ID_EMBEDDING_INPUT_CHANGED,
                        MayoCorpusMigrationDryRun.Category.SAME_ID_METADATA_CHANGED_INPUT_UNCHANGED,
                        MayoCorpusMigrationDryRun.Category.OLD_ID_STALE,
                        MayoCorpusMigrationDryRun.Category.NEW_ID_EXACT_INPUT_REUSE_CANDIDATE,
                        MayoCorpusMigrationDryRun.Category.NEW_ID_NEW_EMBEDDING);
        assertThat(result.entries()).filteredOn(entry -> entry.category()
                        == MayoCorpusMigrationDryRun.Category.NEW_ID_EXACT_INPUT_REUSE_CANDIDATE)
                .singleElement().satisfies(entry -> assertThat(entry.exactInputOldChunkIds()).containsExactly("stale"));
        var summary = result.summary();
        assertThat(summary.oldChunks()).isEqualTo(4);
        assertThat(summary.correctedChunks()).isEqualTo(5);
        assertThat(summary.retainedIds()).isEqualTo(3);
        assertThat(summary.staleOldIds()).isEqualTo(1);
        assertThat(summary.newIds()).isEqualTo(2);
        assertThat(summary.vectorsSafeToKeepAtSameId()).isEqualTo(2);
        assertThat(summary.embeddingCallsWithSameIdReuse()).isEqualTo(3);
        assertThat(summary.embeddingCallsWithCrossIdFingerprintReuse()).isEqualTo(2);
        assertThat(summary.sameSourceCrossIdReuseCandidates()).isEqualTo(1);
        assertThat(summary.crossDocumentOnlyReuseCandidates()).isZero();
    }

    @Test
    void changedSameIdIdentityFieldsAreAConflict() {
        var oldChunk = chunk("collision", "Title", "old text", 1, null);
        var corrected = chunk("collision", "Title", "new text", 1, null);
        var result = MayoCorpusMigrationDryRun.reconcile(List.of(oldChunk), List.of(corrected));
        assertThat(result.entries()).singleElement().satisfies(entry -> {
            assertThat(entry.category()).isEqualTo(MayoCorpusMigrationDryRun.Category.CONFLICT);
            assertThat(entry.reason()).isEqualTo("SAME_CHUNK_ID_WITH_DIFFERENT_IDENTITY_FIELDS");
        });
        assertThat(result.summary().conflicts()).isEqualTo(1);
    }

    @Test
    void embeddingFingerprintUsesExactProductionFormattedInput() {
        var first = chunk("one", "  Complete   Blood Count ", "line one\nline two", 1, null);
        var normalizedEquivalent = chunk("two", "Complete Blood Count", "line one\nline two", 2, null);
        var changed = chunk("three", "Complete Blood Count Test", "line one\nline two", 3, null);
        assertThat(MayoCorpusMigrationDryRun.fingerprint(first))
                .isEqualTo(MayoCorpusMigrationDryRun.fingerprint(normalizedEquivalent))
                .isNotEqualTo(MayoCorpusMigrationDryRun.fingerprint(changed));
    }

    @Test
    void manifestHashIsDeterministicAndSensitiveToAuthoritativeFields() {
        var first = chunk("one", "Title one", "text one", 1, null);
        var second = chunk("two", "Title two", "text two", 2, null);
        String forward = MayoCorpusMigrationDryRun.corpusManifestHash(List.of(first, second));
        assertThat(MayoCorpusMigrationDryRun.corpusManifestHash(List.of(second, first))).isEqualTo(forward);
        assertThat(MayoCorpusMigrationDryRun.corpusManifestHash(List.of(first,
                chunk("two", "Corrected title", "text two", 2, null)))).isNotEqualTo(forward);
    }

    @Test
    void rejectsDuplicatesAndInvalidContentHash() {
        var chunk = chunk("duplicate", "Title", "text", 1, null);
        assertThatThrownBy(() -> MayoCorpusMigrationDryRun.reconcile(List.of(chunk, chunk), List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("duplicate chunk ID");
        var invalid = new MayoKnowledgeChunk(chunk.chunkId(), chunk.source(), chunk.sourceDocument(),
                chunk.sourceVersion(), chunk.testId(), chunk.testName(), chunk.section(), chunk.chunkPart(),
                chunk.pageStart(), chunk.pageEnd(), chunk.biomarkerCode(), chunk.panel(), chunk.text(), "invalid");
        assertThatThrownBy(() -> MayoCorpusMigrationDryRun.reconcile(List.of(), List.of(invalid)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("content hash mismatch");
    }

    @Test
    void outputContainsSafeMetadataAndNoTextOrVectorValues() throws Exception {
        var oldChunk = chunk("same", "Old title", "private source text", 1, null);
        var corrected = chunk("same", "New title", "private source text", 1, null);
        Path output = directory.resolve("manifest");
        MayoCorpusMigrationDryRun.write(output,
                MayoCorpusMigrationDryRun.reconcile(List.of(oldChunk), List.of(corrected)));

        String reconciliation = Files.readString(output.resolve("reconciliation.jsonl"));
        assertThat(reconciliation).contains("embeddingInputFingerprint", "TEST_NAME_CHANGED")
                .doesNotContain("private source text", "embeddingValues", "vector");
        assertThat(Files.readString(output.resolve("changed-embedding-input.jsonl"))).contains("same");
        assertThat(Files.readString(output.resolve("conflicts.jsonl"))).isEmpty();
        assertThat(output).isDirectoryContaining(path -> path.getFileName().toString().equals("summary.json"));
    }

    private MayoKnowledgeChunk chunk(String id, String title, String text, int page, String biomarkerCode) {
        return new MayoKnowledgeChunk(id, MayoKnowledgeSource.SOURCE, MayoSourceDocument.STANDARD,
                "2026-09-04-0055-CDT", "TEST", title, "GENERAL", 1, page, page,
                biomarkerCode, null, text, MayoHashing.sha256(text));
    }
}
