package com.repocare.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.repocare.backend.ai.meal.ImageRejectedByProviderException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

/** MA-4 and the provider's status mapping; the provider had no tests before review session 3. */
@ExtendWith(OutputCaptureExtension.class)
class AnthropicVisionProviderTests {

    private static final String URL = "https://api.anthropic.com/v1/messages";
    private static final byte[] IMAGE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};
    private static final String OK = """
            {"stop_reason":"end_turn","usage":{"input_tokens":120,"output_tokens":30},
             "content":[{"type":"text","text":"meal json"}]}
            """;

    private MockRestServiceServer server;
    private AiTokenUsageTracker tracker;
    private final List<Duration> sleeps = new ArrayList<>();
    private long nanoTime;
    private AnthropicVisionProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.anthropic.com");
        server = MockRestServiceServer.bindTo(builder).build();
        tracker = new AiTokenUsageTracker();
        provider = new AnthropicVisionProvider(builder.build(), tracker, "test-model", duration -> {
            sleeps.add(duration);
            nanoTime += duration.toNanos();
        }, () -> nanoTime, () -> 100);
    }

    @AfterEach
    void verifyServer() {
        server.verify();
    }

    @Test
    void successReturnsTextAndRecordsUsage() {
        expect(once()).andRespond(withSuccess(OK, MediaType.APPLICATION_JSON));

        assertThat(call()).isEqualTo("meal json");
        assertThat(tracker.inputTokens()).isEqualTo(120);
        assertThat(tracker.outputTokens()).isEqualTo(30);
        assertThat(sleeps).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 500, 503, 529})
    void retryableStatusIsRetriedWithBackoffAndThenSucceeds(int status) {
        expect(times(2)).andRespond(withRawStatus(status));
        expect(once()).andRespond(withSuccess(OK, MediaType.APPLICATION_JSON));

        assertThat(call()).isEqualTo("meal json");
        assertThat(sleeps).containsExactly(Duration.ofMillis(1100), Duration.ofMillis(2100));
    }

    @Test
    void retryAfterHeaderIsHonoured() {
        expect(once()).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "3"));
        expect(once()).andRespond(withSuccess(OK, MediaType.APPLICATION_JSON));

        assertThat(call()).isEqualTo("meal json");
        assertThat(sleeps).containsExactly(Duration.ofSeconds(3));
    }

    @Test
    void invalidRetryAfterFallsBackToTheBackoff() {
        expect(once()).andRespond(withRawStatus(529).header(HttpHeaders.RETRY_AFTER, "Wed, 21 Oct 2026 07:28:00 GMT"));
        expect(once()).andRespond(withSuccess(OK, MediaType.APPLICATION_JSON));

        assertThat(call()).isEqualTo("meal json");
        assertThat(sleeps).containsExactly(Duration.ofMillis(1100));
    }

    @Test
    void afterTwoRetriesTheLastFailureIsReported() {
        expect(times(3)).andRespond(withRawStatus(529));

        assertReason(AiProviderException.Reason.TEMPORARY_FAILURE);
        assertThat(sleeps).hasSize(2);
    }

    @Test
    void rateLimitAfterRetriesIsRateLimited() {
        expect(times(3)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertReason(AiProviderException.Reason.RATE_LIMITED);
    }

    @Test
    void retryAfterAboveTheCapIsNotWaitedFor() {
        expect(once()).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "30"));

        assertReason(AiProviderException.Reason.RATE_LIMITED);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void noRetryStartsPastTheTotalTimeBudget() {
        // The first attempt took 44 s (a slow 5xx); a further 1.1 s wait would pass the 45 s budget.
        server.expect(once(), requestTo(URL)).andExpect(method(HttpMethod.POST)).andRespond(request -> {
            nanoTime += Duration.ofSeconds(44).toNanos();
            return withRawStatus(503).createResponse(request);
        });

        assertReason(AiProviderException.Reason.TEMPORARY_FAILURE);
        assertThat(sleeps).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403})
    void credentialFailureIsNotRetried(int status) {
        expect(once()).andRespond(withRawStatus(status));

        assertReason(AiProviderException.Reason.AUTHENTICATION);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void providerRejectingTheImageBecomesAnImageRejection(CapturedOutput output) {
        expect(once()).andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body("""
                {"type":"error","error":{"type":"invalid_request_error",
                 "message":"messages.0.content.0.image.source.base64: image exceeds 5 MB maximum SENTINEL"}}
                """));

        assertThatThrownBy(this::call).isInstanceOf(ImageRejectedByProviderException.class)
                .hasMessageNotContaining("SENTINEL");
        assertThat(sleeps).isEmpty();
        assertThat(output.getAll()).doesNotContain("SENTINEL");
    }

    @Test
    void otherBadRequestStaysAnInvalidRequest() {
        expect(once()).andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                .body("{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"max_tokens\"}}"));

        assertThatThrownBy(this::call)
                .isInstanceOfSatisfying(AiProviderException.class, exception -> {
                    assertThat(exception).isNotInstanceOf(ImageRejectedByProviderException.class);
                    assertThat(exception.reason()).isEqualTo(AiProviderException.Reason.INVALID_REQUEST);
                });
    }

    @Test
    void badRequestWithoutAReadableBodyStaysAnInvalidRequest() {
        expect(once()).andRespond(withStatus(HttpStatus.BAD_REQUEST).body("not json"));

        assertThatThrownBy(this::call).isNotInstanceOf(ImageRejectedByProviderException.class)
                .isInstanceOfSatisfying(AiProviderException.class,
                        exception -> assertThat(exception.reason()).isEqualTo(AiProviderException.Reason.INVALID_REQUEST));
    }

    @Test
    void readTimeoutIsNotRetried() {
        expect(once()).andRespond(withException(new SocketTimeoutException("read timed out")));

        assertReason(AiProviderException.Reason.TEMPORARY_FAILURE);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void stopReasonOtherThanEndTurnIsAnInvalidResponse() {
        expect(once()).andRespond(withSuccess("""
                {"stop_reason":"max_tokens","usage":{"input_tokens":1,"output_tokens":2048},
                 "content":[{"type":"text","text":"partial"}]}
                """, MediaType.APPLICATION_JSON));

        assertReason(AiProviderException.Reason.INVALID_RESPONSE);
        assertThat(tracker.outputTokens()).isEqualTo(2048);
    }

    @Test
    void missingTextBlockIsAnInvalidResponse() {
        expect(once()).andRespond(withSuccess("{\"stop_reason\":\"end_turn\",\"content\":[]}",
                MediaType.APPLICATION_JSON));

        assertReason(AiProviderException.Reason.INVALID_RESPONSE);
    }

    @Test
    void interruptDuringBackoffStopsWithATemporaryFailure() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.anthropic.com");
        MockRestServiceServer interruptedServer = MockRestServiceServer.bindTo(builder).build();
        interruptedServer.expect(once(), requestTo(URL)).andRespond(withRawStatus(529));
        AnthropicVisionProvider interrupted = new AnthropicVisionProvider(builder.build(), tracker, "test-model",
                duration -> {
                    throw new InterruptedException();
                }, () -> 0L, () -> 0L);

        try {
            assertThatThrownBy(() -> interrupted.generateFromImage("system", "user", IMAGE, "image/jpeg"))
                    .isInstanceOfSatisfying(AiProviderException.class, exception ->
                            assertThat(exception.reason()).isEqualTo(AiProviderException.Reason.TEMPORARY_FAILURE));
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
        interruptedServer.verify();
    }

    private ResponseActions expect(org.springframework.test.web.client.ExpectedCount count) {
        return server.expect(count, requestTo(URL)).andExpect(method(HttpMethod.POST));
    }

    private String call() {
        return provider.generateFromImage("system", "user", IMAGE, "image/jpeg");
    }

    private void assertReason(AiProviderException.Reason reason) {
        assertThatThrownBy(this::call)
                .isInstanceOfSatisfying(AiProviderException.class,
                        exception -> assertThat(exception.reason()).isEqualTo(reason));
    }
}
