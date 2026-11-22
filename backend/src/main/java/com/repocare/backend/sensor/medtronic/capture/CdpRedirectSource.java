package com.repocare.backend.sensor.medtronic.capture;

import java.util.function.Consumer;

/**
 * Observes navigations in the emulator's Chrome and reports every URL that targets the CareLink redirect scheme. An
 * interface so the capture's state handling is testable without an emulator.
 */
public interface CdpRedirectSource {

    /** Makes the DevTools socket reachable on loopback (adb forward). */
    void prepare() throws CaptureUnavailableException;

    /** Opens {@code url} in the emulator's Chrome. Used only when configured. */
    void open(String url) throws CaptureUnavailableException;

    /** Starts observing; {@code onRedirect} may be called from any thread. Close the handle to stop. */
    Watch watch(Consumer<String> onRedirect);

    interface Watch extends AutoCloseable {
        @Override
        void close();
    }

    class CaptureUnavailableException extends Exception {
        public CaptureUnavailableException(String message) {
            super(message);
        }
    }
}
