package com.repocare.backend.ai.knowledge.mayo.migration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.RepoCareBackendApplication;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** Guarded operator entry point. Absence of the execute flag always means read-only dry-run. */
public final class MayoBlueGreenMigrationCommand {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final String APPROVED_HASH = "aa8138e1e9067905924f1b0f1048bb6bb56b728a7a3eac8f3dbcb7225b25db54";
    private static final int EXPECTED_COUNT = 42_664;

    private MayoBlueGreenMigrationCommand() { }

    public static void main(String[] args) throws Exception {
        Arguments arguments = Arguments.parse(args, System.getenv());
        MayoMigrationManifest manifest = MayoMigrationManifest.read(arguments.oldManifest(), arguments.correctedManifest());
        if (!arguments.expectedManifestHash().equals(manifest.hash()))
            throw new MayoBlueGreenMigration.MigrationFailure("MANIFEST_HASH_MISMATCH");
        long copies = 0, reembeds = 0, newEmbeds = 0;
        for (MayoBlueGreenMigration.Entry entry : manifest.entries()) {
            switch (entry.action()) {
                case COPY_VERIFIED_VECTOR -> copies++;
                case REEMBED_CHANGED_INPUT -> reembeds++;
                case EMBED_NEW -> newEmbeds++;
            }
        }
        if (copies != 28_238 || reembeds != 75 || newEmbeds != 14_351)
            throw new MayoBlueGreenMigration.MigrationFailure("ACTION_ACCOUNTING_MISMATCH");

        MayoBlueGreenMigration.Config config = new MayoBlueGreenMigration.Config(MayoBlueGreenMigration.PROJECT,
                MayoBlueGreenMigration.DATABASE, MayoBlueGreenMigration.SOURCE_COLLECTION,
                MayoBlueGreenMigration.TARGET_COLLECTION, arguments.expectedManifestHash(), EXPECTED_COUNT,
                MayoBlueGreenMigration.MODEL, MayoBlueGreenMigration.DIMENSIONS,
                MayoBlueGreenMigration.DEFAULT_BATCH_SIZE, arguments.emulatorConfigured(), arguments.execute(),
                arguments.acknowledgement(), arguments.ownerToken());
        config.validateStaticGuards();

        try (BufferedWriter operationLog = openLog(arguments.outputDirectory());
                var context = new SpringApplicationBuilder(RepoCareBackendApplication.class)
                        .web(WebApplicationType.NONE).lazyInitialization(true).run()) {
            Firestore firestore = context.getBean(Firestore.class);
            String actualProject = firestore.getOptions().getProjectId();
            String actualDatabase = firestore.getOptions().getDatabaseId();
            if (!MayoBlueGreenMigration.PROJECT.equals(actualProject)
                    || !MayoBlueGreenMigration.DATABASE.equals(actualDatabase))
                throw new MayoBlueGreenMigration.MigrationFailure("FIRESTORE_TARGET_MISMATCH");

            EmbeddingProvider provider = arguments.execute() ? context.getBean(EmbeddingProvider.class) : null;
            Consumer<String> safeLog = message -> {
                System.out.println(message);
                writeLog(operationLog, message);
            };
            Duration timeout = Duration.ofSeconds(arguments.firestoreTimeoutSeconds());
            MayoBlueGreenMigration.Engine engine = new MayoBlueGreenMigration.Engine(config, manifest,
                    FirestoreMayoMigrationStores.source(firestore, timeout),
                    FirestoreMayoMigrationStores.target(firestore, timeout), provider,
                    FirestoreMayoMigrationStores.states(firestore, timeout),
                    duration -> Thread.sleep(duration.toMillis()), Clock.systemUTC(), safeLog);
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("mode", arguments.execute() ? "EXECUTE" : "DRY_RUN");
            report.put("manifestHash", manifest.hash());
            report.put("expected", manifest.size());
            report.put("sourceCollection", MayoBlueGreenMigration.SOURCE_COLLECTION);
            report.put("targetCollection", MayoBlueGreenMigration.TARGET_COLLECTION);
            Path reportPath = arguments.outputDirectory().resolve("report.json");
            if (arguments.execute())
                finishExecutionReport(reportPath, report, engine.execute(), System.out::println);
            else
                finishDryRunReport(reportPath, report, engine.dryRun(), System.out::println);
        }
    }

    static void finishExecutionReport(Path reportPath, Map<String, Object> report,
            MayoBlueGreenMigration.BuildState build, Consumer<String> output) throws IOException {
        report.put("build", build);
        writeReport(reportPath, report);
        if (build.state() != MayoBlueGreenMigration.State.READY) {
            String category = build.failureCategory() == null
                    ? "EXECUTION_NOT_READY_" + build.state() : build.failureCategory();
            throw new MayoBlueGreenMigration.MigrationFailure(category);
        }
        output.accept("Mayo r2 EXECUTE completed; report=" + reportPath);
    }

    static void finishDryRunReport(Path reportPath, Map<String, Object> report,
            MayoBlueGreenMigration.Plan plan, Consumer<String> output) throws IOException {
        report.put("plan", plan);
        writeReport(reportPath, report);
        output.accept("Mayo r2 DRY_RUN completed; report=" + reportPath);
    }

    private static void writeReport(Path reportPath, Map<String, Object> report) throws IOException {
        JSON.writerWithDefaultPrettyPrinter().writeValue(reportPath.toFile(), report);
    }

    private static BufferedWriter openLog(Path output) throws IOException {
        Files.createDirectories(output);
        if (!Files.isDirectory(output) || !Files.isWritable(output))
            throw new IllegalArgumentException("Migration output directory is not writable.");
        return Files.newBufferedWriter(output.resolve("operations.log"), StandardOpenOption.CREATE,
                StandardOpenOption.APPEND, StandardOpenOption.WRITE);
    }

    private static void writeLog(BufferedWriter writer, String message) {
        try { writer.write(message); writer.newLine(); writer.flush(); }
        catch (IOException failure) { throw new MayoBlueGreenMigration.MigrationFailure("OPERATION_LOG_FAILURE"); }
    }

    record Arguments(Path oldManifest, Path correctedManifest, Path outputDirectory, String expectedManifestHash,
            boolean execute, boolean emulatorConfigured, String acknowledgement, String ownerToken,
            int firestoreTimeoutSeconds) {
        static Arguments parse(String[] args, Map<String, String> environment) {
            Map<String, String> values = new LinkedHashMap<>();
            boolean execute = false;
            for (String argument : args) {
                if ("--execute-blue-green-migration".equals(argument)) execute = true;
                else if (argument.startsWith("--") && argument.contains("=")) {
                    int separator = argument.indexOf('=');
                    values.put(argument.substring(2, separator), argument.substring(separator + 1));
                } else throw new IllegalArgumentException("Unknown migration argument.");
            }
            Path old = requiredPath(values, "old-manifest");
            Path corrected = requiredPath(values, "corrected-manifest");
            Path output = output(values.get("output"));
            String hash = values.get("expected-manifest-hash");
            if (hash == null || hash.isBlank())
                throw new IllegalArgumentException("Missing --expected-manifest-hash.");
            if (!APPROVED_HASH.equals(hash))
                throw new MayoBlueGreenMigration.MigrationFailure("UNAPPROVED_MANIFEST_HASH");
            String owner = execute ? environment.get("MAYO_MIGRATION_OWNER_TOKEN") : "dry-run-no-owner";
            if (execute && (owner == null || owner.isBlank()))
                throw new MayoBlueGreenMigration.MigrationFailure("OWNER_TOKEN_REQUIRED");
            int timeout = positiveInt(values.getOrDefault("firestore-timeout-seconds", "30"),
                    "firestore-timeout-seconds", 300);
            return new Arguments(old, corrected, output, hash, execute,
                    environment.containsKey("FIRESTORE_EMULATOR_HOST"),
                    environment.get("MAYO_MIGRATION_ENABLED"), owner, timeout);
        }

        private static Path requiredPath(Map<String, String> values, String name) {
            String value = values.get(name);
            if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing --" + name + ".");
            Path path = Path.of(value).toAbsolutePath().normalize();
            if (!Files.isRegularFile(path) || !Files.isReadable(path))
                throw new IllegalArgumentException("--" + name + " must be a readable regular file.");
            return path;
        }

        private static Path output(String value) {
            if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing --output.");
            Path output = Path.of(value).toAbsolutePath().normalize();
            Path allowed = Path.of("target").toAbsolutePath().normalize();
            if (!output.startsWith(allowed) || output.equals(allowed))
                throw new IllegalArgumentException("Migration output must be a directory below target.");
            return output;
        }

        private static int positiveInt(String value, String name, int maximum) {
            try {
                int parsed = Integer.parseInt(value);
                if (parsed < 1 || parsed > maximum) throw new NumberFormatException();
                return parsed;
            } catch (NumberFormatException failure) {
                throw new IllegalArgumentException("--" + name + " must be between 1 and " + maximum + ".");
            }
        }
    }
}
