package com.repocare.backend.sensor.medtronic.capture;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.sensor.medtronic.MedtronicOAuthService;
import java.time.Clock;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Exists only when BOTH {@code repocare.medtronic.enabled} and {@code repocare.medtronic.emulator-capture.enabled} are
 * {@code true}. Both default to {@code false}. Local demo only.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "repocare.medtronic", name = {"enabled", "emulator-capture.enabled"},
        havingValue = "true")
class MedtronicEmulatorCaptureConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedtronicEmulatorCaptureConfiguration.class);

    @Bean(destroyMethod = "close")
    MedtronicEmulatorCapture medtronicEmulatorCapture(MedtronicEmulatorCaptureProperties properties,
            MedtronicOAuthService oauthService, ObjectMapper objectMapper,
            ObjectProvider<CdpRedirectSource> sourceOverride) {
        properties.validate();
        ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "medtronic-emulator-capture");
            thread.setDaemon(true);
            return thread;
        });
        LOGGER.warn("Medtronic emulator capture is ON. LOCAL DEMO ONLY: it drives Chrome in an Android Emulator on "
                + "this machine over adb. Never enable it on a shared or cloud deployment.");
        // A test can supply its own source; otherwise the real adb/CDP one.
        CdpRedirectSource source = sourceOverride.getIfAvailable(
                () -> new AdbCdpRedirectSource(properties, objectMapper, scheduler));
        return new MedtronicEmulatorCapture(properties, oauthService, source, scheduler, Clock.systemUTC());
    }
}
