package com.repocare.backend.sensor.medtronic.capture;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The real source: {@code adb forward} to Chrome's DevTools socket in the emulator (loopback only), then raw Chrome
 * DevTools Protocol over WebSocket. Same mechanism as the standalone proof: Chrome aborts the main-frame load on the
 * redirect to the custom scheme, so the redirect is read from {@code Network.responseReceivedExtraInfo} (its raw
 * {@code location} header), with {@code requestWillBeSent} and {@code responseReceived} as fallbacks.
 *
 * <p>Two ways of seeing tabs, used together:
 * <ul>
 *   <li><b>Browser session</b> ({@code /devtools/browser}): {@code Target.setAutoAttach} with
 *       {@code waitForDebuggerOnStart} makes Chrome pause every NEW tab until {@code Network.enable} has been sent for
 *       it, then it is resumed. A tab that redirects the moment it opens (e.g. a silent CareLink sign-in from an
 *       existing Chrome session) is therefore not missed.</li>
 *   <li><b>Polling</b> {@code /json} every few seconds: attaches to tabs that already existed.</li>
 * </ul>
 * A redirect seen twice is harmless: the capture accepts only the first one.
 *
 * <p>Reads navigation URLs and response headers only — never request bodies, never form fields, never cookies. Never
 * logs a URL (it carries the code and state).
 */
final class AdbCdpRedirectSource implements CdpRedirectSource {

    private static final Logger LOGGER = LoggerFactory.getLogger(AdbCdpRedirectSource.class);
    private static final Duration ADB_TIMEOUT = Duration.ofSeconds(15);
    private static final Pattern PAGE_PATH = Pattern.compile("/devtools/page/[A-Za-z0-9_-]{1,128}");
    private static final Pattern BROWSER_PATH = Pattern.compile("/devtools/browser(/[A-Za-z0-9_-]{1,128})?");
    // Only Medtronic sign-in pages are opened; quotes or whitespace would escape the device shell argument.
    private static final Pattern OPENABLE =
            Pattern.compile("https://[A-Za-z0-9.-]+\\.minimed\\.(eu|com)/[\\x21-\\x26\\x28-\\x7E]*");

    private final MedtronicEmulatorCaptureProperties properties;
    private final ObjectMapper mapper;
    private final ScheduledExecutorService scheduler;
    private final HttpClient http;

    AdbCdpRedirectSource(MedtronicEmulatorCaptureProperties properties, ObjectMapper mapper,
            ScheduledExecutorService scheduler) {
        this.properties = properties;
        this.mapper = mapper;
        this.scheduler = scheduler;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    @Override
    public void prepare() throws CaptureUnavailableException {
        adb("forward", "tcp:" + properties.cdpPort(), "localabstract:chrome_devtools_remote");
    }

    @Override
    public void open(String url) throws CaptureUnavailableException {
        if (!isOpenable(url)) {
            throw new CaptureUnavailableException("refusing to open a non-Medtronic URL");
        }
        adb("shell", "am start -a android.intent.action.VIEW -d '" + url + "' " + properties.chromePackage());
    }

    private void adb(String... args) throws CaptureUnavailableException {
        List<String> command = new ArrayList<>();
        command.add(properties.adbPath());
        if (!properties.adbSerial().isEmpty()) {
            command.add("-s");
            command.add(properties.adbSerial());
        }
        command.addAll(List.of(args));
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (!process.waitFor(ADB_TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new CaptureUnavailableException("adb " + args[0] + " timed out");
            }
            if (process.exitValue() != 0) {
                throw new CaptureUnavailableException("adb " + args[0] + " failed (exit " + process.exitValue() + ")");
            }
        } catch (IOException exception) {
            throw new CaptureUnavailableException("adb could not be started");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new CaptureUnavailableException("interrupted");
        }
    }

    @Override
    public Watch watch(Consumer<String> onRedirect) {
        Map<String, CompletableFuture<WebSocket>> sockets = new ConcurrentHashMap<>();
        AtomicBoolean stopped = new AtomicBoolean();
        AtomicReference<CompletableFuture<WebSocket>> browser = new AtomicReference<>();
        ScheduledFuture<?> scan = scheduler.scheduleWithFixedDelay(() -> {
            ensureBrowserSession(browser, stopped, onRedirect);
            scan(sockets, stopped, onRedirect);
        }, 0, properties.scanInterval().toMillis(), TimeUnit.MILLISECONDS);
        return () -> {
            stopped.set(true);
            scan.cancel(false);
            sockets.values().forEach(future -> future.thenAccept(WebSocket::abort));
            sockets.clear();
            CompletableFuture<WebSocket> session = browser.getAndSet(null);
            if (session != null) {
                session.thenAccept(WebSocket::abort);
            }
        };
    }

    private void scan(Map<String, CompletableFuture<WebSocket>> sockets, AtomicBoolean stopped,
            Consumer<String> onRedirect) {
        if (stopped.get()) {
            return;
        }
        JsonNode targets;
        try {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(base("http", "/json"))
                    .timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString());
            targets = response.statusCode() == 200 ? mapper.readTree(response.body()) : null;
        } catch (IOException exception) {
            return; // Chrome not running or not forwarded yet; the next scan retries.
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return;
        }
        if (targets == null || !targets.isArray()) {
            return;
        }
        for (JsonNode target : targets) {
            String path = pagePath(target);
            if (path != null && !stopped.get() && !sockets.containsKey(path)) {
                attach(path, sockets, stopped, onRedirect);
            }
        }
    }

    private URI base(String scheme, String path) {
        return URI.create(scheme + "://127.0.0.1:" + properties.cdpPort() + path);
    }

    private void attach(String path, Map<String, CompletableFuture<WebSocket>> sockets, AtomicBoolean stopped,
            Consumer<String> onRedirect) {
        CompletableFuture<WebSocket> pending = new CompletableFuture<>();
        // One connection per page, even when two scans overlap.
        if (sockets.putIfAbsent(path, pending) != null) {
            return;
        }
        http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(3))
                .buildAsync(base("ws", path), new Listener(path, sockets, stopped, onRedirect))
                .whenComplete((ws, failure) -> {
                    if (failure != null || stopped.get()) {
                        sockets.remove(path, pending);
                        if (ws != null) {
                            ws.abort();
                        }
                        pending.cancel(false);
                        return;
                    }
                    // One send at a time: java.net.http.WebSocket rejects overlapping sends.
                    ws.sendText("{\"id\":1,\"method\":\"Network.enable\",\"params\":{}}", true)
                            .thenCompose(w -> w.sendText("{\"id\":2,\"method\":\"Page.enable\",\"params\":{}}",
                                    true))
                            .whenComplete((w, sendFailure) -> pending.complete(ws));
                });
    }

    // ---- browser session: pause new tabs until the network is observed ---------------------------------------

    private void ensureBrowserSession(AtomicReference<CompletableFuture<WebSocket>> browser, AtomicBoolean stopped,
            Consumer<String> onRedirect) {
        if (stopped.get() || browser.get() != null) {
            return;
        }
        String path;
        try {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(base("http", "/json/version"))
                    .timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString());
            path = response.statusCode() == 200 ? browserPath(mapper.readTree(response.body())) : null;
        } catch (IOException exception) {
            return;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return;
        }
        if (path == null) {
            return;
        }
        CompletableFuture<WebSocket> session = new CompletableFuture<>();
        if (!browser.compareAndSet(null, session)) {
            return;
        }
        BrowserListener listener = new BrowserListener(browser, session, stopped, onRedirect);
        http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(3))
                .buildAsync(base("ws", path), listener)
                .whenComplete((ws, failure) -> {
                    if (failure != null || stopped.get()) {
                        browser.compareAndSet(session, null);
                        if (ws != null) {
                            ws.abort();
                        }
                        session.cancel(false);
                        return;
                    }
                    listener.start(ws);
                    session.complete(ws);
                });
    }

    /** The browser endpoint path from {@code /json/version}, or null; always reached on our loopback forward. */
    static String browserPath(JsonNode version) {
        try {
            String path = URI.create(version.path("webSocketDebuggerUrl").asText("")).getPath();
            return path != null && BROWSER_PATH.matcher(path).matches() ? path : null;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /**
     * The commands that open the browser session: discover targets, and auto-attach to new ones paused
     * ({@code waitForDebuggerOnStart}) with flattened sessions, so their events arrive on this same socket.
     */
    static List<String> sessionSetup(ObjectMapper mapper, AtomicInteger ids) {
        var discover = command(mapper, ids, null, "Target.setDiscoverTargets");
        discover.putObject("params").put("discover", true);
        var autoAttach = command(mapper, ids, null, "Target.setAutoAttach");
        autoAttach.putObject("params").put("autoAttach", true).put("waitForDebuggerOnStart", true)
                .put("flatten", true);
        return List.of(discover.toString(), autoAttach.toString());
    }

    /**
     * Replies to one browser-session message: for a newly attached tab, {@code Network.enable} and then
     * {@code Runtime.runIfWaitingForDebugger} (in that order, so the network is observed before the tab runs); for any
     * other paused target only the resume. Nothing for other messages.
     */
    static List<String> repliesTo(ObjectMapper mapper, String message, AtomicInteger ids) {
        if (message == null || !message.contains("Target.attachedToTarget")) {
            return List.of();
        }
        JsonNode node;
        try {
            node = mapper.readTree(message);
        } catch (IOException exception) {
            return List.of();
        }
        if (!"Target.attachedToTarget".equals(node.path("method").asText())) {
            return List.of();
        }
        String sessionId = node.path("params").path("sessionId").asText("");
        if (sessionId.isEmpty()) {
            return List.of();
        }
        List<String> replies = new ArrayList<>();
        if ("page".equals(node.path("params").path("targetInfo").path("type").asText())) {
            replies.add(command(mapper, ids, sessionId, "Network.enable").toString());
        }
        // Always resume: a target left paused would hang.
        replies.add(command(mapper, ids, sessionId, "Runtime.runIfWaitingForDebugger").toString());
        return replies;
    }

    private static com.fasterxml.jackson.databind.node.ObjectNode command(ObjectMapper mapper, AtomicInteger ids,
            String sessionId, String method) {
        var command = mapper.createObjectNode();
        command.put("id", ids.incrementAndGet());
        if (sessionId != null) {
            command.put("sessionId", sessionId);
        }
        command.put("method", method);
        command.putObject("params");
        return command;
    }

    private final class BrowserListener implements WebSocket.Listener {

        private final AtomicReference<CompletableFuture<WebSocket>> browser;
        private final CompletableFuture<WebSocket> session;
        private final AtomicBoolean stopped;
        private final Consumer<String> onRedirect;
        private final StringBuilder buffer = new StringBuilder();
        private final AtomicInteger ids = new AtomicInteger(100);
        // Serialized sends: java.net.http.WebSocket rejects overlapping sends.
        private CompletableFuture<WebSocket> sends;

        BrowserListener(AtomicReference<CompletableFuture<WebSocket>> browser, CompletableFuture<WebSocket> session,
                AtomicBoolean stopped, Consumer<String> onRedirect) {
            this.browser = browser;
            this.session = session;
            this.stopped = stopped;
            this.onRedirect = onRedirect;
        }

        synchronized void start(WebSocket ws) {
            sends = CompletableFuture.completedFuture(ws);
            sessionSetup(mapper, ids).forEach(this::send);
        }

        private synchronized void send(String text) {
            if (sends != null) {
                sends = sends.thenCompose(ws -> ws.sendText(text, true));
            }
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            if (buffer.length() + data.length() <= 4 * 1024 * 1024) {
                buffer.append(data);
            }
            if (last) {
                String message = buffer.toString();
                buffer.setLength(0);
                // Resume paused tabs even after stopping, so no tab is ever left hanging.
                repliesTo(mapper, message, ids).forEach(this::send);
                if (!stopped.get()) {
                    redirectsIn(mapper, message).forEach(onRedirect);
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            browser.compareAndSet(session, null); // the next scan reconnects
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            browser.compareAndSet(session, null);
            LOGGER.debug("Emulator DevTools browser connection dropped: {}", error.getClass().getSimpleName());
        }
    }

    private final class Listener implements WebSocket.Listener {

        private final String path;
        private final Map<String, CompletableFuture<WebSocket>> sockets;
        private final AtomicBoolean stopped;
        private final Consumer<String> onRedirect;
        private final StringBuilder buffer = new StringBuilder();

        Listener(String path, Map<String, CompletableFuture<WebSocket>> sockets, AtomicBoolean stopped,
                Consumer<String> onRedirect) {
            this.path = path;
            this.sockets = sockets;
            this.stopped = stopped;
            this.onRedirect = onRedirect;
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            // CDP messages can be large (response headers); cap what is buffered.
            if (buffer.length() + data.length() <= 4 * 1024 * 1024) {
                buffer.append(data);
            }
            if (last) {
                String message = buffer.toString();
                buffer.setLength(0);
                if (!stopped.get() && message.contains(CareLinkRedirect.SCHEME)) {
                    handle(message);
                }
            }
            webSocket.request(1);
            return null;
        }

        private void handle(String message) {
            redirectsIn(mapper, message).forEach(onRedirect);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            sockets.remove(path); // the tab closed; a rescan reattaches if it comes back
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            sockets.remove(path);
            LOGGER.debug("Emulator DevTools connection dropped: {}", error.getClass().getSimpleName());
        }
    }

    /**
     * CareLink redirect URLs in one CDP message: the raw {@code location} of a 3xx in
     * {@code Network.responseReceivedExtraInfo} (the event that fires, since Chrome aborts the custom-scheme load), and
     * as fallbacks {@code responseReceived} and {@code requestWillBeSent}. Anything else yields nothing.
     */
    static List<String> redirectsIn(ObjectMapper mapper, String message) {
        if (message == null || !message.contains(CareLinkRedirect.SCHEME)) {
            return List.of();
        }
        JsonNode node;
        try {
            node = mapper.readTree(message);
        } catch (IOException exception) {
            return List.of();
        }
        JsonNode params = node.path("params");
        List<String> found = new ArrayList<>();
        switch (node.path("method").asText()) {
            case "Network.responseReceivedExtraInfo" -> {
                if (isRedirectStatus(params.path("statusCode").asInt())) {
                    found.add(location(params.path("headers")));
                }
            }
            case "Network.responseReceived" -> {
                JsonNode response = params.path("response");
                if (isRedirectStatus(response.path("status").asInt())) {
                    found.add(location(response.path("headers")));
                }
            }
            case "Network.requestWillBeSent" -> {
                found.add(params.path("request").path("url").asText(null));
                found.add(location(params.path("redirectResponse").path("headers")));
            }
            default -> {
                // Not a navigation event.
            }
        }
        found.removeIf(url -> !CareLinkRedirect.looksLikeRedirect(url));
        return found;
    }

    private static boolean isRedirectStatus(int status) {
        return status >= 300 && status < 400;
    }

    private static String location(JsonNode headers) {
        var names = headers.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if ("location".equalsIgnoreCase(name)) {
                return headers.path(name).asText(null);
            }
        }
        return null;
    }

    /** The DevTools page path of a {@code /json} target, or null; host and port are always our own forward. */
    static String pagePath(JsonNode target) {
        if (!"page".equals(target.path("type").asText())) {
            return null;
        }
        try {
            String path = URI.create(target.path("webSocketDebuggerUrl").asText("")).getPath();
            return path != null && PAGE_PATH.matcher(path).matches() ? path : null;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    static boolean isOpenable(String url) {
        return url != null && OPENABLE.matcher(url).matches();
    }
}
