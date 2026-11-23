package com.repocare.backend.sensor.medtronic.capture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.repocare.backend.sensor.medtronic.MedtronicOAuthService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MedtronicEmulatorCaptureTests {

    private static final Instant NOW = Instant.parse("2026-11-22T12:00:00Z");
    private static final String URL_A = "https://carelink-login.minimed.eu/authorize?client_id=x&state=state-a";
    private static final String URL_B = "https://carelink-login.minimed.eu/authorize?client_id=x&state=state-b";

    private FakeSource source;
    private MedtronicOAuthService oauth;
    private ScheduledExecutorService scheduler;
    private MedtronicEmulatorCapture capture;

    private MedtronicEmulatorCapture capture(boolean openInEmulator) {
        var properties = new MedtronicEmulatorCaptureProperties(true, null, null, null, openInEmulator, null, null);
        return new MedtronicEmulatorCapture(properties, oauth, source, scheduler, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @BeforeEach
    void setUp() {
        source = new FakeSource();
        oauth = mock(MedtronicOAuthService.class);
        scheduler = Executors.newScheduledThreadPool(2);
        capture = capture(false);
    }

    @AfterEach
    void tearDown() {
        capture.close();
    }

    private static String redirect(String state, String code) {
        return "com.medtronic.carepartner:/sso?code=" + code + "&state=" + state;
    }

    @Test
    void itsOwnRedirectCompletesTheSignInForThatUserOnce() {
        capture.begin("uid-a", URL_A, NOW.plusSeconds(600));
        assertThat(capture.isWatching("uid-a")).isTrue();

        source.emit(redirect("state-a", "code-1"));
        source.emit(redirect("state-a", "code-1")); // the same redirect seen twice (two CDP events)

        verify(oauth, timeout(2000).times(1)).completeAuthorization("uid-a", "state-a", "code-1");
        assertThat(capture.isWatching("uid-a")).isFalse();
        assertThat(source.openWatches()).isZero();
        assertThat(source.opened).isEmpty(); // the app opens the page itself by default
    }

    @Test
    void anotherFlowsRedirectIsIgnored() {
        capture.begin("uid-a", URL_A, NOW.plusSeconds(600));

        source.emit(redirect("state-b", "code-b"));
        source.emit("com.medtronic.carepartner:/sso?code=x"); // no state
        source.emit("https://carelink.minimed.eu/app");

        verify(oauth, after(300).never()).completeAuthorization(anyString(), anyString(), anyString());
        assertThat(capture.isWatching("uid-a")).isTrue();

        source.emit(redirect("state-a", "code-a"));
        verify(oauth, timeout(2000)).completeAuthorization("uid-a", "state-a", "code-a");
    }

    @Test
    void twoUsersEachGetOnlyTheirOwnRedirect() {
        capture.begin("uid-a", URL_A, NOW.plusSeconds(600));
        capture.begin("uid-b", URL_B, NOW.plusSeconds(600));

        source.emit(redirect("state-b", "code-b"));
        source.emit(redirect("state-a", "code-a"));

        verify(oauth, timeout(2000)).completeAuthorization("uid-b", "state-b", "code-b");
        verify(oauth, timeout(2000)).completeAuthorization("uid-a", "state-a", "code-a");
        verify(oauth, never()).completeAuthorization("uid-a", "state-b", "code-b");
        verify(oauth, never()).completeAuthorization("uid-b", "state-a", "code-a");
    }

    @Test
    void aNewConnectReplacesThePendingOne() {
        capture.begin("uid-a", URL_A, NOW.plusSeconds(600));
        capture.begin("uid-a", URL_B, NOW.plusSeconds(600)); // second Connect tap

        source.emit(redirect("state-a", "old"));
        verify(oauth, after(300).never()).completeAuthorization(anyString(), anyString(), anyString());

        source.emit(redirect("state-b", "new"));
        verify(oauth, timeout(2000)).completeAuthorization("uid-a", "state-b", "new");
        assertThat(source.openWatches()).isZero();
    }

    @Test
    void anErrorRedirectEndsTheFlowWithoutCompleting() {
        capture.begin("uid-a", URL_A, NOW.plusSeconds(600));

        source.emit("com.medtronic.carepartner:/sso?error=access_denied&state=state-a");
        source.emit(redirect("state-a", "late"));

        verify(oauth, after(300).never()).completeAuthorization(anyString(), anyString(), anyString());
        assertThat(capture.isWatching("uid-a")).isFalse();
    }

    @Test
    void theWatchEndsWhenTheStateExpires() {
        capture.begin("uid-a", URL_A, NOW.plusMillis(150));

        verify(oauth, after(500).never()).completeAuthorization(anyString(), anyString(), anyString());
        assertThat(capture.isWatching("uid-a")).isFalse();
        assertThat(source.openWatches()).isZero();
        source.emit(redirect("state-a", "too-late"));
        verify(oauth, after(200).never()).completeAuthorization(anyString(), anyString(), anyString());
    }

    @Test
    void nothingStartsWithoutAStateAnExpiryOrAnEmulator() {
        capture.begin("uid-a", "https://carelink-login.minimed.eu/authorize?client_id=x", NOW.plusSeconds(600));
        capture.begin("uid-a", URL_A, NOW.minusSeconds(1));
        capture.begin(null, URL_A, NOW.plusSeconds(600));
        assertThat(source.watches).isEmpty();

        source.prepareFails = true;
        assertThatCode(() -> capture.begin("uid-a", URL_A, NOW.plusSeconds(600))).doesNotThrowAnyException();
        assertThat(source.watches).isEmpty();
        assertThat(capture.isWatching("uid-a")).isFalse();
    }

    @Test
    void aRejectedCompletionIsContained() {
        doThrow(new com.repocare.backend.sensor.medtronic.MedtronicAuthorizationException("rejected", "INVALID_STATE"))
                .when(oauth).completeAuthorization("uid-a", "state-a", "code");
        capture.begin("uid-a", URL_A, NOW.plusSeconds(600));

        source.emit(redirect("state-a", "code"));

        verify(oauth, timeout(2000)).completeAuthorization("uid-a", "state-a", "code");
        assertThat(capture.isWatching("uid-a")).isFalse();
    }

    @Test
    void opensThePageInTheEmulatorOnlyWhenConfigured() {
        capture.close(); // also stops its scheduler
        scheduler = Executors.newScheduledThreadPool(2);
        capture = capture(true);
        capture.begin("uid-a", URL_A, NOW.plusSeconds(600));
        assertThat(source.opened).containsExactly(URL_A);

        source.openFails = true;
        capture.begin("uid-b", URL_B, NOW.plusSeconds(600));
        assertThat(capture.isWatching("uid-b")).isFalse(); // could not open: nothing left waiting
    }

    @Test
    void shutdownStopsEveryWatch() {
        capture.begin("uid-a", URL_A, NOW.plusSeconds(600));
        capture.begin("uid-b", URL_B, NOW.plusSeconds(600));

        capture.close();

        assertThat(source.openWatches()).isZero();
        assertThat(capture.isWatching("uid-a")).isFalse();
    }

    static final class FakeSource implements CdpRedirectSource {

        final List<Consumer<String>> watches = new CopyOnWriteArrayList<>();
        final List<Consumer<String>> closed = new CopyOnWriteArrayList<>();
        final List<String> opened = new ArrayList<>();
        volatile boolean prepareFails;
        volatile boolean openFails;

        @Override
        public void prepare() throws CaptureUnavailableException {
            if (prepareFails) {
                throw new CaptureUnavailableException("no emulator");
            }
        }

        @Override
        public void open(String url) throws CaptureUnavailableException {
            if (openFails) {
                throw new CaptureUnavailableException("adb failed");
            }
            opened.add(url);
        }

        @Override
        public Watch watch(Consumer<String> onRedirect) {
            watches.add(onRedirect);
            return () -> closed.add(onRedirect);
        }

        // Delivered to every live watch, as one Chrome is shared by every flow.
        void emit(String url) {
            for (Consumer<String> watch : watches) {
                if (!closed.contains(watch)) {
                    watch.accept(url);
                }
            }
        }

        long openWatches() {
            return watches.stream().filter(w -> !closed.contains(w)).count();
        }
    }
}
