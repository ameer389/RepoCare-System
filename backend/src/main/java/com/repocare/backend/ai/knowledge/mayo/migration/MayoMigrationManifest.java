package com.repocare.backend.ai.knowledge.mayo.migration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.embedding.EmbeddingInputHash;
import com.repocare.backend.ai.embedding.MayoEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Builds the authoritative three-action plan from the old and corrected local manifests. */
public final class MayoMigrationManifest implements MayoBlueGreenMigration.Manifest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final MayoEmbeddingInputFormatter FORMATTER = new MayoEmbeddingInputFormatter();
    private final Map<String, MayoBlueGreenMigration.Entry> entries;
    private final Map<String, MayoKnowledgeChunk> sourceEntries;
    private final String hash;

    private MayoMigrationManifest(Map<String, MayoBlueGreenMigration.Entry> entries,
            Map<String, MayoKnowledgeChunk> sourceEntries, String hash) {
        this.entries = Map.copyOf(entries);
        this.sourceEntries = Map.copyOf(sourceEntries);
        this.hash = hash;
    }

    public static MayoMigrationManifest read(Path oldManifest, Path correctedManifest) throws IOException {
        List<MayoKnowledgeChunk> oldChunks = List.of(JSON.readValue(oldManifest.toFile(), MayoKnowledgeChunk[].class));
        List<MayoKnowledgeChunk> correctedChunks = List.of(JSON.readValue(correctedManifest.toFile(), MayoKnowledgeChunk[].class));
        return from(oldChunks, correctedChunks);
    }

    public static MayoMigrationManifest from(List<MayoKnowledgeChunk> oldChunks,
            List<MayoKnowledgeChunk> correctedChunks) {
        Map<String, MayoKnowledgeChunk> old = unique(oldChunks, "old");
        Map<String, MayoKnowledgeChunk> corrected = unique(correctedChunks, "corrected");
        Map<String, MayoBlueGreenMigration.Entry> result = new LinkedHashMap<>();
        corrected.values().stream().sorted(Comparator.comparing(MayoKnowledgeChunk::chunkId)).forEach(chunk -> {
            String inputHash = inputHash(chunk);
            MayoKnowledgeChunk previous = old.get(chunk.chunkId());
            if (previous != null && !retainedIdentityMatches(previous, chunk))
                throw new IllegalArgumentException("Retained chunk identity changed: " + chunk.chunkId());
            MayoBlueGreenMigration.Action action = previous == null ? MayoBlueGreenMigration.Action.EMBED_NEW
                    : inputHash(previous).equals(inputHash) ? MayoBlueGreenMigration.Action.COPY_VERIFIED_VECTOR
                    : MayoBlueGreenMigration.Action.REEMBED_CHANGED_INPUT;
            result.put(chunk.chunkId(), new MayoBlueGreenMigration.Entry(chunk, inputHash, action));
        });
        return new MayoMigrationManifest(result, old, manifestHash(corrected.values()));
    }

    private static boolean retainedIdentityMatches(MayoKnowledgeChunk old, MayoKnowledgeChunk corrected) {
        return old.source().equals(corrected.source())
                && old.sourceDocument() == corrected.sourceDocument()
                && old.sourceVersion().equals(corrected.sourceVersion())
                && java.util.Objects.equals(old.testId(), corrected.testId())
                && old.section().equals(corrected.section())
                && old.chunkPart() == corrected.chunkPart()
                && old.pageStart() == corrected.pageStart()
                && old.pageEnd() == corrected.pageEnd()
                && java.util.Objects.equals(old.biomarkerCode(), corrected.biomarkerCode())
                && java.util.Objects.equals(old.panel(), corrected.panel())
                && old.text().equals(corrected.text())
                && old.contentHash().equals(corrected.contentHash());
    }

    private static Map<String, MayoKnowledgeChunk> unique(List<MayoKnowledgeChunk> chunks, String label) {
        if (chunks == null) throw new IllegalArgumentException(label + " manifest is required.");
        Map<String, MayoKnowledgeChunk> result = new LinkedHashMap<>();
        for (MayoKnowledgeChunk chunk : chunks) {
            if (chunk == null || chunk.chunkId() == null || chunk.chunkId().isBlank())
                throw new IllegalArgumentException(label + " manifest contains a missing chunk ID.");
            if (result.putIfAbsent(chunk.chunkId(), chunk) != null)
                throw new IllegalArgumentException(label + " manifest contains a duplicate chunk ID: " + chunk.chunkId());
        }
        return result;
    }

    public static String inputHash(MayoKnowledgeChunk chunk) {
        return EmbeddingInputHash.sha256(FORMATTER.formatDocument(chunk));
    }

    public static String manifestHash(Iterable<MayoKnowledgeChunk> chunks) {
        List<MayoKnowledgeChunk> sorted = new ArrayList<>();
        chunks.forEach(sorted::add);
        sorted.sort(Comparator.comparing(MayoKnowledgeChunk::chunkId));
        StringBuilder canonical = new StringBuilder();
        for (MayoKnowledgeChunk chunk : sorted) {
            append(canonical, chunk.chunkId()); append(canonical, chunk.source());
            append(canonical, chunk.sourceDocument().name()); append(canonical, chunk.sourceVersion());
            appendNullable(canonical, chunk.testId()); append(canonical, chunk.testName());
            append(canonical, chunk.section()); append(canonical, Integer.toString(chunk.chunkPart()));
            append(canonical, Integer.toString(chunk.pageStart())); append(canonical, Integer.toString(chunk.pageEnd()));
            appendNullable(canonical, chunk.biomarkerCode()); appendNullable(canonical, chunk.panel());
            append(canonical, chunk.contentHash()); append(canonical, inputHash(chunk)); canonical.append('\n');
        }
        return EmbeddingInputHash.sha256(canonical.toString());
    }

    private static void append(StringBuilder target, String value) { target.append(value.length()).append(':').append(value); }
    private static void appendNullable(StringBuilder target, String value) {
        if (value == null) target.append("-1:"); else append(target, value);
    }

    @Override public String hash() { return hash; }
    @Override public int size() { return entries.size(); }
    @Override public Iterable<MayoBlueGreenMigration.Entry> entries() { return entries.values(); }
    @Override public Optional<MayoBlueGreenMigration.Entry> find(String chunkId) { return Optional.ofNullable(entries.get(chunkId)); }
    @Override public int sourceSize() { return sourceEntries.size(); }
    @Override public Iterable<MayoKnowledgeChunk> sourceEntries() { return sourceEntries.values(); }
    @Override public Optional<MayoKnowledgeChunk> findSource(String chunkId) { return Optional.ofNullable(sourceEntries.get(chunkId)); }
}
