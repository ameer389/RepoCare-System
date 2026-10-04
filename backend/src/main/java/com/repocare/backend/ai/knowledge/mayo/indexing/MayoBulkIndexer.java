package com.repocare.backend.ai.knowledge.mayo.indexing;

import com.google.api.gax.rpc.ApiException;
import com.repocare.backend.RepoCareBackendApplication;
import com.repocare.backend.ai.embedding.EmbeddingProviderException;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeChunk;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeIngestionService;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeIngestionException;
import com.repocare.backend.ai.knowledge.mayo.MayoKnowledgeSource;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Local sequential operator tool. Firestore currentness is its only durable checkpoint. */
@Component
@Lazy
@Profile("!test")
public class MayoBulkIndexer {
    private static final long[] RATE_MINUTES = {1, 2, 5, 10, 30, 60};
    private static final long[] TRANSIENT_SECONDS = {5, 15, 30, 60};
    private static final Path LOCK_PATH = Path.of("target/mayo-bulk-indexer.lock");
    private static final Path REPORT_PATH = Path.of("target/mayo-bulk-indexer-report.txt");
    private final MayoKnowledgeIngestionService ingestion;
    private final MayoKnowledgeIndexingService indexing;
    private final MayoVectorKnowledgeRepository repository;
    private final Sleeper sleeper;
    private final Clock clock;
    private final Consumer<String> output;

    @Autowired
    public MayoBulkIndexer(@Lazy MayoKnowledgeIngestionService ingestion,
            @Lazy MayoKnowledgeIndexingService indexing, @Lazy MayoVectorKnowledgeRepository repository) {
        this(ingestion, indexing, repository, duration -> Thread.sleep(duration.toMillis()),
                Clock.systemUTC(), System.out::println);
    }

    MayoBulkIndexer(MayoKnowledgeIngestionService ingestion, MayoKnowledgeIndexingService indexing,
            MayoVectorKnowledgeRepository repository, Sleeper sleeper, Clock clock, Consumer<String> output) {
        this.ingestion = ingestion;
        this.indexing = indexing;
        this.repository = repository;
        this.sleeper = sleeper;
        this.clock = clock;
        this.output = output;
    }

    public static void main(String[] args) {
        Report report;
        Configuration configuration = new Configuration(null, "", null, "", REPORT_PATH);
        try {
            configuration = Configuration.from(System.getenv());
            try (var context = new SpringApplicationBuilder(RepoCareBackendApplication.class)
                    .web(WebApplicationType.NONE).lazyInitialization(true).run(args)) {
                report = context.getBean(MayoBulkIndexer.class).run(configuration);
            }
        } catch (RuntimeException exception) {
            Progress progress = new Progress(Instant.now());
            progress.state = State.FAILED;
            progress.failure = "Headless startup/shutdown failed; check local configuration (details suppressed).";
            report = progress.report(configuration, Instant.now());
            publish(report, configuration.reportPath(), System.out::println);
        }
        if (report.status() != State.COMPLETED) {
            System.exit(1);
        }
    }

    public Report run(Configuration configuration) {
        return run(configuration, LOCK_PATH);
    }

    // Tests use an isolated lock directory; production always uses the same local lock.
    Report run(Configuration configuration, Path lockPath) {
        Progress progress = new Progress(clock.instant());
        try {
            Files.createDirectories(lockPath.toAbsolutePath().getParent());
            try (FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                try (FileLock lock = acquire(channel)) {
                    execute(configuration, progress);
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            fail(progress, "Interrupted; restart to resume from Firestore.");
        } catch (RuntimeException | IOException exception) {
            fail(progress, safeFailure(exception));
        }
        Report report = progress.report(configuration, clock.instant());
        publish(report, configuration.reportPath(), output);
        return report;
    }

    private static FileLock acquire(FileChannel channel) throws IOException {
        try {
            FileLock lock = channel.tryLock();
            if (lock != null) {
                return lock;
            }
        } catch (OverlappingFileLockException exception) {
            // Same-JVM contention has the same meaning as another process holding the lock.
        }
        throw new Failure("Another Mayo Bulk Indexer is already running.");
    }

    private void execute(Configuration configuration, Progress progress) throws InterruptedException {
        state(progress, State.PREFLIGHT);
        validateInput(configuration.standardPdf(), configuration.standardVersion(), "STANDARD");
        validateInput(configuration.interpretivePdf(), configuration.interpretiveVersion(), "INTERPRETIVE");
        List<MayoKnowledgeChunk> standard = ingest(configuration.standardPdf(), MayoSourceDocument.STANDARD,
                configuration.standardVersion());
        progress.standard = standard.size();
        List<MayoKnowledgeChunk> interpretive = ingest(configuration.interpretivePdf(), MayoSourceDocument.INTERPRETIVE,
                configuration.interpretiveVersion());
        progress.interpretive = interpretive.size();
        List<MayoKnowledgeChunk> chunks = new ArrayList<>(standard);
        chunks.addAll(interpretive);
        chunks = List.copyOf(chunks);
        Map<String, MayoKnowledgeChunk> expected = new LinkedHashMap<>();
        for (MayoKnowledgeChunk chunk : chunks) {
            if (expected.putIfAbsent(chunk.chunkId(), chunk) != null) {
                throw new Failure("Duplicate expected chunk ID: " + safeId(chunk.chunkId()));
            }
        }
        checkIdentities(expected, progress);
        state(progress, State.RUNNING);
        for (MayoKnowledgeChunk chunk : chunks) {
            progress.activeChunk = true;
            MayoKnowledgeIndexingResult result = retry(
                    () -> indexing.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, false)), progress);
            if (current(result)) {
                progress.alreadyCurrent++;
            } else if (result != null && result.equals(new MayoKnowledgeIndexingResult(1, 1, 0, 1, 1, 1))) {
                progress.newlyIndexed++;
                progress.activeChunk = false;
                output.accept(progress.counters());
                pause(Duration.ofSeconds(5));
            } else {
                throw new Failure("Unexpected single-chunk indexing result.");
            }
            progress.activeChunk = false;
        }
        state(progress, State.VERIFYING);
        for (MayoKnowledgeChunk chunk : chunks) {
            MayoKnowledgeIndexingResult result = retry(
                    () -> indexing.index(List.of(chunk), new MayoKnowledgeIndexingOptions(1, true)), progress);
            if (current(result)) {
                progress.verified++;
            } else if (result != null && result.equals(new MayoKnowledgeIndexingResult(1, 1, 0, 1, 0, 0))) {
                progress.missing++;
            } else {
                throw new Failure("Unexpected single-chunk verification result.");
            }
        }
        checkIdentities(expected, progress);
        if (progress.missing != 0) {
            progress.failedChunks = progress.missing;
            throw new Failure("Final verification found missing/stale expected chunks.");
        }
        state(progress, State.COMPLETED);
    }

    private List<MayoKnowledgeChunk> ingest(Path path, MayoSourceDocument source, String version) {
        List<MayoKnowledgeChunk> chunks = List.copyOf(ingestion.ingest(path, source, version));
        if (chunks.isEmpty()) {
            throw new Failure(source + " ingestion produced no chunks.");
        }
        if (chunks.stream().anyMatch(chunk -> chunk.chunkId() == null || chunk.chunkId().isBlank()
                || chunk.sourceDocument() != source || !version.equals(chunk.sourceVersion())
                || !MayoKnowledgeSource.SOURCE.equals(chunk.source()))) {
            throw new Failure(source + " ingestion produced inconsistent identity metadata.");
        }
        return chunks;
    }

    private void checkIdentities(Map<String, MayoKnowledgeChunk> expected, Progress progress)
            throws InterruptedException {
        var stored = retry(repository::listStoredChunkIdentities, progress);
        int conflicts = 0;
        List<String> samples = new ArrayList<>();
        for (var identity : stored) {
            MayoKnowledgeChunk chunk = identity == null ? null : expected.get(identity.documentId());
            if (chunk == null || !chunk.chunkId().equals(identity.chunkId())
                    || !chunk.source().equals(identity.source())
                    || !chunk.sourceDocument().name().equals(identity.sourceDocument())
                    || !chunk.sourceVersion().equals(identity.sourceVersion())) {
                conflicts++;
                if (samples.size() < 5) {
                    samples.add(safeId(identity == null ? null : identity.documentId()));
                }
            }
        }
        if (conflicts > 0) {
            throw new Failure("Stored corpus conflicts (unexpected version, stale ID or malformed metadata): "
                    + conflicts + "; sample IDs: " + samples + ". No documents were deleted.");
        }
    }

    private <T> T retry(Supplier<T> operation, Progress progress) throws InterruptedException {
        int rateStep = 0;
        long rateRetries = 0;
        int transientRetries = 0;
        int invalidRetries = 0;
        while (true) {
            interrupted();
            try {
                return operation.get();
            } catch (EmbeddingProviderException exception) {
                interrupted();
                switch (exception.reason()) {
                    case RATE_LIMIT -> {
                        progress.rateLimitEvents++;
                        State previous = progress.state;
                        state(progress, State.WAITING_RATE_LIMIT);
                        Duration delay = Duration.ofMinutes(RATE_MINUTES[rateStep]);
                        rateStep = Math.min(rateStep + 1, RATE_MINUTES.length - 1);
                        output.accept("Rate limit: retry " + (++rateRetries) + ", waiting " + delay
                                + "; " + progress.counters());
                        pause(delay);
                        state(progress, previous);
                    }
                    case NETWORK_ERROR, PROVIDER_ERROR -> {
                        if (transientRetries == TRANSIENT_SECONDS.length) {
                            throw exception;
                        }
                        transientPause(progress, transientRetries++);
                    }
                    case INVALID_RESPONSE -> {
                        if (invalidRetries++ >= 1) {
                            throw exception;
                        }
                        transientPause(progress, 0);
                    }
                    default -> throw exception;
                }
            } catch (FirestorePersistenceException exception) {
                interrupted();
                if (!transientPersistence(exception) || transientRetries == TRANSIENT_SECONDS.length) {
                    throw exception;
                }
                transientPause(progress, transientRetries++);
            }
        }
    }

    private static boolean transientPersistence(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ApiException api) {
                return switch (api.getStatusCode().getCode()) {
                    case UNAVAILABLE, DEADLINE_EXCEEDED, RESOURCE_EXHAUSTED, ABORTED, INTERNAL -> true;
                    default -> false;
                };
            }
        }
        return false;
    }

    private void transientPause(Progress progress, int retry) throws InterruptedException {
        progress.transientRetries++;
        Duration delay = Duration.ofSeconds(TRANSIENT_SECONDS[retry]);
        output.accept("Transient retry " + (retry + 1) + ", waiting " + delay + "; " + progress.counters());
        pause(delay);
    }

    private void pause(Duration duration) throws InterruptedException {
        interrupted();
        sleeper.sleep(duration);
        interrupted();
    }

    private static void interrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
    }

    private static boolean current(MayoKnowledgeIndexingResult result) {
        return new MayoKnowledgeIndexingResult(1, 1, 1, 0, 0, 0).equals(result);
    }

    private static void validateInput(Path path, String version, String source) {
        if (version == null || version.isBlank()) {
            throw new Failure(source + " source version is required.");
        }
        if (path == null || !Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new Failure(source + " PDF must be an existing readable regular file.");
        }
    }

    private void state(Progress progress, State state) {
        progress.state = state;
        output.accept(state + ": " + progress.counters());
    }

    private static String safeId(String value) {
        if (value == null) {
            return "<missing>";
        }
        String sanitized = value.replaceAll("[^a-zA-Z0-9_.-]", "_");
        return sanitized.substring(0, Math.min(sanitized.length(), 80));
    }

    private static String safeFailure(RuntimeException exception) {
        if (exception instanceof Failure) {
            return exception.getMessage();
        }
        if (exception instanceof EmbeddingProviderException provider) {
            return "Embedding provider failure: " + provider.reason() + ".";
        }
        if (exception instanceof FirestorePersistenceException) {
            return "Firestore read/write or document integrity failure; retry budget exhausted or non-transient failure.";
        }
        if (exception instanceof MayoKnowledgeIngestionException) {
            return "PDF ingestion failed before embedding; check that both inputs are usable Mayo PDFs.";
        }
        if (exception instanceof org.springframework.beans.BeansException) {
            return "Indexing dependency initialization failed; check Gemini and Firebase configuration.";
        }
        return "Configuration, ingestion or indexing failure (details suppressed).";
    }

    private static String safeFailure(Exception exception) {
        return exception instanceof RuntimeException runtime ? safeFailure(runtime)
                : "Local process lock could not be opened or released.";
    }

    private static void fail(Progress progress, String reason) {
        progress.state = State.FAILED;
        progress.failure = reason;
        if (progress.activeChunk) {
            progress.failedChunks++;
        }
    }

    private static void publish(Report report, Path path, Consumer<String> output) {
        output.accept(report.text());
        try {
            Files.createDirectories(path.toAbsolutePath().getParent());
            Files.writeString(path, report.text());
        } catch (IOException | RuntimeException exception) {
            output.accept("WARNING: TXT report export failed; the console report and corpus status remain authoritative.");
        }
    }

    public enum State { STARTING, PREFLIGHT, RUNNING, WAITING_RATE_LIMIT, VERIFYING, COMPLETED, FAILED }

    @FunctionalInterface
    interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    public record Configuration(Path standardPdf, String standardVersion, Path interpretivePdf,
            String interpretiveVersion, Path reportPath) {
        public Configuration {
            standardVersion = standardVersion == null ? "" : standardVersion.strip();
            interpretiveVersion = interpretiveVersion == null ? "" : interpretiveVersion.strip();
            reportPath = reportPath == null ? REPORT_PATH : reportPath;
        }

        static Configuration from(Map<String, String> environment) {
            return new Configuration(path(environment.get("MAYO_STANDARD_PDF")), environment.get("MAYO_STANDARD_VERSION"),
                    path(environment.get("MAYO_INTERPRETIVE_PDF")), environment.get("MAYO_INTERPRETIVE_VERSION"),
                    path(environment.get("MAYO_BULK_REPORT_PATH")));
        }

        private static Path path(String value) {
            return value == null || value.isBlank() ? null : Path.of(value.strip());
        }
    }

    public record Report(State status, int expected, int alreadyCurrent, int newlyIndexed, long rateLimitEvents,
            long transientRetries, int failedChunks, int verified, int missing, String text) { }

    private static final class Failure extends RuntimeException {
        private Failure(String message) { super(message); }
    }

    private static final class Progress {
        private final Instant started;
        private State state = State.STARTING;
        private int standard;
        private int interpretive;
        private int alreadyCurrent;
        private int newlyIndexed;
        private long rateLimitEvents;
        private long transientRetries;
        private int failedChunks;
        private int verified;
        private int missing;
        private boolean activeChunk;
        private String failure = "none";

        private Progress(Instant started) { this.started = started; }

        private String counters() {
            return "expected=" + (standard + interpretive) + ", current=" + alreadyCurrent
                    + ", indexed=" + newlyIndexed + ", rate limits=" + rateLimitEvents
                    + ", transient retries=" + transientRetries;
        }

        private Report report(Configuration configuration, Instant ended) {
            int expected = standard + interpretive;
            String text = "REPOCARE MAYO BULK INDEXER\n\nStatus: " + state
                    + "\nStarted: " + started + "\nCompleted: " + ended + "\nElapsed: " + Duration.between(started, ended)
                    + "\n\nSTANDARD:\nVersion: " + safeId(configuration.standardVersion()) + "\nExpected chunks: " + standard
                    + "\n\nINTERPRETIVE:\nVersion: " + safeId(configuration.interpretiveVersion())
                    + "\nExpected chunks: " + interpretive + "\n\nTotal expected chunks: " + expected
                    + "\nAlready current: " + alreadyCurrent + "\nNewly indexed this run: " + newlyIndexed
                    + "\nRate-limit events: " + rateLimitEvents + "\nTransient retries: " + transientRetries
                    + "\nFailed chunks: " + failedChunks + "\nReason: " + failure
                    + "\n\nFinal verification:\nExpected: " + expected + "\nCurrent and valid: " + verified
                    + "\nMissing/stale: " + missing + "\nUnverified: " + (expected - verified - missing)
                    + "\n\nEmbedding model: gemini-embedding-2\nEmbedding dimensions: 1536"
                    + "\nTechnical verification: " + (state == State.COMPLETED ? "PASS" : "FAIL / INCOMPLETE")
                    + "\n\nSemantic retrieval evaluation: DEFERRED TO PHASE 9\n\nFINAL STATUS: " + state + "\n";
            return new Report(state, expected, alreadyCurrent, newlyIndexed, rateLimitEvents,
                    transientRetries, failedChunks, verified, missing, text);
        }
    }
}
