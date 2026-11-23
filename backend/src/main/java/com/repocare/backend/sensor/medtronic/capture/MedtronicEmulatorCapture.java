package com.repocare.backend.sensor.medtronic.capture;

import com.repocare.backend.sensor.medtronic.MedtronicAuthorizationException;
import com.repocare.backend.sensor.medtronic.MedtronicOAuthService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * LOCAL DEMO ONLY. Completes a Medtronic sign-in by capturing CareLink's redirect from Chrome in an Android Emulator on
 * this machine (see {@link AdbCdpRedirectSource}).
 *
 * <p>Started when {@code POST /connect} succeeds, for that user and that state only. A captured redirect is accepted
 * only when its {@code state} equals this flow's state; completion then goes through
 * {@link MedtronicOAuthService#completeAuthorization}, which again checks that the state belongs to this uid, is
 * unexpired and unused, and exchanges the code with the PKCE verifier only the backend holds. The code never crosses
 * an HTTP request and is never logged, stored or returned.
 *
 * <p>One flow per user: a new {@code /connect} replaces the previous watch. A flow ends when it completes, when its
 * state expires, or on shutdown.
 */
public class MedtronicEmulatorCapture implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedtronicEmulatorCapture.class);

    private final MedtronicEmulatorCaptureProperties properties;
    private final MedtronicOAuthService oauthService;
    private final CdpRedirectSource source;
    private final ScheduledExecutorService scheduler;
    private final Clock clock;
    private final Map<String, Flow> active = new ConcurrentHashMap<>();

    MedtronicEmulatorCapture(MedtronicEmulatorCaptureProperties properties, MedtronicOAuthService oauthService,
            CdpRedirectSource source, ScheduledExecutorService scheduler, Clock clock) {
        this.properties = properties;
        this.oauthService = oauthService;
        this.source = source;
        this.scheduler = scheduler;
        this.clock = clock;
    }

    /** Starts watching for {@code uid}'s sign-in redirect until {@code expiresAt}. Never throws. */
    public void begin(String uid, String authorizationUrl, Instant expiresAt) {
        Optional<String> state = CareLinkRedirect.stateOf(authorizationUrl);
        if (uid == null || state.isEmpty()) {
            LOGGER.warn("Medtronic emulator capture not started: the sign-in URL has no state");
            return;
        }
        Duration remaining = Duration.between(clock.instant(), expiresAt);
        if (remaining.isNegative() || remaining.isZero()) {
            return;
        }
        cancel(uid);
        try {
            source.prepare();
        } catch (CdpRedirectSource.CaptureUnavailableException exception) {
            LOGGER.warn("Medtronic emulator capture unavailable: {}", exception.getMessage());
            return;
        }
        Flow flow = new Flow(uid, state.get());
        active.put(uid, flow);
        flow.watch = source.watch(flow::onRedirect);
        flow.timeout = scheduler.schedule(() -> flow.end("expired"), remaining.toMillis(), TimeUnit.MILLISECONDS);
        LOGGER.info("Medtronic emulator capture waiting for sign-in");
        if (properties.openInEmulator()) {
            try {
                source.open(authorizationUrl);
            } catch (CdpRedirectSource.CaptureUnavailableException exception) {
                LOGGER.warn("Medtronic sign-in page could not be opened in the emulator: {}", exception.getMessage());
                flow.end("open failed");
            }
        }
    }

    /** Stops the user's pending watch, if any. */
    public void cancel(String uid) {
        Flow previous = active.get(uid);
        if (previous != null) {
            previous.end("replaced");
        }
    }

    boolean isWatching(String uid) {
        return active.containsKey(uid);
    }

    @Override
    public void close() {
        active.values().forEach(flow -> flow.end("shutdown"));
        scheduler.shutdownNow();
    }

    private final class Flow {

        private final String uid;
        private final byte[] state;
        private final AtomicBoolean done = new AtomicBoolean();
        private volatile CdpRedirectSource.Watch watch;
        private volatile ScheduledFuture<?> timeout;

        Flow(String uid, String state) {
            this.uid = uid;
            this.state = state.getBytes(StandardCharsets.UTF_8);
        }

        void onRedirect(String url) {
            Optional<CareLinkRedirect> redirect = CareLinkRedirect.parse(url);
            // Another flow's redirect (or noise) is ignored: keep waiting for ours.
            if (redirect.isEmpty() || !MessageDigest.isEqual(state,
                    redirect.get().state().getBytes(StandardCharsets.UTF_8))) {
                return;
            }
            if (!end(null)) {
                return; // already completed, expired or replaced
            }
            if (redirect.get().error()) {
                LOGGER.info("Medtronic sign-in ended without an authorization code");
                return;
            }
            // Leave the DevTools listener thread before calling the bridge.
            scheduler.execute(() -> complete(redirect.get()));
        }

        private void complete(CareLinkRedirect redirect) {
            try {
                oauthService.completeAuthorization(uid, redirect.state(), redirect.code());
                LOGGER.info("Medtronic emulator sign-in completed");
            } catch (MedtronicAuthorizationException exception) {
                LOGGER.info("Medtronic emulator sign-in rejected: {}", exception.reason());
            } catch (RuntimeException exception) {
                LOGGER.warn("Medtronic emulator sign-in failed: {}", exception.getClass().getSimpleName());
            }
        }

        /** Ends this flow once; false if it had already ended. */
        boolean end(String why) {
            if (!done.compareAndSet(false, true)) {
                return false;
            }
            active.remove(uid, this);
            CdpRedirectSource.Watch current = watch;
            if (current != null) {
                current.close();
            }
            ScheduledFuture<?> pending = timeout;
            if (pending != null) {
                pending.cancel(false);
            }
            if (why != null) {
                LOGGER.info("Medtronic emulator capture stopped: {}", why);
            }
            return true;
        }
    }
}
