package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class MedtronicPropertiesTests {

    private static MedtronicProperties props(String url, String token, String keys, String keyId) {
        return new MedtronicProperties(true, url, token, keys, keyId, null, null, null, null, null, false);
    }

    @Test
    void defaultsAreSafe() {
        MedtronicProperties p = props(null, null, null, null);
        assertThat(p.bridgeUrl()).isEqualTo("http://127.0.0.1:4100");
        assertThat(p.region()).isEqualTo("EU");
        assertThat(p.stateTtl()).isEqualTo(Duration.ofMinutes(10));
        assertThat(p.bridgeReadTimeout()).isGreaterThan(Duration.ofSeconds(90));
        assertThat(p.manualCompletionEnabled()).isFalse();
    }

    @Test
    void missingSettingsAreNamedWithoutValues() {
        assertThatThrownBy(() -> props(null, "short-secret-value", null, null).validateForUse())
                .hasMessageContaining("REPOCARE_MEDTRONIC_BRIDGE_TOKEN must be at least")
                .hasMessageContaining("REPOCARE_MEDTRONIC_TOKEN_KEYS is missing")
                .hasMessageContaining("REPOCARE_MEDTRONIC_TOKEN_ACTIVE_KEY_ID is missing")
                .hasMessageNotContaining("short-secret-value");
    }

    @Test
    void plainHttpIsOnlyAllowedToLoopback() {
        assertThat(MedtronicProperties.bridgeUrlProblem("http://127.0.0.1:4100")).isNull();
        assertThat(MedtronicProperties.bridgeUrlProblem("http://localhost:4100")).isNull();
        assertThat(MedtronicProperties.bridgeUrlProblem("https://bridge.internal.example")).isNull();
        assertThat(MedtronicProperties.bridgeUrlProblem("http://10.0.0.5:4100")).contains("https");
        assertThat(MedtronicProperties.bridgeUrlProblem("http://bridge.example.com")).contains("https");
        assertThat(MedtronicProperties.bridgeUrlProblem("https://user:pw@bridge.example")).contains("credentials");
        assertThat(MedtronicProperties.bridgeUrlProblem("ftp://127.0.0.1")).contains("http(s)");
    }

    @Test
    void aCompleteConfigurationValidates() {
        assertThatCode(() -> MedtronicTestSupport.properties().validateForUse()).doesNotThrowAnyException();
    }

    @Test
    void springBootCanBindThePropertiesDespiteTheConvenienceConstructor() {
        // Regression: a second constructor without @ConstructorBinding made the whole application fail to start.
        var source = new org.springframework.boot.context.properties.source.MapConfigurationPropertySource(
                java.util.Map.of("repocare.medtronic.enabled", "true",
                        "repocare.medtronic.manual-sync-min-interval", "90s",
                        "repocare.medtronic.bridge-read-timeout", "120s"));

        MedtronicProperties bound = new org.springframework.boot.context.properties.bind.Binder(source)
                .bind("repocare.medtronic", MedtronicProperties.class).get();

        assertThat(bound.enabled()).isTrue();
        assertThat(bound.manualSyncMinInterval()).isEqualTo(Duration.ofSeconds(90));
        assertThat(bound.bridgeReadTimeout()).isEqualTo(Duration.ofSeconds(120));
        assertThat(bound.region()).isEqualTo("EU");
    }

    @Test
    void theSchedulerIsOffByDefaultWithSafeDefaults() {
        MedtronicProperties.Scheduler scheduler = props(null, null, null, null).scheduler();
        assertThat(scheduler.enabled()).isFalse();
        assertThat(scheduler.syncInterval()).isEqualTo(Duration.ofMinutes(5));
        assertThat(scheduler.tickInterval()).isEqualTo(Duration.ofSeconds(60));
        assertThat(scheduler.batchSize()).isEqualTo(25);
        assertThat(scheduler.concurrency()).isEqualTo(4);
        assertThat(scheduler.leaseDuration()).isEqualTo(Duration.ofMinutes(3));
        assertThat(scheduler.maxBackoff()).isEqualTo(Duration.ofMinutes(60));
    }

    @Test
    void anEnabledSchedulerWithALeaseShorterThanOneBridgeCallIsRefused() {
        MedtronicProperties tooShort = new MedtronicProperties(true, "http://127.0.0.1:4100",
                MedtronicTestSupport.BRIDGE_TOKEN, MedtronicTestSupport.KEY_ONE, "m1", "EU", "sa", null, null,
                Duration.ofSeconds(100), false, null, new MedtronicProperties.Scheduler(true, null, null, null, null,
                Duration.ofSeconds(90), null, null));

        assertThatThrownBy(tooShort::validateForUse)
                .hasMessageContaining("REPOCARE_MEDTRONIC_SCHEDULER_LEASE_DURATION");
    }

    @Test
    void anEnabledSchedulerRejectsUnsafeIntervalsAndSizes() {
        MedtronicProperties unsafe = new MedtronicProperties(true, "http://127.0.0.1:4100",
                MedtronicTestSupport.BRIDGE_TOKEN, MedtronicTestSupport.KEY_ONE, "m1", "EU", "sa", null, null, null,
                false, null, new MedtronicProperties.Scheduler(true, null, Duration.ofSeconds(30), 9_999, 99, null,
                Duration.ofSeconds(10), null));

        assertThatThrownBy(unsafe::validateForUse)
                .hasMessageContaining("SYNC_INTERVAL")
                .hasMessageContaining("BATCH_SIZE")
                .hasMessageContaining("CONCURRENCY")
                .hasMessageContaining("MAX_BACKOFF");
    }

    @Test
    void theSchedulerBlockBindsFromConfiguration() {
        var source = new org.springframework.boot.context.properties.source.MapConfigurationPropertySource(
                java.util.Map.of("repocare.medtronic.scheduler.enabled", "true",
                        "repocare.medtronic.scheduler.sync-interval", "7m",
                        "repocare.medtronic.scheduler.batch-size", "10"));

        MedtronicProperties bound = new org.springframework.boot.context.properties.bind.Binder(source)
                .bind("repocare.medtronic", MedtronicProperties.class).get();

        assertThat(bound.scheduler().enabled()).isTrue();
        assertThat(bound.scheduler().syncInterval()).isEqualTo(Duration.ofMinutes(7));
        assertThat(bound.scheduler().batchSize()).isEqualTo(10);
        assertThat(bound.scheduler().leaseDuration()).isEqualTo(Duration.ofMinutes(3));
    }

    @Test
    void theManualSyncIntervalDefaultsToSixtySeconds() {
        assertThat(props(null, null, null, null).manualSyncMinInterval()).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void toStringRedactsSecrets() {
        assertThat(MedtronicTestSupport.properties().toString())
                .doesNotContain(MedtronicTestSupport.BRIDGE_TOKEN, "QEFCQ0RF");
    }
}
