package com.repocare.backend.common.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Runs on a real embedded Tomcat, where the container itself also reacts to unhandled exceptions. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class RequestLoggingEmbeddedServerTests {

    private static final String TOKEN = "tok-embedded-distinctive";
    private static final Pattern STACK_TRACE_HEADING = Pattern.compile(
            "(?m)^(Caused by: )?java\\.lang\\.IllegalStateException: embedded-logging-boom\\R");

    @Autowired
    private TestRestTemplate restTemplate;

    @MockitoBean
    private AiProvider aiProvider;

    @MockitoBean
    private RetrievalManager retrievalManager;

    @MockitoBean
    private FirebaseTokenVerifier tokenVerifier;

    @MockitoBean
    private Firestore firestore;

    @MockitoBean
    private ReportFileStorage reportFileStorage;

    @Test
    void unhandledExceptionProducesExactlyOneStackTraceWithRequestId(CapturedOutput output) {
        when(tokenVerifier.verify(TOKEN))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-embedded", "user@example.com", "User", true));
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(TOKEN);
        headers.set(RequestLoggingFilter.REQUEST_ID_HEADER, "req-embedded-1");

        ResponseEntity<String> response = restTemplate.exchange(
                "/test/logging/embedded-boom", HttpMethod.GET, new HttpEntity<>(headers), String.class);

        String out = output.getAll();
        assertThat(response.getHeaders().getFirst(RequestLoggingFilter.REQUEST_ID_HEADER)).isEqualTo("req-embedded-1");
        // A stack trace for this exception starts with one of these heading lines; Tomcat's duplicate would add another.
        assertThat(STACK_TRACE_HEADING.matcher(out).results().count()).isEqualTo(1);
        assertThat(out).containsPattern(
                "ERROR .*\\[req-embedded-1,uid-embedded\\] .*Unhandled exception for GET /test/logging/embedded-boom");
        assertThat(out).containsPattern(
                "\\[req-embedded-1,uid-embedded\\] .*GET /test/logging/embedded-boom -> UNHANDLED \\(\\d+ ms\\)");
        assertThat(out).doesNotContain("Servlet.service() for servlet [dispatcherServlet]", TOKEN);
    }

    @TestConfiguration
    static class TestEndpointsConfig {

        @Bean
        EmbeddedTestEndpoints embeddedTestEndpoints() {
            return new EmbeddedTestEndpoints();
        }
    }

    @RestController
    static class EmbeddedTestEndpoints {

        @GetMapping("/test/logging/embedded-boom")
        String boom() {
            throw new IllegalStateException("embedded-logging-boom");
        }
    }
}
