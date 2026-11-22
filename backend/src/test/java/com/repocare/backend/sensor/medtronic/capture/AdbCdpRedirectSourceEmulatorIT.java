package com.repocare.backend.sensor.medtronic.capture;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * REAL emulator check of {@link AdbCdpRedirectSource} (no CareLink contact): a local page 302-redirects to a
 * SYNTHETIC CareLink redirect, opened in the emulator's own Chrome; the source must capture it over adb + CDP.
 * Same check as the standalone {@code verify-capture.mjs}. This proves the capture mechanism only, not CareLink
 * sign-in.
 *
 * <p>Opt-in: needs a running emulator. Run with
 * {@code -Dmedtronic.emulator.it=true -Dmedtronic.emulator.adb=<path to adb>}.
 */
@EnabledIfSystemProperty(named = "medtronic.emulator.it", matches = "true")
class AdbCdpRedirectSourceEmulatorIT {

    private static final String SYNTHETIC = "com.medtronic.carepartner:/sso?code=SYNTHETIC-OK-123&state=synthetic-state";

    @Test
    void capturesARedirectAfterTheSignInPageWasOpenForAWhile() throws Exception {
        assertThat(captureVia("/start")).isEqualTo(SYNTHETIC);
    }

    /**
     * The fast case: the tab redirects the moment it opens, as it could if CareLink signs the user in silently from an
     * existing Chrome session. Discovering tabs by polling alone misses this.
     */
    @Test
    void capturesARedirectThatHappensAsSoonAsTheTabOpens() throws Exception {
        assertThat(captureVia("/redirect")).isEqualTo(SYNTHETIC);
    }

    /** The app opens CareLink in a Chrome Custom Tab: the capture must work there too, including the fast case. */
    @Test
    void capturesRedirectsInsideAChromeCustomTab() throws Exception {
        assertThat(captureVia("/start", true)).isEqualTo(SYNTHETIC);
        assertThat(captureVia("/redirect", true)).isEqualTo(SYNTHETIC);
    }

    private String captureVia(String path) throws Exception {
        return captureVia(path, false);
    }

    private String captureVia(String path, boolean customTab) throws Exception {
        String adb = System.getProperty("medtronic.emulator.adb", "adb");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // Like a real sign-in page, /start stays open for a while (here 5 s) before the redirect happens.
        server.createContext("/start", exchange -> {
            byte[] page = ("<html><body>signing in<script>"
                    + "setTimeout(function(){location.href='/redirect'},5000)</script></body></html>")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        // 302 straight to the custom scheme.
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", SYNTHETIC);
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.start();
        ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
        var properties = new MedtronicEmulatorCaptureProperties(true, adb, null, 9222, false, null, null);
        var source = new AdbCdpRedirectSource(properties, new ObjectMapper(), scheduler);
        CompletableFuture<String> captured = new CompletableFuture<>();
        try {
            source.prepare();
            try (CdpRedirectSource.Watch ignored = source.watch(captured::complete)) {
                Thread.sleep(3000); // the watch is live before the app opens the page, as in the real flow
                // 10.0.2.2 is the host machine's loopback as seen from the emulator.
                // The session extra is what makes Chrome open the page as a Custom Tab.
                adb(adb, "shell", "am start -a android.intent.action.VIEW -d 'http://10.0.2.2:"
                        + server.getAddress().getPort() + path + "'"
                        + (customTab ? " --es android.support.customtabs.extra.SESSION it" : "")
                        + " com.android.chrome");
                String url = captured.get(30, TimeUnit.SECONDS);
                assertThat(CareLinkRedirect.parse(url).orElseThrow().state()).isEqualTo("synthetic-state");
                return url;
            }
        } finally {
            scheduler.shutdownNow();
            server.stop(0);
        }
    }

    private static void adb(String adb, String... args) throws Exception {
        String[] command = new String[args.length + 1];
        command[0] = adb;
        System.arraycopy(args, 0, command, 1, args.length);
        Process process = new ProcessBuilder(command).inheritIO().start();
        assertThat(process.waitFor(20, TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).isZero();
    }
}
