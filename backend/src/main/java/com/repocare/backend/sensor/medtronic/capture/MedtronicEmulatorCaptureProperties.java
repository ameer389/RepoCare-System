package com.repocare.backend.sensor.medtronic.capture;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * LOCAL DEMO ONLY: capture of the CareLink sign-in redirect from Chrome inside an Android Emulator running on the same
 * machine as this backend. Off by default; never enable it on a shared or cloud deployment.
 *
 * @param enabled          turns the capture on (also requires {@code repocare.medtronic.enabled})
 * @param adbPath          adb executable
 * @param adbSerial        emulator serial (e.g. {@code emulator-5554}); empty = the only attached device
 * @param cdpPort          loopback port forwarded to Chrome's DevTools socket
 * @param openInEmulator   also open the sign-in page in the emulator's Chrome; off when the RepoCare app running in
 *                         the emulator opens it itself (the normal flow)
 * @param chromePackage    Chrome's Android package, used only when {@code openInEmulator} is on
 * @param scanInterval     how often new Chrome tabs are looked for
 */
@ConfigurationProperties(prefix = "repocare.medtronic.emulator-capture")
public record MedtronicEmulatorCaptureProperties(
        boolean enabled,
        String adbPath,
        String adbSerial,
        Integer cdpPort,
        boolean openInEmulator,
        String chromePackage,
        Duration scanInterval
) {

    public MedtronicEmulatorCaptureProperties {
        adbPath = adbPath == null || adbPath.isBlank() ? "adb" : adbPath.trim();
        adbSerial = adbSerial == null ? "" : adbSerial.trim();
        cdpPort = cdpPort == null ? 9222 : cdpPort;
        chromePackage = chromePackage == null || chromePackage.isBlank() ? "com.android.chrome" : chromePackage.trim();
        scanInterval = scanInterval == null || scanInterval.isNegative() || scanInterval.isZero()
                ? Duration.ofSeconds(2) : scanInterval;
    }

    void validate() {
        if (cdpPort < 1024 || cdpPort > 65535) {
            throw new IllegalStateException("REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_CDP_PORT must be 1024-65535");
        }
        if (!adbSerial.matches("[A-Za-z0-9._:-]*")) {
            throw new IllegalStateException("REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_ADB_SERIAL is malformed");
        }
        if (!chromePackage.matches("[A-Za-z0-9._]+")) {
            throw new IllegalStateException("REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_CHROME_PACKAGE is malformed");
        }
    }
}
