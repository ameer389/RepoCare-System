package com.repocare.backend.sensor.medtronic.capture;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class CareLinkRedirectTests {

    private final ObjectMapper mapper = new ObjectMapper();

    // ---- redirect parsing ------------------------------------------------------------------------------------

    @Test
    void parsesCodeAndState() {
        var redirect = CareLinkRedirect.parse("com.medtronic.carepartner:/sso?code=c-1%2B2&state=s_1").orElseThrow();
        assertThat(redirect.code()).isEqualTo("c-1+2");
        assertThat(redirect.state()).isEqualTo("s_1");
        assertThat(redirect.error()).isFalse();
        assertThat(redirect.toString()).doesNotContain("c-1").doesNotContain("s_1");
    }

    @Test
    void anErrorRedirectCarriesNoCode() {
        var redirect = CareLinkRedirect.parse("com.medtronic.carepartner:/sso?error=access_denied&state=s").orElseThrow();
        assertThat(redirect.error()).isTrue();
        assertThat(redirect.code()).isNull();
    }

    @Test
    void rejectsAnythingElse() {
        for (String url : new String[] {
                null,
                "",
                "https://carelink-login.minimed.eu/sso?code=c&state=s",
                "com.medtronic.carepartner:/other?code=c&state=s",
                "com.medtronic.carepartner:/sso",
                "com.medtronic.carepartner:/sso?code=c",
                "com.medtronic.carepartner:/sso?state=s",
                "com.medtronic.carepartner:/sso?code=&state=s",
                "com.medtronic.carepartner:/sso?code=c&state=",
                // A repeated parameter is ambiguous and never trusted.
                "com.medtronic.carepartner:/sso?code=c&state=s&state=t",
                "com.medtronic.carepartner:/sso?code=c&code=d&state=s",
                "com.medtronic.carepartner:/sso?code=" + "c".repeat(2049) + "&state=s",
                "com.medtronic.carepartner:/sso?code=c&state=s&x=" + "y".repeat(9000),
                "com.medtronic.carepartner:/sso?code=c&state=s bad",
                "com.medtronic.carepartnerx:/sso?code=c&state=s",
        }) {
            assertThat(CareLinkRedirect.parse(url)).as(String.valueOf(url)).isEmpty();
        }
    }

    @Test
    void readsTheStateOfTheSignInUrl() {
        assertThat(CareLinkRedirect.stateOf("https://carelink-login.minimed.eu/authorize?client_id=x&state=abc"))
                .contains("abc");
        assertThat(CareLinkRedirect.stateOf("https://carelink-login.minimed.eu/authorize?client_id=x")).isEmpty();
        assertThat(CareLinkRedirect.stateOf("https://carelink-login.minimed.eu/authorize?state=")).isEmpty();
        assertThat(CareLinkRedirect.stateOf("not a url")).isEmpty();
    }

    // ---- CDP events (the same events the standalone proof captured) ------------------------------------------

    private static final String REDIRECT = "com.medtronic.carepartner:/sso?code=abc&state=xyz";

    @Test
    void readsTheRedirectFromResponseReceivedExtraInfo() {
        String message = """
                {"method":"Network.responseReceivedExtraInfo","params":{"requestId":"1","statusCode":302,
                 "headers":{"content-type":"text/html","location":"%s"}}}""".formatted(REDIRECT);
        assertThat(AdbCdpRedirectSource.redirectsIn(mapper, message)).containsExactly(REDIRECT);
    }

    @Test
    void readsTheFallbackEvents() {
        String received = """
                {"method":"Network.responseReceived","params":{"response":{"status":302,
                 "headers":{"Location":"%s"}}}}""".formatted(REDIRECT);
        String willBeSent = """
                {"method":"Network.requestWillBeSent","params":{"request":{"url":"%s"},
                 "redirectResponse":{"headers":{"LOCATION":"%s"}}}}""".formatted(REDIRECT, REDIRECT);
        assertThat(AdbCdpRedirectSource.redirectsIn(mapper, received)).containsExactly(REDIRECT);
        assertThat(AdbCdpRedirectSource.redirectsIn(mapper, willBeSent)).containsExactly(REDIRECT, REDIRECT);
    }

    @Test
    void ignoresOtherEventsAndNonRedirects() {
        for (String message : new String[] {
                // Not a redirect status.
                """
                {"method":"Network.responseReceivedExtraInfo","params":{"statusCode":200,
                 "headers":{"location":"%s"}}}""".formatted(REDIRECT),
                // Ordinary https redirect.
                """
                {"method":"Network.responseReceivedExtraInfo","params":{"statusCode":302,
                 "headers":{"location":"https://carelink.minimed.eu/app"}}}""",
                // A page that merely mentions the scheme in a body or another event.
                """
                {"method":"Network.dataReceived","params":{"data":"%s"}}""".formatted(REDIRECT),
                """
                {"method":"Page.frameNavigated","params":{"frame":{"url":"%s"}}}""".formatted(REDIRECT),
                "not json " + REDIRECT,
                "{}",
        }) {
            assertThat(AdbCdpRedirectSource.redirectsIn(mapper, message)).as(message).isEmpty();
        }
    }

    @Test
    void onlyAttachesToLoopbackPagePaths() throws Exception {
        assertThat(AdbCdpRedirectSource.pagePath(mapper.readTree(
                "{\"type\":\"page\",\"webSocketDebuggerUrl\":\"ws://127.0.0.1:9222/devtools/page/12\"}")))
                .isEqualTo("/devtools/page/12");
        // Whatever host Chrome reports, only the path is used (we always connect to our own loopback forward).
        assertThat(AdbCdpRedirectSource.pagePath(mapper.readTree(
                "{\"type\":\"page\",\"webSocketDebuggerUrl\":\"ws://evil.example:80/devtools/page/AB-1\"}")))
                .isEqualTo("/devtools/page/AB-1");
        assertThat(AdbCdpRedirectSource.pagePath(mapper.readTree(
                "{\"type\":\"service_worker\",\"webSocketDebuggerUrl\":\"ws://127.0.0.1:9222/devtools/page/1\"}")))
                .isNull();
        assertThat(AdbCdpRedirectSource.pagePath(mapper.readTree(
                "{\"type\":\"page\",\"webSocketDebuggerUrl\":\"ws://127.0.0.1:9222/devtools/browser/1\"}")))
                .isNull();
        assertThat(AdbCdpRedirectSource.pagePath(mapper.readTree(
                "{\"type\":\"page\",\"webSocketDebuggerUrl\":\"ws://127.0.0.1:9222/devtools/page/../x\"}")))
                .isNull();
        assertThat(AdbCdpRedirectSource.pagePath(mapper.readTree("{\"type\":\"page\"}"))).isNull();
    }

    @Test
    void opensOnlyMedtronicHttpsPagesThatCannotEscapeTheDeviceShell() {
        assertThat(AdbCdpRedirectSource.isOpenable(
                "https://carelink-login.minimed.eu/authorize?client_id=x&state=s&code_challenge=c")).isTrue();
        for (String url : new String[] {
                null,
                "http://carelink-login.minimed.eu/authorize",
                "https://evil.example/authorize",
                "https://minimed.eu.evil.example/authorize",
                "https://carelink-login.minimed.eu/authorize?x='; reboot; '",
                "https://carelink-login.minimed.eu/authorize?x=a b",
                "https://carelink-login.minimed.eu/authorize?x=a\nb",
        }) {
            assertThat(AdbCdpRedirectSource.isOpenable(url)).as(String.valueOf(url)).isFalse();
        }
    }

    // ---- browser session (new tabs are paused until the network is observed) -------------------------------

    @Test
    void theBrowserSessionAutoAttachesPausedWithFlattenedSessions() throws Exception {
        var ids = new java.util.concurrent.atomic.AtomicInteger();
        var setup = AdbCdpRedirectSource.sessionSetup(mapper, ids);
        assertThat(setup).hasSize(2);
        assertThat(mapper.readTree(setup.get(0)).path("method").asText()).isEqualTo("Target.setDiscoverTargets");
        var autoAttach = mapper.readTree(setup.get(1));
        assertThat(autoAttach.path("method").asText()).isEqualTo("Target.setAutoAttach");
        assertThat(autoAttach.path("params").path("autoAttach").asBoolean()).isTrue();
        assertThat(autoAttach.path("params").path("waitForDebuggerOnStart").asBoolean()).isTrue();
        assertThat(autoAttach.path("params").path("flatten").asBoolean()).isTrue();
    }

    @Test
    void aNewTabGetsNetworkEnabledBeforeItIsResumed() throws Exception {
        var ids = new java.util.concurrent.atomic.AtomicInteger();
        String attached = """
                {"method":"Target.attachedToTarget","params":{"sessionId":"S1",
                 "targetInfo":{"targetId":"T1","type":"page","url":""},"waitingForDebugger":true}}""";
        var replies = AdbCdpRedirectSource.repliesTo(mapper, attached, ids);
        assertThat(replies).hasSize(2);
        assertThat(mapper.readTree(replies.get(0)).path("method").asText()).isEqualTo("Network.enable");
        assertThat(mapper.readTree(replies.get(1)).path("method").asText())
                .isEqualTo("Runtime.runIfWaitingForDebugger");
        assertThat(replies).allSatisfy(reply -> assertThat(mapper.readTree(reply).path("sessionId").asText())
                .isEqualTo("S1"));
    }

    @Test
    void otherPausedTargetsAreOnlyResumedAndOtherMessagesGetNoReply() throws Exception {
        var ids = new java.util.concurrent.atomic.AtomicInteger();
        String worker = """
                {"method":"Target.attachedToTarget","params":{"sessionId":"S2",
                 "targetInfo":{"type":"service_worker"},"waitingForDebugger":true}}""";
        var replies = AdbCdpRedirectSource.repliesTo(mapper, worker, ids);
        assertThat(replies).singleElement().satisfies(reply ->
                assertThat(mapper.readTree(reply).path("method").asText())
                        .isEqualTo("Runtime.runIfWaitingForDebugger"));
        assertThat(AdbCdpRedirectSource.repliesTo(mapper,
                "{\"method\":\"Target.targetCreated\",\"params\":{}}", ids)).isEmpty();
        assertThat(AdbCdpRedirectSource.repliesTo(mapper,
                "{\"method\":\"Target.attachedToTarget\",\"params\":{}}", ids)).isEmpty();
        assertThat(AdbCdpRedirectSource.repliesTo(mapper, "Target.attachedToTarget not json", ids)).isEmpty();
    }

    @Test
    void theBrowserEndpointIsAlwaysOurLoopbackForward() throws Exception {
        assertThat(AdbCdpRedirectSource.browserPath(mapper.readTree(
                "{\"webSocketDebuggerUrl\":\"ws://127.0.0.1:9222/devtools/browser\"}")))
                .isEqualTo("/devtools/browser");
        assertThat(AdbCdpRedirectSource.browserPath(mapper.readTree(
                "{\"webSocketDebuggerUrl\":\"ws://evil.example/devtools/browser/abc-1\"}")))
                .isEqualTo("/devtools/browser/abc-1");
        assertThat(AdbCdpRedirectSource.browserPath(mapper.readTree(
                "{\"webSocketDebuggerUrl\":\"ws://127.0.0.1:9222/devtools/page/1\"}"))).isNull();
        assertThat(AdbCdpRedirectSource.browserPath(mapper.readTree("{}"))).isNull();
    }

    @Test
    void sessionEventsCarryingARedirectAreStillRead() {
        String flattened = """
                {"sessionId":"S1","method":"Network.responseReceivedExtraInfo","params":{"statusCode":302,
                 "headers":{"location":"%s"}}}""".formatted(REDIRECT);
        assertThat(AdbCdpRedirectSource.redirectsIn(mapper, flattened)).containsExactly(REDIRECT);
    }
}
