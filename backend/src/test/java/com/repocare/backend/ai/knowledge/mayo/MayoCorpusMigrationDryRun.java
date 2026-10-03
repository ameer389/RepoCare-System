package com.repocare.backend.ai.knowledge.mayo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.embedding.EmbeddingInputHash;
import com.repocare.backend.ai.embedding.MayoEmbeddingInputFormatter;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Manual, local-only old/new corpus reconciliation. This class has no Spring, Firebase,
 * repository, vector, or embedding-provider dependency and is never run by Maven automatically.
 */
public final class MayoCorpusMigrationDryRun {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final MayoEmbeddingInputFormatter FORMATTER = new MayoEmbeddingInputFormatter();

    private MayoCorpusMigrationDryRun() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            throw new IllegalArgumentException("Usage: <old-expected-chunks.json> <corrected-expected-chunks.json> <target-output-directory>");
        }
        Path output = Path.of(args[2]).toAbsolutePath().normalize();
        Path allowed = Path.of("target").toAbsolutePath().normalize();
        if (!output.startsWith(allowed) || output.equals(allowed)) {
            throw new IllegalArgumentException("Migration dry-run output must be a directory below target.");
        }
        List<MayoKnowledgeChunk> oldChunks = readChunks(Path.of(args[0]));
        List<MayoKnowledgeChunk> correctedChunks = readChunks(Path.of(args[1]));
        Result result = reconcile(oldChunks, correctedChunks);
        write(output, result);
        System.out.println(result.summary().display());
        if (result.summary().conflicts() != 0) {
            throw new IllegalStateException("Migration reconciliation contains conflicts.");
        }
    }

    static List<MayoKnowledgeChunk> readChunks(Path path) throws IOException {
        return List.of(JSON.readValue(path.toFile(), MayoKnowledgeChunk[].class));
    }

    static Result reconcile(List<MayoKnowledgeChunk> oldChunks, List<MayoKnowledgeChunk> correctedChunks) {
        Map<String, MayoKnowledgeChunk> oldById = uniqueValidated(oldChunks, "old");
        Map<String, MayoKnowledgeChunk> correctedById = uniqueValidated(correctedChunks, "corrected");
        Map<String, Set<String>> oldIdsByInput = new HashMap<>();
        oldById.values().forEach(chunk -> oldIdsByInput
                .computeIfAbsent(fingerprint(chunk), ignored -> new HashSet<>()).add(chunk.chunkId()));

        List<Entry> entries = new ArrayList<>();
        Set<String> allIds = new TreeSet<>(oldById.keySet());
        allIds.addAll(correctedById.keySet());
        for (String chunkId : allIds) {
            MayoKnowledgeChunk oldChunk = oldById.get(chunkId);
            MayoKnowledgeChunk correctedChunk = correctedById.get(chunkId);
            String oldFingerprint = oldChunk == null ? null : fingerprint(oldChunk);
            String correctedFingerprint = correctedChunk == null ? null : fingerprint(correctedChunk);
            Category category;
            String reason;
            if (oldChunk != null && correctedChunk != null) {
                if (identityFieldsDiffer(oldChunk, correctedChunk)) {
                    category = Category.CONFLICT;
                    reason = "SAME_CHUNK_ID_WITH_DIFFERENT_IDENTITY_FIELDS";
                } else if (!oldFingerprint.equals(correctedFingerprint)) {
                    category = Category.SAME_ID_EMBEDDING_INPUT_CHANGED;
                    reason = inputChangeReason(oldChunk, correctedChunk);
                } else if (oldChunk.equals(correctedChunk)) {
                    category = Category.UNCHANGED;
                    reason = "EXACT_CHUNK_AND_EMBEDDING_INPUT_MATCH";
                } else {
                    category = Category.SAME_ID_METADATA_CHANGED_INPUT_UNCHANGED;
                    reason = "NON_EMBEDDING_METADATA_CHANGED";
                }
            } else if (correctedChunk != null) {
                if (oldIdsByInput.containsKey(correctedFingerprint)) {
                    category = Category.NEW_ID_EXACT_INPUT_REUSE_CANDIDATE;
                    reason = "EXACT_OLD_EMBEDDING_INPUT_FINGERPRINT_EXISTS";
                } else {
                    category = Category.NEW_ID_NEW_EMBEDDING;
                    reason = "NO_EXACT_OLD_EMBEDDING_INPUT_FINGERPRINT";
                }
            } else {
                category = Category.OLD_ID_STALE;
                reason = "OLD_CHUNK_ID_NOT_IN_CORRECTED_CORPUS";
            }
            List<String> exactInputOldChunkIds = correctedChunk == null ? List.of()
                    : oldIdsByInput.getOrDefault(correctedFingerprint, Set.of()).stream().sorted().toList();
            entries.add(new Entry(category, safe(oldChunk, oldFingerprint), safe(correctedChunk, correctedFingerprint),
                    exactInputOldChunkIds, reason));
        }

        EnumMap<Category, Long> counts = new EnumMap<>(Category.class);
        for (Category category : Category.values()) counts.put(category, 0L);
        entries.forEach(entry -> counts.compute(entry.category(), (ignored, count) -> count + 1));
        long retained = counts.get(Category.UNCHANGED)
                + counts.get(Category.SAME_ID_EMBEDDING_INPUT_CHANGED)
                + counts.get(Category.SAME_ID_METADATA_CHANGED_INPUT_UNCHANGED)
                + counts.get(Category.CONFLICT);
        long oldOnly = counts.get(Category.OLD_ID_STALE);
        long newOnly = counts.get(Category.NEW_ID_NEW_EMBEDDING)
                + counts.get(Category.NEW_ID_EXACT_INPUT_REUSE_CANDIDATE);
        if (retained + oldOnly != oldById.size() || retained + newOnly != correctedById.size()) {
            throw new IllegalStateException("Migration manifest conservation failed.");
        }
        long sameIdReusable = counts.get(Category.UNCHANGED)
                + counts.get(Category.SAME_ID_METADATA_CHANGED_INPUT_UNCHANGED);
        long requiredWithoutCrossIdReuse = correctedById.size() - sameIdReusable;
        long crossIdCandidates = counts.get(Category.NEW_ID_EXACT_INPUT_REUSE_CANDIDATE);
        long sameSourceCrossIdCandidates = correctedById.values().stream()
                .filter(chunk -> !oldById.containsKey(chunk.chunkId()))
                .filter(chunk -> oldIdsByInput.getOrDefault(fingerprint(chunk), Set.of()).stream()
                        .map(oldById::get).anyMatch(old -> old.sourceDocument() == chunk.sourceDocument()))
                .count();
        Summary summary = new Summary(oldById.size(), correctedById.size(), retained, oldOnly, newOnly,
                counts.get(Category.UNCHANGED), counts.get(Category.SAME_ID_EMBEDDING_INPUT_CHANGED),
                counts.get(Category.SAME_ID_METADATA_CHANGED_INPUT_UNCHANGED),
                counts.get(Category.NEW_ID_NEW_EMBEDDING), crossIdCandidates, sameSourceCrossIdCandidates,
                crossIdCandidates - sameSourceCrossIdCandidates, counts.get(Category.CONFLICT),
                sameIdReusable, requiredWithoutCrossIdReuse,
                requiredWithoutCrossIdReuse - crossIdCandidates, corpusManifestHash(correctedById.values()));
        return new Result(List.copyOf(entries), summary);
    }

    static String fingerprint(MayoKnowledgeChunk chunk) {
        return EmbeddingInputHash.sha256(FORMATTER.formatDocument(chunk));
    }

    static String corpusManifestHash(Iterable<MayoKnowledgeChunk> chunks) {
        List<MayoKnowledgeChunk> sorted = new ArrayList<>();
        chunks.forEach(sorted::add);
        sorted.sort(Comparator.comparing(MayoKnowledgeChunk::chunkId));
        StringBuilder canonical = new StringBuilder();
        for (MayoKnowledgeChunk chunk : sorted) {
            append(canonical, chunk.chunkId());
            append(canonical, chunk.source());
            append(canonical, chunk.sourceDocument().name());
            append(canonical, chunk.sourceVersion());
            appendNullable(canonical, chunk.testId());
            append(canonical, chunk.testName());
            append(canonical, chunk.section());
            append(canonical, Integer.toString(chunk.chunkPart()));
            append(canonical, Integer.toString(chunk.pageStart()));
            append(canonical, Integer.toString(chunk.pageEnd()));
            appendNullable(canonical, chunk.biomarkerCode());
            appendNullable(canonical, chunk.panel());
            append(canonical, chunk.contentHash());
            append(canonical, fingerprint(chunk));
            canonical.append('\n');
        }
        return EmbeddingInputHash.sha256(canonical.toString());
    }

    private static void append(StringBuilder target, String value) {
        target.append(value.length()).append(':').append(value);
    }

    private static void appendNullable(StringBuilder target, String value) {
        if (value == null) target.append("-1:");
        else append(target, value);
    }

    private static Map<String, MayoKnowledgeChunk> uniqueValidated(List<MayoKnowledgeChunk> chunks, String label) {
        if (chunks == null) throw new IllegalArgumentException(label + " corpus is required.");
        Map<String, MayoKnowledgeChunk> byId = new LinkedHashMap<>();
        for (MayoKnowledgeChunk chunk : chunks) {
            if (chunk == null || chunk.chunkId() == null || chunk.chunkId().isBlank()) {
                throw new IllegalArgumentException(label + " corpus contains a missing chunk identity.");
            }
            if (!MayoHashing.sha256(chunk.text()).equals(chunk.contentHash())) {
                throw new IllegalArgumentException(label + " corpus contains a content hash mismatch: " + chunk.chunkId());
            }
            if (byId.putIfAbsent(chunk.chunkId(), chunk) != null) {
                throw new IllegalArgumentException(label + " corpus contains duplicate chunk ID: " + chunk.chunkId());
            }
        }
        return byId;
    }

    private static boolean identityFieldsDiffer(MayoKnowledgeChunk oldChunk, MayoKnowledgeChunk correctedChunk) {
        return !oldChunk.source().equals(correctedChunk.source())
                || oldChunk.sourceDocument() != correctedChunk.sourceDocument()
                || !oldChunk.sourceVersion().equals(correctedChunk.sourceVersion())
                || !java.util.Objects.equals(oldChunk.testId(), correctedChunk.testId())
                || !oldChunk.section().equals(correctedChunk.section())
                || oldChunk.chunkPart() != correctedChunk.chunkPart()
                || oldChunk.pageStart() != correctedChunk.pageStart()
                || oldChunk.pageEnd() != correctedChunk.pageEnd()
                || !oldChunk.contentHash().equals(correctedChunk.contentHash());
    }

    private static String inputChangeReason(MayoKnowledgeChunk oldChunk, MayoKnowledgeChunk correctedChunk) {
        List<String> changes = new ArrayList<>();
        if (!oldChunk.testName().equals(correctedChunk.testName())) changes.add("TEST_NAME_CHANGED");
        if (!oldChunk.section().equals(correctedChunk.section())) changes.add("SECTION_CHANGED");
        if (!oldChunk.text().equals(correctedChunk.text())) changes.add("TEXT_CHANGED");
        return changes.isEmpty() ? "NORMALIZED_EMBEDDING_INPUT_CHANGED" : String.join("+", changes);
    }

    private static SafeChunk safe(MayoKnowledgeChunk chunk, String inputFingerprint) {
        if (chunk == null) return null;
        return new SafeChunk(chunk.chunkId(), chunk.sourceDocument(), chunk.sourceVersion(), chunk.testId(),
                chunk.testName(), chunk.section(), chunk.pageStart(), chunk.pageEnd(), chunk.chunkPart(),
                chunk.contentHash(), inputFingerprint);
    }

    static void write(Path output, Result result) throws IOException {
        Files.createDirectories(output);
        JSON.writerWithDefaultPrettyPrinter().writeValue(output.resolve("summary.json").toFile(), result.summary());
        writeJsonLines(output.resolve("reconciliation.jsonl"), result.entries());
        writeJsonLines(output.resolve("new-chunks.jsonl"), selected(result, Category.NEW_ID_NEW_EMBEDDING,
                Category.NEW_ID_EXACT_INPUT_REUSE_CANDIDATE));
        writeJsonLines(output.resolve("stale-old-chunks.jsonl"), selected(result, Category.OLD_ID_STALE));
        writeJsonLines(output.resolve("changed-embedding-input.jsonl"),
                selected(result, Category.SAME_ID_EMBEDDING_INPUT_CHANGED));
        writeJsonLines(output.resolve("unchanged-chunks.jsonl"), selected(result, Category.UNCHANGED,
                Category.SAME_ID_METADATA_CHANGED_INPUT_UNCHANGED));
        writeJsonLines(output.resolve("conflicts.jsonl"), selected(result, Category.CONFLICT));
        Files.writeString(output.resolve("report.md"), result.summary().markdown());
    }

    private static List<Entry> selected(Result result, Category... categories) {
        Set<Category> selected = Set.of(categories);
        return result.entries().stream().filter(entry -> selected.contains(entry.category())).toList();
    }

    private static void writeJsonLines(Path path, List<Entry> entries) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(path)) {
            for (Entry entry : entries) {
                writer.write(JSON.writeValueAsString(entry));
                writer.newLine();
            }
        }
    }

    enum Category {
        UNCHANGED,
        SAME_ID_EMBEDDING_INPUT_CHANGED,
        SAME_ID_METADATA_CHANGED_INPUT_UNCHANGED,
        NEW_ID_NEW_EMBEDDING,
        NEW_ID_EXACT_INPUT_REUSE_CANDIDATE,
        OLD_ID_STALE,
        CONFLICT
    }

    record SafeChunk(String chunkId, MayoSourceDocument sourceDocument, String sourceVersion, String testId,
            String testName, String section, int pageStart, int pageEnd, int chunkPart, String contentHash,
            String embeddingInputFingerprint) {
    }

    record Entry(Category category, SafeChunk oldChunk, SafeChunk correctedChunk,
            List<String> exactInputOldChunkIds, String reason) {
    }

    record Result(List<Entry> entries, Summary summary) {
    }

    record Summary(long oldChunks, long correctedChunks, long retainedIds, long staleOldIds, long newIds,
            long unchanged, long sameIdEmbeddingInputChanged, long sameIdMetadataChangedInputUnchanged,
            long newIdNewEmbedding, long newIdExactInputReuseCandidates, long sameSourceCrossIdReuseCandidates,
            long crossDocumentOnlyReuseCandidates, long conflicts,
            long vectorsSafeToKeepAtSameId, long embeddingCallsWithSameIdReuse,
            long embeddingCallsWithCrossIdFingerprintReuse, String corpusManifestHash) {
        String display() {
            return "old=" + oldChunks + ", corrected=" + correctedChunks + ", retained=" + retainedIds
                    + ", stale=" + staleOldIds + ", new=" + newIds + ", conflicts=" + conflicts
                    + ", manifestHash=" + corpusManifestHash;
        }

        String markdown() {
            return "# Mayo corpus migration dry-run\n\n"
                    + "Local manifest comparison only. No Firestore or embedding provider was accessed.\n\n"
                    + "- Old chunks: " + oldChunks + "\n- Corrected chunks: " + correctedChunks
                    + "\n- Retained IDs: " + retainedIds + "\n- Stale old IDs: " + staleOldIds
                    + "\n- New IDs: " + newIds + "\n- Unchanged: " + unchanged
                    + "\n- Same-ID changed embedding input: " + sameIdEmbeddingInputChanged
                    + "\n- Same-ID metadata-only, input unchanged: " + sameIdMetadataChangedInputUnchanged
                    + "\n- New IDs requiring a new embedding: " + newIdNewEmbedding
                    + "\n- New IDs with an exact old input reuse candidate: " + newIdExactInputReuseCandidates
                    + "\n  - With a same-source candidate: " + sameSourceCrossIdReuseCandidates
                    + "\n  - Cross-document-only candidates: " + crossDocumentOnlyReuseCandidates
                    + "\n- Conflicts: " + conflicts + "\n- Same-ID vectors safe to retain: " + vectorsSafeToKeepAtSameId
                    + "\n- Calls with same-ID reuse only: " + embeddingCallsWithSameIdReuse
                    + "\n- Calls if cross-ID exact-input reuse is approved: " + embeddingCallsWithCrossIdFingerprintReuse
                    + "\n- Corpus manifest hash: `" + corpusManifestHash + "`\n";
        }
    }
}
