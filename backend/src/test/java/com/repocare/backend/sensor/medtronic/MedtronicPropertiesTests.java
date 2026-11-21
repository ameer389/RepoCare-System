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
    void theManualSyncIntervalDefaultsToSixtySeconds() {
        assertThat(props(null, null, null, null).manualSyncMinInterval()).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void toStringRedactsSecrets() {
        assertThat(MedtronicTestSupport.properties().toString())
                .doesNotContain(MedtronicTestSupport.BRIDGE_TOKEN, "QEFCQ0RF");
    }
}
