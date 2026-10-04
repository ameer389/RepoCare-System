package com.repocare.backend.ai.knowledge.mayo.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MayoBlueGreenMigrationCommandTests {
    private static final String HASH = "aa8138e1e9067905924f1b0f1048bb6bb56b728a7a3eac8f3dbcb7225b25db54";
    @TempDir Path temporary;

    @Test
    void defaultsToDryRunAndRequiresAnExplicitManifestPin() throws Exception {
        Path old = Files.createFile(temporary.resolve("old.json"));
        Path corrected = Files.createFile(temporary.resolve("corrected.json"));
        String[] args = args(old, corrected, false);
        var parsed = MayoBlueGreenMigrationCommand.Arguments.parse(args, Map.of());
        assertThat(parsed.execute()).isFalse();
        assertThat(parsed.acknowledgement()).isNull();
        assertThat(parsed.expectedManifestHash()).isEqualTo(HASH);
        assertThat(parsed.firestoreTimeoutSeconds()).isEqualTo(30);

        assertThatThrownBy(() -> MayoBlueGreenMigrationCommand.Arguments.parse(
                new String[] {"--old-manifest=" + old, "--corrected-manifest=" + corrected,
                        "--output=target/mayo-test"}, Map.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Missing --expected-manifest-hash.");
    }

    @Test
    void executeRequiresAcknowledgementOwnerAndRejectsEmulator() throws Exception {
        Path old = Files.createFile(temporary.resolve("old.json"));
        Path corrected = Files.createFile(temporary.resolve("corrected.json"));
        String[] args = args(old, corrected, true);
        assertThatThrownBy(() -> MayoBlueGreenMigrationCommand.Arguments.parse(args, Map.of()))
                .isInstanceOf(MayoBlueGreenMigration.MigrationFailure.class).hasMessage("OWNER_TOKEN_REQUIRED");

        Map<String, String> environment = new HashMap<>();
        environment.put("MAYO_MIGRATION_OWNER_TOKEN", "durable-secret-token");
        environment.put("MAYO_MIGRATION_ENABLED", MayoBlueGreenMigration.EXECUTE_ACK);
        environment.put("FIRESTORE_EMULATOR_HOST", "localhost:8080");
        var parsed = MayoBlueGreenMigrationCommand.Arguments.parse(args, environment);
        assertThat(parsed.execute()).isTrue();
        assertThat(parsed.emulatorConfigured()).isTrue();
        assertThatThrownBy(() -> new MayoBlueGreenMigration.Config(MayoBlueGreenMigration.PROJECT,
                MayoBlueGreenMigration.DATABASE, MayoBlueGreenMigration.SOURCE_COLLECTION,
                MayoBlueGreenMigration.TARGET_COLLECTION, HASH, 42_664, MayoBlueGreenMigration.MODEL,
                MayoBlueGreenMigration.DIMENSIONS, 200, parsed.emulatorConfigured(), true,
                parsed.acknowledgement(), parsed.ownerToken()).validateStaticGuards())
                .hasMessage("EMULATOR_BLOCKED");
    }

    @Test
    void rejectsUnknownHashAndOutputOutsideTarget() throws Exception {
        Path old = Files.createFile(temporary.resolve("old.json"));
        Path corrected = Files.createFile(temporary.resolve("corrected.json"));
        String[] wrongHash = args(old, corrected, false).clone();
        wrongHash[3] = "--expected-manifest-hash=wrong";
        assertThatThrownBy(() -> MayoBlueGreenMigrationCommand.Arguments.parse(wrongHash, Map.of()))
                .hasMessage("UNAPPROVED_MANIFEST_HASH");
        String[] outside = args(old, corrected, false).clone();
        outside[2] = "--output=" + temporary.resolve("outside");
        assertThatThrownBy(() -> MayoBlueGreenMigrationCommand.Arguments.parse(outside, Map.of()))
                .isInstanceOf(IllegalArgumentException.class);

        String[] invalidTimeout = java.util.Arrays.copyOf(args(old, corrected, false), 5);
        invalidTimeout[4] = "--firestore-timeout-seconds=0";
        assertThatThrownBy(() -> MayoBlueGreenMigrationCommand.Arguments.parse(invalidTimeout, Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("--firestore-timeout-seconds must be between 1 and 300.");
    }

    @Test
    void readyExecutionWritesReportAndReportsSuccess() throws Exception {
        Path reportPath = temporary.resolve("ready-report.json");
        List<String> output = new ArrayList<>();
        MayoBlueGreenMigrationCommand.finishExecutionReport(reportPath, report("EXECUTE"),
                state(MayoBlueGreenMigration.State.READY, null), output::add);

        assertThat(Files.readString(reportPath)).contains("\"state\" : \"READY\"");
        assertThat(output).singleElement().asString().contains("EXECUTE completed");
    }

    @Test
    void failedExecutionWritesCategoryExitsUnsuccessfullyAndClosesResources() throws Exception {
        Path reportPath = temporary.resolve("failed-report.json");
        List<String> output = new ArrayList<>();
        CloseProbe resource = new CloseProbe();

        assertThatThrownBy(() -> {
            try (resource) {
                MayoBlueGreenMigrationCommand.finishExecutionReport(reportPath, report("EXECUTE"),
                        state(MayoBlueGreenMigration.State.FAILED, "PROVIDER_INVALID_REQUEST"), output::add);
            }
        }).isInstanceOf(MayoBlueGreenMigration.MigrationFailure.class)
                .hasMessage("PROVIDER_INVALID_REQUEST");

        assertThat(resource.closed).isTrue();
        assertThat(output).isEmpty();
        assertThat(Files.readString(reportPath)).contains("\"state\" : \"FAILED\"")
                .contains("\"failureCategory\" : \"PROVIDER_INVALID_REQUEST\"");
    }

    @Test
    void dryRunStillWritesPlanAndReportsSuccess() throws Exception {
        Path reportPath = temporary.resolve("dry-run-report.json");
        List<String> output = new ArrayList<>();
        MayoBlueGreenMigrationCommand.finishDryRunReport(reportPath, report("DRY_RUN"),
                new MayoBlueGreenMigration.Plan(1, 2, 3, 4, 5, 6), output::add);

        assertThat(Files.readString(reportPath)).contains("\"plan\"").contains("\"copy\" : 1");
        assertThat(output).singleElement().asString().contains("DRY_RUN completed");
    }

    private static Map<String, Object> report(String mode) {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("mode", mode);
        return report;
    }

    private static MayoBlueGreenMigration.BuildState state(MayoBlueGreenMigration.State state, String failure) {
        MayoBlueGreenMigration.BuildIdentity identity = new MayoBlueGreenMigration.BuildIdentity(HASH,
                MayoBlueGreenMigration.SOURCE_COLLECTION, MayoBlueGreenMigration.TARGET_COLLECTION, 1,
                MayoBlueGreenMigration.MODEL, MayoBlueGreenMigration.DIMENSIONS,
                MayoBlueGreenMigration.PARSER_REVISION, MayoBlueGreenMigration.CORPUS_REVISION);
        Instant now = Instant.parse("2026-09-29T00:00:00Z");
        return new MayoBlueGreenMigration.BuildState(identity, "owner", state,
                new MayoBlueGreenMigration.Counters(1, state == MayoBlueGreenMigration.State.READY ? 1 : 0,
                        0, 0, 0, state == MayoBlueGreenMigration.State.FAILED ? 1 : 0,
                        state == MayoBlueGreenMigration.State.READY ? 1 : 0), now, now,
                state == MayoBlueGreenMigration.State.READY ? now : null, failure);
    }

    private static final class CloseProbe implements AutoCloseable {
        boolean closed;
        @Override public void close() { closed = true; }
    }

    private static String[] args(Path old, Path corrected, boolean execute) {
        java.util.List<String> values = new java.util.ArrayList<>(java.util.List.of(
                "--old-manifest=" + old, "--corrected-manifest=" + corrected,
                "--output=target/mayo-blue-green-test", "--expected-manifest-hash=" + HASH));
        if (execute) values.add("--execute-blue-green-migration");
        return values.toArray(String[]::new);
    }
}
