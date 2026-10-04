package com.repocare.backend.ai.knowledge.mayo;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldPath;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.VectorValue;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.concurrent.Callable;

/** Manual, explicit-opt-in, bounded-memory inventory of the system-owned Mayo collection. */
public final class MayoFirestoreInventory {
    static final String ENABLE_VALUE = "I_UNDERSTAND_READ_ONLY_REPOCARE_DEV";
    static final String COLLECTION = "mayoKnowledgeChunks";
    static final int PAGE_SIZE = 250;
    private static final String PROJECT = "repocare-dev";
    private static final String DATABASE = "(default)";
    private static final String[] METADATA_FIELDS = {"chunkId", "source", "sourceDocument", "sourceVersion", "testId",
            "testName", "section", "chunkPart", "pageStart", "pageEnd", "biomarkerCode", "panel", "contentHash",
            "embeddingInputHash", "embeddingModel", "embeddingDimensions"};
    private static final String[] VECTOR_PRESENCE_FIELD = {"embedding"};
    private static final ObjectMapper JSON = new ObjectMapper();

    private MayoFirestoreInventory() {
    }

    public static void main(String[] args) {
        System.exit(run(args, System.getenv(), MayoFirestoreInventory::openFirestore));
    }

    static int run(String[] args, Map<String, String> environment, Callable<Firestore> cloudFactory) {
        try {
            if (args.length != 4 || !"--read-only-live-inventory".equals(args[0])) {
                throw new IllegalArgumentException("Explicit read-only inventory argument is required.");
            }
            validateEnvironment(environment);
            validateCollection(COLLECTION);
            Path output = validateOutput(args[3]);
            Instant startedAt = Instant.now();
            try (RunOutput runOutput = RunOutput.open(output, startedAt)) {
                byte[] emergencyStatusReserve = new byte[1024 * 1024];
                try {
                    Manifest oldManifest = loadManifest(Path.of(args[1]), "old");
                    Manifest correctedManifest = loadManifest(Path.of(args[2]), "corrected");
                    try (Firestore firestore = cloudFactory.call()) {
                        verifyTarget(firestore.getOptions());
                        return execute(oldManifest, correctedManifest, new FirestoreReadOnlyReader(firestore),
                                runOutput, Clock.systemUTC());
                    }
                } catch (Throwable failure) {
                    emergencyStatusReserve = null;
                    if (failure instanceof ThreadDeath death) throw death;
                    try {
                        runOutput.fail(safeCategory(failure), Instant.now());
                    } catch (Throwable ignored) {
                        // Console failure remains authoritative if the disk cannot accept the FAILED marker.
                    }
                    System.out.println("Mayo read-only inventory failed closed: " + safeCategory(failure));
                    return 1;
                } finally {
                    if (emergencyStatusReserve != null) emergencyStatusReserve[0] = 0;
                }
            }
        } catch (Throwable failure) {
            if (failure instanceof ThreadDeath death) throw death;
            System.out.println("Mayo read-only inventory failed closed: " + safeCategory(failure));
            return 1;
        }
    }

    static int execute(Manifest oldManifest, Manifest correctedManifest, ReadOnlyInventoryReader reader,
            RunOutput output, Clock clock) {
        byte[] emergencyStatusReserve = new byte[1024 * 1024];
        try {
            InventorySummary summary = scan(oldManifest, correctedManifest, reader, output, clock);
            if (summary.malformedDocuments() > 0) {
                output.fail(summary, "MALFORMED_LIVE_DOCUMENT", clock.instant());
                System.out.println("Mayo read-only inventory failed closed: MALFORMED_LIVE_DOCUMENT");
                return 1;
            }
            output.complete(summary, clock.instant());
            System.out.println(summary.display());
            return summary.count(InventoryCategory.UNEXPECTED_CONFLICT) == 0
                    && summary.count(InventoryCategory.UNKNOWN_EXTRA) == 0 ? 0 : 1;
        } catch (Throwable failure) {
            emergencyStatusReserve = null;
            if (failure instanceof ThreadDeath death) throw death;
            try {
                output.fail(safeCategory(failure), clock.instant());
            } catch (Throwable ignored) {
                // Console failure remains authoritative if the disk cannot accept the FAILED marker.
            }
            System.out.println("Mayo read-only inventory failed closed: " + safeCategory(failure));
            return 1;
        } finally {
            if (emergencyStatusReserve != null) emergencyStatusReserve[0] = 0;
        }
    }

    static InventorySummary scan(Manifest oldManifest, Manifest correctedManifest, ReadOnlyInventoryReader reader,
            RunOutput output, Clock clock) throws Exception {
        EnumMap<InventoryCategory, Long> counts = emptyCounts();
        TreeSet<String> missing = new TreeSet<>(correctedManifest.byId().keySet());
        long processed = 0;
        long malformedDocuments = 0;
        String cursor = null;
        while (true) {
            List<InventoryDocument> page = reader.readPageAfter(cursor, PAGE_SIZE);
            if (page == null || page.size() > PAGE_SIZE) {
                throw new IllegalStateException("Inventory reader returned an invalid page.");
            }
            if (page.isEmpty()) break;
            String previous = cursor;
            for (InventoryDocument live : page) {
                if (live == null || live.documentId() == null || live.documentId().isBlank()
                        || (previous != null && live.documentId().compareTo(previous) <= 0)) {
                    throw new IllegalStateException("Inventory pagination is not strictly increasing by document ID.");
                }
                previous = live.documentId();
                ExpectedDocument corrected = correctedManifest.byId().get(live.documentId());
                ExpectedDocument old = oldManifest.byId().get(live.documentId());
                InventoryEntry entry = classify(live, old, corrected);
                if (!live.malformedFields().isEmpty()) malformedDocuments++;
                output.writeLive(entry);
                counts.compute(entry.category(), (ignored, count) -> count + 1);
                if (corrected != null) missing.remove(live.documentId());
                processed++;
            }
            cursor = previous;
            output.pageCompleted(processed, cursor, counts, clock.instant());
            page = null;
        }
        for (String missingId : missing) {
            InventoryEntry entry = new InventoryEntry(InventoryCategory.EXPECTED_NEW_MISSING, missingId,
                    oldManifest.byId().containsKey(missingId)
                            ? "EXPECTED_RETAINED_ID_MISSING" : "EXPECTED_NEW_ID_MISSING",
                    null);
            output.writeMissing(entry);
            counts.compute(entry.category(), (ignored, count) -> count + 1);
        }
        output.flush();
        return new InventorySummary(Map.copyOf(counts), processed, correctedManifest.byId().size(), cursor,
                oldManifest.byId().size(), correctedManifest.byId().size(), malformedDocuments);
    }

    static InventoryEntry classify(InventoryDocument live, ExpectedDocument old, ExpectedDocument corrected) {
        if (!live.malformedFields().isEmpty()) {
            return new InventoryEntry(corrected == null ? InventoryCategory.UNKNOWN_EXTRA
                    : InventoryCategory.UNEXPECTED_CONFLICT, live.documentId(),
                    "MALFORMED_LIVE_DOCUMENT:" + String.join(",", live.malformedFields()), live);
        }
        if (corrected == null) {
            InventoryCategory category = old == null ? InventoryCategory.UNKNOWN_EXTRA : InventoryCategory.CURRENT_STALE;
            return new InventoryEntry(category, live.documentId(), category.name(), live);
        }
        if (!metadataMatches(live, corrected) && old != null && metadataMatches(live, old)) {
            return new InventoryEntry(InventoryCategory.EXPECTED_REEMBED, live.documentId(),
                    "LIVE_DOCUMENT_MATCHES_OLD_EXPECTED_STATE", live);
        }
        if (!metadataMatches(live, corrected)) {
            return new InventoryEntry(InventoryCategory.UNEXPECTED_CONFLICT, live.documentId(),
                    "EXPECTED_ID_WITH_METADATA_MISMATCH", live);
        }
        if (!embeddingMatches(live, corrected)) {
            return new InventoryEntry(InventoryCategory.EXPECTED_REEMBED, live.documentId(),
                    "EMBEDDING_EVIDENCE_NOT_CURRENT", live);
        }
        return new InventoryEntry(InventoryCategory.EXPECTED_UNCHANGED, live.documentId(),
                "FULL_SAFE_METADATA_AND_EMBEDDING_EVIDENCE_MATCH", live);
    }

    static Manifest loadManifest(Path path, String label) throws IOException {
        Map<String, ExpectedDocument> byId = new HashMap<>();
        try (JsonParser parser = JSON.getFactory().createParser(path.toFile())) {
            if (parser.nextToken() != JsonToken.START_ARRAY) {
                throw new IllegalArgumentException(label + " manifest must be a JSON array.");
            }
            while (parser.nextToken() != JsonToken.END_ARRAY) {
                MayoKnowledgeChunk chunk = JSON.readValue(parser, MayoKnowledgeChunk.class);
                if (chunk == null || chunk.chunkId() == null || chunk.chunkId().isBlank()) {
                    throw new IllegalArgumentException(label + " manifest contains a missing chunk identity.");
                }
                if (!MayoHashing.sha256(chunk.text()).equals(chunk.contentHash())) {
                    throw new IllegalArgumentException(label + " manifest contains a content hash mismatch.");
                }
                ExpectedDocument compact = ExpectedDocument.from(chunk);
                if (byId.putIfAbsent(compact.chunkId(), compact) != null) {
                    throw new IllegalArgumentException(label + " manifest contains a duplicate chunk ID.");
                }
            }
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException(label + " manifest contains trailing JSON data.");
            }
        }
        return new Manifest(Map.copyOf(byId));
    }

    static Manifest manifest(List<MayoKnowledgeChunk> chunks) {
        Map<String, ExpectedDocument> byId = new HashMap<>();
        for (MayoKnowledgeChunk chunk : chunks) {
            ExpectedDocument compact = ExpectedDocument.from(chunk);
            if (byId.putIfAbsent(compact.chunkId(), compact) != null) {
                throw new IllegalArgumentException("Manifest contains a duplicate chunk ID.");
            }
        }
        return new Manifest(Map.copyOf(byId));
    }

    static void validateEnvironment(Map<String, String> environment) {
        if (environment == null || !ENABLE_VALUE.equals(environment.get("MAYO_LIVE_INVENTORY_ENABLED"))) {
            throw new IllegalStateException("LIVE_INVENTORY_DISABLED");
        }
        if (environment.containsKey("FIRESTORE_EMULATOR_HOST")) {
            throw new IllegalStateException("EMULATOR_BLOCKED");
        }
    }

    static void verifyTarget(FirestoreOptions options) {
        if (options == null || !PROJECT.equals(options.getProjectId()) || !DATABASE.equals(options.getDatabaseId())) {
            throw new IllegalStateException("TARGET_MISMATCH");
        }
        if (options.getEmulatorHost() != null) throw new IllegalStateException("EMULATOR_BLOCKED");
    }

    static void validateCollection(String collection) {
        if (!COLLECTION.equals(collection)) throw new IllegalArgumentException("COLLECTION_BLOCKED");
    }

    private static Path validateOutput(String value) {
        Path output = value == null ? null : Path.of(value).toAbsolutePath().normalize();
        Path allowed = Path.of("target").toAbsolutePath().normalize();
        if (output == null || !output.startsWith(allowed) || output.equals(allowed)) {
            throw new IllegalArgumentException("Inventory output must be a directory below target.");
        }
        return output;
    }

    private static boolean metadataMatches(InventoryDocument live, ExpectedDocument expected) {
        return live.documentId().equals(live.chunkId())
                && expected.source().equals(live.source())
                && expected.sourceDocument().equals(live.sourceDocument())
                && expected.sourceVersion().equals(live.sourceVersion())
                && Objects.equals(expected.testId(), live.testId())
                && expected.testName().equals(live.testName())
                && expected.section().equals(live.section())
                && expected.chunkPart() == live.chunkPart()
                && expected.pageStart() == live.pageStart()
                && expected.pageEnd() == live.pageEnd()
                && Objects.equals(expected.biomarkerCode(), live.biomarkerCode())
                && Objects.equals(expected.panel(), live.panel())
                && expected.contentHash().equals(live.contentHash());
    }

    private static boolean embeddingMatches(InventoryDocument live, ExpectedDocument expected) {
        return expected.embeddingInputFingerprint().equals(live.embeddingInputHash())
                && "gemini-embedding-2".equals(live.embeddingModel())
                && live.embeddingDimensions() == 1536
                && live.vectorPresent();
    }

    private static EnumMap<InventoryCategory, Long> emptyCounts() {
        EnumMap<InventoryCategory, Long> counts = new EnumMap<>(InventoryCategory.class);
        for (InventoryCategory category : InventoryCategory.values()) counts.put(category, 0L);
        return counts;
    }

    private static Firestore openFirestore() throws Exception {
        FirestoreOptions options = FirestoreOptions.newBuilder()
                .setCredentials(GoogleCredentials.getApplicationDefault())
                .setProjectId(PROJECT).setDatabaseId(DATABASE).build();
        verifyTarget(options);
        return options.getService();
    }

    private static String safeCategory(Throwable failure) {
        if (failure instanceof OutOfMemoryError) return "MEMORY_FAILURE";
        String message = failure.getMessage();
        if (message != null && List.of("LIVE_INVENTORY_DISABLED", "EMULATOR_BLOCKED", "TARGET_MISMATCH",
                "COLLECTION_BLOCKED").contains(message)) return message;
        if (failure instanceof IllegalArgumentException) return "INVALID_INPUT";
        if (failure instanceof IOException) return "OUTPUT_FAILURE";
        return "READ_OR_PROCESSING_FAILURE";
    }

    interface ReadOnlyInventoryReader {
        List<InventoryDocument> readPageAfter(String exclusiveDocumentId, int limit) throws Exception;
    }

    private static final class FirestoreReadOnlyReader implements ReadOnlyInventoryReader {
        private final CollectionReference collection;

        private FirestoreReadOnlyReader(Firestore firestore) {
            validateCollection(COLLECTION);
            this.collection = firestore.collection(COLLECTION);
            if (!COLLECTION.equals(collection.getPath()) || collection.getParent() != null) {
                throw new IllegalStateException("Mayo inventory collection must be a root collection.");
            }
        }

        @Override
        public List<InventoryDocument> readPageAfter(String exclusiveDocumentId, int limit) throws Exception {
            if (limit < 1 || limit > PAGE_SIZE) throw new IllegalArgumentException("Inventory page limit is invalid.");
            Query metadataQuery = page(collection.select(METADATA_FIELDS), exclusiveDocumentId, limit);
            Query vectorQuery = page(collection.select(VECTOR_PRESENCE_FIELD), exclusiveDocumentId, limit);
            List<? extends DocumentSnapshot> metadata = metadataQuery.get().get().getDocuments();
            if (metadata.isEmpty()) return List.of();
            List<? extends DocumentSnapshot> vectors = vectorQuery.get().get().getDocuments();
            if (metadata.size() != vectors.size()) {
                throw new IllegalStateException("Metadata and vector-presence pages differ in size.");
            }
            List<InventoryDocument> result = new ArrayList<>(metadata.size());
            for (int index = 0; index < metadata.size(); index++) {
                DocumentSnapshot data = metadata.get(index);
                DocumentSnapshot vector = vectors.get(index);
                if (!data.getId().equals(vector.getId())) {
                    throw new IllegalStateException("Metadata and vector-presence page identities differ.");
                }
                result.add(toInventory(data, vector));
            }
            return List.copyOf(result);
        }

        private static Query page(Query query, String exclusiveDocumentId, int limit) {
            Query ordered = query.orderBy(FieldPath.documentId()).limit(limit);
            return exclusiveDocumentId == null ? ordered : ordered.startAfter(exclusiveDocumentId);
        }

        private static InventoryDocument toInventory(DocumentSnapshot data, DocumentSnapshot vector) {
            List<String> malformed = new ArrayList<>();
            String chunkId = string(data, "chunkId", true, malformed);
            String source = string(data, "source", true, malformed);
            String sourceDocument = string(data, "sourceDocument", true, malformed);
            String sourceVersion = string(data, "sourceVersion", true, malformed);
            String testId = string(data, "testId", false, malformed);
            String testName = string(data, "testName", true, malformed);
            String section = string(data, "section", true, malformed);
            int chunkPart = integer(data, "chunkPart", malformed);
            int pageStart = integer(data, "pageStart", malformed);
            int pageEnd = integer(data, "pageEnd", malformed);
            String biomarkerCode = string(data, "biomarkerCode", false, malformed);
            String panel = string(data, "panel", false, malformed);
            String contentHash = string(data, "contentHash", true, malformed);
            String inputHash = string(data, "embeddingInputHash", true, malformed);
            String model = string(data, "embeddingModel", true, malformed);
            int dimensions = integer(data, "embeddingDimensions", malformed);
            Object embedding = vector.get("embedding");
            boolean vectorPresent = embedding instanceof VectorValue;
            if (embedding != null && !vectorPresent) malformed.add("embedding:type");
            return new InventoryDocument(data.getId(), chunkId, source, sourceDocument, sourceVersion, testId,
                    testName, section, chunkPart, pageStart, pageEnd, biomarkerCode, panel, contentHash, inputHash,
                    model, dimensions, vectorPresent, List.copyOf(malformed));
        }

        private static String string(DocumentSnapshot snapshot, String field, boolean required, List<String> malformed) {
            Object value = snapshot.get(field);
            if (value == null) {
                if (required) malformed.add(field + ":missing");
                return null;
            }
            if (!(value instanceof String text)) {
                malformed.add(field + ":type");
                return null;
            }
            if (required && text.isBlank()) malformed.add(field + ":blank");
            return text.isBlank() ? null : text;
        }

        private static int integer(DocumentSnapshot snapshot, String field, List<String> malformed) {
            Object value = snapshot.get(field);
            if (!(value instanceof Number number)) {
                malformed.add(field + (value == null ? ":missing" : ":type"));
                return 0;
            }
            long exact = number.longValue();
            if (exact < 1 || exact > Integer.MAX_VALUE || number.doubleValue() != exact) {
                malformed.add(field + ":value");
                return 0;
            }
            return (int) exact;
        }
    }

    static final class RunOutput implements AutoCloseable {
        private final Path directory;
        private final Instant startedAt;
        private final BufferedWriter liveDocuments;
        private final BufferedWriter unexpected;
        private final BufferedWriter stale;
        private final BufferedWriter reembed;
        private final BufferedWriter missing;
        private long processed;
        private String lastDocumentId;
        private Map<InventoryCategory, Long> counts = Map.copyOf(emptyCounts());

        private RunOutput(Path directory, Instant startedAt, BufferedWriter liveDocuments, BufferedWriter unexpected,
                BufferedWriter stale, BufferedWriter reembed, BufferedWriter missing) {
            this.directory = directory;
            this.startedAt = startedAt;
            this.liveDocuments = liveDocuments;
            this.unexpected = unexpected;
            this.stale = stale;
            this.reembed = reembed;
            this.missing = missing;
        }

        static RunOutput open(Path directory, Instant startedAt) throws IOException {
            Files.createDirectories(directory);
            Files.deleteIfExists(directory.resolve("summary.json"));
            Files.deleteIfExists(directory.resolve("status.json.tmp"));
            Files.deleteIfExists(directory.resolve("live-summary.json"));
            Files.deleteIfExists(directory.resolve("live-reconciliation.jsonl"));
            BufferedWriter live = null, unexpected = null, stale = null, reembed = null, missing = null;
            try {
                live = writer(directory.resolve("live-documents.jsonl"));
                unexpected = writer(directory.resolve("unexpected-live.jsonl"));
                stale = writer(directory.resolve("stale-live.jsonl"));
                reembed = writer(directory.resolve("reembed-required.jsonl"));
                missing = writer(directory.resolve("missing-corrected.jsonl"));
                RunOutput output = new RunOutput(directory, startedAt, live, unexpected, stale, reembed, missing);
                output.writeStatus("IN_PROGRESS", null, startedAt);
                return output;
            } catch (IOException failure) {
                closeQuietly(live, unexpected, stale, reembed, missing);
                throw failure;
            }
        }

        void writeLive(InventoryEntry entry) throws IOException {
            line(liveDocuments, entry);
            switch (entry.category()) {
                case EXPECTED_REEMBED -> line(reembed, entry);
                case CURRENT_STALE -> line(stale, entry);
                case UNEXPECTED_CONFLICT, UNKNOWN_EXTRA -> line(unexpected, entry);
                default -> { }
            }
        }

        void writeMissing(InventoryEntry entry) throws IOException {
            line(missing, entry);
        }

        void pageCompleted(long processed, String lastDocumentId, Map<InventoryCategory, Long> counts, Instant now)
                throws IOException {
            this.processed = processed;
            this.lastDocumentId = lastDocumentId;
            this.counts = Map.copyOf(counts);
            flush();
            writeStatus("IN_PROGRESS", null, now);
        }

        void complete(InventorySummary summary, Instant completedAt) throws IOException {
            this.processed = summary.processedDocuments();
            this.lastDocumentId = summary.lastDocumentId();
            this.counts = summary.counts();
            flush();
            JSON.writerWithDefaultPrettyPrinter().writeValue(directory.resolve("summary.json").toFile(), summary);
            writeStatus("COMPLETED", null, completedAt);
        }

        void fail(String category, Instant failedAt) throws IOException {
            flush();
            writeStatus("FAILED", category, failedAt);
        }

        void fail(InventorySummary summary, String category, Instant failedAt) throws IOException {
            this.processed = summary.processedDocuments();
            this.lastDocumentId = summary.lastDocumentId();
            this.counts = summary.counts();
            fail(category, failedAt);
        }

        void flush() throws IOException {
            liveDocuments.flush();
            unexpected.flush();
            stale.flush();
            reembed.flush();
            missing.flush();
        }

        private void writeStatus(String status, String failureCategory, Instant timestamp) throws IOException {
            RunStatus value = new RunStatus(status, processed, lastDocumentId, startedAt.toString(),
                    "COMPLETED".equals(status) ? timestamp.toString() : null,
                    "FAILED".equals(status) ? timestamp.toString() : null, failureCategory, counts);
            Path temporary = directory.resolve("status.json.tmp");
            Path target = directory.resolve("status.json");
            JSON.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), value);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }

        private static BufferedWriter writer(Path path) throws IOException {
            return Files.newBufferedWriter(path, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
        }

        private static void line(BufferedWriter writer, InventoryEntry entry) throws IOException {
            writer.write(JSON.writeValueAsString(entry));
            writer.newLine();
        }

        private static void closeQuietly(BufferedWriter... writers) {
            for (BufferedWriter writer : writers) if (writer != null) try { writer.close(); } catch (IOException ignored) { }
        }

        @Override
        public void close() throws IOException {
            IOException failure = null;
            for (BufferedWriter writer : List.of(liveDocuments, unexpected, stale, reembed, missing)) {
                try { writer.close(); } catch (IOException exception) { if (failure == null) failure = exception; }
            }
            if (failure != null) throw failure;
        }
    }

    enum InventoryCategory {
        EXPECTED_UNCHANGED, EXPECTED_REEMBED, EXPECTED_NEW_MISSING, CURRENT_STALE, UNEXPECTED_CONFLICT, UNKNOWN_EXTRA
    }

    record Manifest(Map<String, ExpectedDocument> byId) {
    }

    record ExpectedDocument(String chunkId, String source, String sourceDocument, String sourceVersion,
            String testId, String testName, String section, int chunkPart, int pageStart, int pageEnd,
            String biomarkerCode, String panel, String contentHash, String embeddingInputFingerprint) {
        static ExpectedDocument from(MayoKnowledgeChunk chunk) {
            return new ExpectedDocument(chunk.chunkId(), chunk.source(), chunk.sourceDocument().name(),
                    chunk.sourceVersion(), chunk.testId(), chunk.testName(), chunk.section(), chunk.chunkPart(),
                    chunk.pageStart(), chunk.pageEnd(), chunk.biomarkerCode(), chunk.panel(), chunk.contentHash(),
                    MayoCorpusMigrationDryRun.fingerprint(chunk));
        }
    }

    record InventoryDocument(String documentId, String chunkId, String source, String sourceDocument,
            String sourceVersion, String testId, String testName, String section, int chunkPart, int pageStart,
            int pageEnd, String biomarkerCode, String panel, String contentHash, String embeddingInputHash,
            String embeddingModel, int embeddingDimensions, boolean vectorPresent, List<String> malformedFields) {
        InventoryDocument {
            malformedFields = malformedFields == null ? List.of() : List.copyOf(malformedFields);
        }
    }

    record InventoryEntry(InventoryCategory category, String chunkId, String reason, InventoryDocument live) {
    }

    record InventorySummary(Map<InventoryCategory, Long> counts, long processedDocuments,
            int correctedExpectedDocuments, String lastDocumentId, int oldManifestDocuments,
            int correctedManifestDocuments, long malformedDocuments) {
        long count(InventoryCategory category) {
            return counts.getOrDefault(category, 0L);
        }

        String display() {
            return "processed=" + processedDocuments + ", correctedExpected=" + correctedExpectedDocuments
                    + ", lastDocumentId=" + lastDocumentId + ", counts=" + counts;
        }
    }

    record RunStatus(String status, long processedDocuments, String lastDocumentId, String startedAt,
            String completedAt, String failedAt, String failureCategory, Map<InventoryCategory, Long> counts) {
    }
}
