package com.repocare.backend.ai.knowledge.mayo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.FirestoreOptions;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MayoFirestoreInventoryTests {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-28T00:00:00Z"), ZoneOffset.UTC);
    @TempDir Path directory;

    @Test
    void liveInventoryIsDisabledByDefaultAndRejectsEmulator() {
        assertThatThrownBy(() -> MayoFirestoreInventory.validateEnvironment(Map.of()))
                .hasMessage("LIVE_INVENTORY_DISABLED");
        assertThatThrownBy(() -> MayoFirestoreInventory.validateEnvironment(Map.of(
                "MAYO_LIVE_INVENTORY_ENABLED", MayoFirestoreInventory.ENABLE_VALUE,
                "FIRESTORE_EMULATOR_HOST", "localhost:8080"))).hasMessage("EMULATOR_BLOCKED");
    }

    @Test
    void disabledInvocationNeverCreatesACloudClient() {
        AtomicBoolean invoked = new AtomicBoolean();
        int exit = MayoFirestoreInventory.run(new String[] {"--read-only-live-inventory", "old", "new", "target/out"},
                Map.of(), () -> {
                    invoked.set(true);
                    throw new AssertionError("Cloud factory must remain unreachable.");
                });
        assertThat(exit).isEqualTo(1);
        assertThat(invoked).isFalse();
    }

    @Test
    void targetMustBeDefaultDatabaseInRepocareDevAndNotEmulated() {
        FirestoreOptions options = mock(FirestoreOptions.class);
        when(options.getProjectId()).thenReturn("wrong-project");
        when(options.getDatabaseId()).thenReturn("(default)");
        assertThatThrownBy(() -> MayoFirestoreInventory.verifyTarget(options)).hasMessage("TARGET_MISMATCH");
        when(options.getProjectId()).thenReturn("repocare-dev");
        when(options.getEmulatorHost()).thenReturn("localhost:8080");
        assertThatThrownBy(() -> MayoFirestoreInventory.verifyTarget(options)).hasMessage("EMULATOR_BLOCKED");
    }

    @Test
    void firestoreClientClosesWhenTargetVerificationFails() throws Exception {
        Path oldManifest = directory.resolve("old.json");
        Path correctedManifest = directory.resolve("corrected.json");
        Files.writeString(oldManifest, "[]");
        Files.writeString(correctedManifest, "[]");
        com.google.cloud.firestore.Firestore firestore = mock(com.google.cloud.firestore.Firestore.class);
        FirestoreOptions options = mock(FirestoreOptions.class);
        when(firestore.getOptions()).thenReturn(options);
        when(options.getProjectId()).thenReturn("wrong-project");
        when(options.getDatabaseId()).thenReturn("(default)");
        int exit = MayoFirestoreInventory.run(new String[] {"--read-only-live-inventory",
                        oldManifest.toString(), correctedManifest.toString(), "target/inventory-close-test"},
                Map.of("MAYO_LIVE_INVENTORY_ENABLED", MayoFirestoreInventory.ENABLE_VALUE), () -> firestore);
        assertThat(exit).isEqualTo(1);
        verify(firestore).close();
        assertThat(JSON.readTree(Path.of("target/inventory-close-test/status.json").toFile()).path("status").asText())
                .isEqualTo("FAILED");
    }

    @Test
    void wrongCollectionIsRejectedAndReadOnlyAdapterHasNoMutationApiOrProviderDependency() {
        assertThatThrownBy(() -> MayoFirestoreInventory.validateCollection("users"))
                .hasMessage("COLLECTION_BLOCKED");
        assertThat(List.of(MayoFirestoreInventory.ReadOnlyInventoryReader.class.getDeclaredMethods()))
                .extracting(Method::getName).containsExactly("readPageAfter");
        assertThat(List.of(MayoFirestoreInventory.InventoryDocument.class.getRecordComponents()))
                .noneMatch(component -> component.getType().isArray());
        assertThat(List.of(MayoFirestoreInventory.class.getDeclaredFields()))
                .noneMatch(field -> field.getType().getName().contains("EmbeddingProvider"));
    }

    @Test
    void processesLargeSyntheticInventoryInBoundedPagesWithoutSkippingOrDuplicating() throws Exception {
        int total = 10_003;
        List<MayoKnowledgeChunk> chunks = new ArrayList<>(total);
        List<MayoFirestoreInventory.InventoryDocument> live = new ArrayList<>(total);
        for (int index = 0; index < total; index++) {
            MayoKnowledgeChunk chunk = chunk("id-%05d".formatted(index), "Title " + index, "text " + index);
            chunks.add(chunk);
            live.add(inventory(chunk, MayoCorpusMigrationDryRun.fingerprint(chunk), true, List.of()));
        }
        SyntheticPagedReader reader = new SyntheticPagedReader(live, -1);
        Path outputPath = directory.resolve("large");
        try (var output = MayoFirestoreInventory.RunOutput.open(outputPath, CLOCK.instant())) {
            int exit = MayoFirestoreInventory.execute(MayoFirestoreInventory.manifest(chunks),
                    MayoFirestoreInventory.manifest(chunks), reader, output, CLOCK);
            assertThat(exit).isZero();
        }
        assertThat(reader.maximumRequestedPageSize).isEqualTo(MayoFirestoreInventory.PAGE_SIZE);
        assertThat(reader.returnedIds).containsExactlyElementsOf(live.stream()
                .map(MayoFirestoreInventory.InventoryDocument::documentId).toList());
        try (var lines = Files.lines(outputPath.resolve("live-documents.jsonl"))) {
            assertThat(lines.count()).isEqualTo(total);
        }
        JsonNode summary = JSON.readTree(outputPath.resolve("summary.json").toFile());
        assertThat(summary.path("processedDocuments").asLong()).isEqualTo(total);
        assertThat(summary.path("counts").path("EXPECTED_UNCHANGED").asLong()).isEqualTo(total);
        assertThat(JSON.readTree(outputPath.resolve("status.json").toFile()).path("status").asText())
                .isEqualTo("COMPLETED");
    }

    @Test
    void manifestLoaderStreamsIntoCompactRecordsWithoutRetainingChunkText() throws Exception {
        List<MayoKnowledgeChunk> chunks = new ArrayList<>();
        for (int index = 0; index < 2_000; index++) {
            chunks.add(chunk("manifest-%04d".formatted(index), "Title " + index, "long source text " + index));
        }
        Path manifestPath = directory.resolve("manifest.json");
        JSON.writeValue(manifestPath.toFile(), chunks);
        MayoFirestoreInventory.Manifest manifest = MayoFirestoreInventory.loadManifest(manifestPath, "test");
        assertThat(manifest.byId()).hasSize(2_000);
        assertThat(List.of(MayoFirestoreInventory.ExpectedDocument.class.getRecordComponents()))
                .extracting(component -> component.getName()).doesNotContain("text");
    }

    @Test
    void classifiesWithoutEmbeddingArraysAndStreamsEveryCategoryToItsFile() throws Exception {
        var current = chunk("current", "Current", "current text");
        var reembed = chunk("reembed", "Reembed", "reembed text");
        var correctedTitle = chunk("title-change", "Corrected title", "same text");
        var oldTitle = chunk("title-change", "Old title", "same text");
        var missing = chunk("missing", "Missing", "missing text");
        var conflict = chunk("conflict", "Corrected", "conflict text");
        var stale = chunk("stale", "Stale", "stale text");
        List<MayoFirestoreInventory.InventoryDocument> live = List.of(
                inventory(current, MayoCorpusMigrationDryRun.fingerprint(current), true, List.of()),
                inventory(reembed, "old-input", true, List.of()),
                inventory(oldTitle, MayoCorpusMigrationDryRun.fingerprint(oldTitle), true, List.of()),
                inventory(withTitle(conflict, "Wrong"), MayoCorpusMigrationDryRun.fingerprint(conflict), true, List.of()),
                inventory(stale, MayoCorpusMigrationDryRun.fingerprint(stale), true, List.of()),
                new MayoFirestoreInventory.InventoryDocument("unknown", "unknown", MayoKnowledgeSource.SOURCE,
                        "STANDARD", "v", "X", "X", "GENERAL", 1, 1, 1, null, null, "hash", "input",
                        "gemini-embedding-2", 1536, true, List.of()));
        Path outputPath = directory.resolve("categories");
        try (var output = MayoFirestoreInventory.RunOutput.open(outputPath, CLOCK.instant())) {
            int exit = MayoFirestoreInventory.execute(
                    MayoFirestoreInventory.manifest(List.of(current, reembed, oldTitle, conflict, stale)),
                    MayoFirestoreInventory.manifest(List.of(current, reembed, correctedTitle, conflict, missing)),
                    new SyntheticPagedReader(live, -1), output, CLOCK);
            assertThat(exit).isEqualTo(1);
        }
        JsonNode counts = JSON.readTree(outputPath.resolve("summary.json").toFile()).path("counts");
        assertThat(counts.path("EXPECTED_UNCHANGED").asLong()).isEqualTo(1);
        assertThat(counts.path("EXPECTED_REEMBED").asLong()).isEqualTo(2);
        assertThat(counts.path("EXPECTED_NEW_MISSING").asLong()).isEqualTo(1);
        assertThat(counts.path("CURRENT_STALE").asLong()).isEqualTo(1);
        assertThat(counts.path("UNEXPECTED_CONFLICT").asLong()).isEqualTo(1);
        assertThat(counts.path("UNKNOWN_EXTRA").asLong()).isEqualTo(1);
        assertLineCount(outputPath.resolve("reembed-required.jsonl"), 2);
        assertLineCount(outputPath.resolve("stale-live.jsonl"), 1);
        assertLineCount(outputPath.resolve("unexpected-live.jsonl"), 2);
        assertLineCount(outputPath.resolve("missing-corrected.jsonl"), 1);
        assertThat(Files.readString(outputPath.resolve("live-documents.jsonl")))
                .doesNotContain("embeddingValues", "privateKey", "credentials");
    }

    @Test
    void malformedLiveDocumentIsReportedSafely() throws Exception {
        MayoKnowledgeChunk expected = chunk("bad", "Title", "text");
        var malformed = inventory(expected, MayoCorpusMigrationDryRun.fingerprint(expected), false,
                List.of("testName:missing", "embedding:type"));
        Path outputPath = directory.resolve("malformed");
        try (var output = MayoFirestoreInventory.RunOutput.open(outputPath, CLOCK.instant())) {
            int exit = MayoFirestoreInventory.execute(MayoFirestoreInventory.manifest(List.of(expected)),
                    MayoFirestoreInventory.manifest(List.of(expected)),
                    new SyntheticPagedReader(List.of(malformed), -1), output, CLOCK);
            assertThat(exit).isEqualTo(1);
        }
        assertThat(Files.readString(outputPath.resolve("unexpected-live.jsonl")))
                .contains("MALFORMED_LIVE_DOCUMENT", "testName:missing", "embedding:type")
                .doesNotContain("\"text\":\"text\"");
        JsonNode status = JSON.readTree(outputPath.resolve("status.json").toFile());
        assertThat(status.path("status").asText()).isEqualTo("FAILED");
        assertThat(status.path("failureCategory").asText()).isEqualTo("MALFORMED_LIVE_DOCUMENT");
        assertThat(status.path("processedDocuments").asLong()).isEqualTo(1);
        assertThat(Files.exists(outputPath.resolve("summary.json"))).isFalse();
    }

    @Test
    void duplicateOrOutOfOrderPaginationFailsAndCannotLookCompleted() throws Exception {
        MayoKnowledgeChunk expected = chunk("id-1", "Title", "text");
        var live = inventory(expected, MayoCorpusMigrationDryRun.fingerprint(expected), true, List.of());
        Path outputPath = directory.resolve("duplicate");
        MayoFirestoreInventory.ReadOnlyInventoryReader reader = new MayoFirestoreInventory.ReadOnlyInventoryReader() {
            int call;
            @Override public List<MayoFirestoreInventory.InventoryDocument> readPageAfter(String cursor, int limit) {
                return call++ == 0 ? List.of(live) : List.of(live);
            }
        };
        try (var output = MayoFirestoreInventory.RunOutput.open(outputPath, CLOCK.instant())) {
            assertThat(MayoFirestoreInventory.execute(MayoFirestoreInventory.manifest(List.of(expected)),
                    MayoFirestoreInventory.manifest(List.of(expected)), reader, output, CLOCK)).isEqualTo(1);
        }
        JsonNode status = JSON.readTree(outputPath.resolve("status.json").toFile());
        assertThat(status.path("status").asText()).isEqualTo("FAILED");
        assertThat(status.path("completedAt").isNull()).isTrue();
    }

    @Test
    void interruptedPageLeavesAnExplicitFailedPartialRun() throws Exception {
        List<MayoKnowledgeChunk> chunks = new ArrayList<>();
        for (int index = 0; index < 300; index++) chunks.add(chunk("id-%03d".formatted(index), "T", "x " + index));
        List<MayoFirestoreInventory.InventoryDocument> live = chunks.stream()
                .map(chunk -> inventory(chunk, MayoCorpusMigrationDryRun.fingerprint(chunk), true, List.of())).toList();
        Path outputPath = directory.resolve("partial");
        Files.createDirectories(outputPath);
        Files.writeString(outputPath.resolve("summary.json"), "{\"status\":\"OLD_COMPLETED\"}");
        Files.writeString(outputPath.resolve("live-summary.json"), "{\"status\":\"OLD_COMPLETED\"}");
        Files.writeString(outputPath.resolve("live-reconciliation.jsonl"), "stale legacy output");
        try (var output = MayoFirestoreInventory.RunOutput.open(outputPath, CLOCK.instant())) {
            assertThat(MayoFirestoreInventory.execute(MayoFirestoreInventory.manifest(chunks),
                    MayoFirestoreInventory.manifest(chunks), new SyntheticPagedReader(live, 1), output, CLOCK))
                    .isEqualTo(1);
        }
        JsonNode status = JSON.readTree(outputPath.resolve("status.json").toFile());
        assertThat(status.path("status").asText()).isEqualTo("FAILED");
        assertThat(status.path("processedDocuments").asLong()).isEqualTo(MayoFirestoreInventory.PAGE_SIZE);
        assertThat(status.path("failureCategory").asText()).isEqualTo("READ_OR_PROCESSING_FAILURE");
        assertThat(Files.exists(outputPath.resolve("summary.json"))).isFalse();
        assertThat(Files.exists(outputPath.resolve("live-summary.json"))).isFalse();
        assertThat(Files.exists(outputPath.resolve("live-reconciliation.jsonl"))).isFalse();
    }

    private void assertLineCount(Path path, long expected) throws Exception {
        try (var lines = Files.lines(path)) {
            assertThat(lines.count()).isEqualTo(expected);
        }
    }

    private MayoKnowledgeChunk chunk(String id, String title, String text) {
        return new MayoKnowledgeChunk(id, MayoKnowledgeSource.SOURCE, MayoSourceDocument.STANDARD,
                "2026-09-04-0055-CDT", "TEST", title, "GENERAL", 1, 1, 1, null, null,
                text, MayoHashing.sha256(text));
    }

    private MayoKnowledgeChunk withTitle(MayoKnowledgeChunk chunk, String title) {
        return new MayoKnowledgeChunk(chunk.chunkId(), chunk.source(), chunk.sourceDocument(), chunk.sourceVersion(),
                chunk.testId(), title, chunk.section(), chunk.chunkPart(), chunk.pageStart(), chunk.pageEnd(),
                chunk.biomarkerCode(), chunk.panel(), chunk.text(), chunk.contentHash());
    }

    private MayoFirestoreInventory.InventoryDocument inventory(MayoKnowledgeChunk chunk, String inputHash,
            boolean vectorPresent, List<String> malformed) {
        return new MayoFirestoreInventory.InventoryDocument(chunk.chunkId(), chunk.chunkId(), chunk.source(),
                chunk.sourceDocument().name(), chunk.sourceVersion(), chunk.testId(), chunk.testName(), chunk.section(),
                chunk.chunkPart(), chunk.pageStart(), chunk.pageEnd(), chunk.biomarkerCode(), chunk.panel(),
                chunk.contentHash(), inputHash, "gemini-embedding-2", 1536, vectorPresent, malformed);
    }

    private static final class SyntheticPagedReader implements MayoFirestoreInventory.ReadOnlyInventoryReader {
        private final List<MayoFirestoreInventory.InventoryDocument> documents;
        private final int failOnCall;
        private final List<String> returnedIds = new ArrayList<>();
        private int calls;
        private int maximumRequestedPageSize;

        private SyntheticPagedReader(List<MayoFirestoreInventory.InventoryDocument> documents, int failOnCall) {
            this.documents = documents.stream().sorted(Comparator.comparing(
                    MayoFirestoreInventory.InventoryDocument::documentId)).toList();
            this.failOnCall = failOnCall;
        }

        @Override
        public List<MayoFirestoreInventory.InventoryDocument> readPageAfter(String cursor, int limit) {
            if (calls++ == failOnCall) throw new IllegalStateException("synthetic read failure");
            maximumRequestedPageSize = Math.max(maximumRequestedPageSize, limit);
            int start = 0;
            if (cursor != null) {
                while (start < documents.size() && documents.get(start).documentId().compareTo(cursor) <= 0) start++;
            }
            int end = Math.min(documents.size(), start + limit);
            List<MayoFirestoreInventory.InventoryDocument> page = documents.subList(start, end);
            returnedIds.addAll(page.stream().map(MayoFirestoreInventory.InventoryDocument::documentId).toList());
            return List.copyOf(page);
        }
    }
}
