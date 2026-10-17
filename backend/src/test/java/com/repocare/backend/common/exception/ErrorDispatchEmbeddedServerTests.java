package com.repocare.backend.common.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Runs on a real embedded Tomcat: MockMvc never performs the ERROR dispatch to /error that these cases depend on.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ErrorDispatchEmbeddedServerTests {

    private static final String TOKEN = "tok-error-dispatch";

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean(name = "aiChatProvider")
    private AiProvider aiProvider;

    @MockitoBean
    private RetrievalManager retrievalManager;

    @MockitoBean
    private FirebaseTokenVerifier tokenVerifier;

    @MockitoBean
    private Firestore firestore;

    @MockitoBean
    private ReportFileStorage reportFileStorage;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify(TOKEN))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-error-dispatch", "user@example.com", "User", true));
    }

    @Test
    void unhandledExceptionReturns500WithStandardBody() throws Exception {
        ResponseEntity<String> response = exchange(HttpMethod.GET, "/test/error-dispatch/boom", true);

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertStandardFailureBody(response, "Unexpected server error.");
        assertThat(response.getBody()).doesNotContain("error-dispatch-boom", "IllegalStateException", "trace",
                "/test/error-dispatch");
    }

    @Test
    void unknownPathWithValidTokenReturns404WithStandardBody() throws Exception {
        ResponseEntity<String> response = exchange(HttpMethod.GET, "/api/v1/does-not-exist", true);

        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertStandardFailureBody(response, "Resource not found.");
        assertThat(response.getBody()).doesNotContain("does-not-exist");
    }

    @Test
    void unknownPathWithoutTokenReturns401() throws Exception {
        ResponseEntity<String> response = exchange(HttpMethod.GET, "/api/v1/does-not-exist", false);

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertStandardFailureBody(response, "Authentication required.");
    }

    @Test
    void protectedEndpointWithoutTokenReturns401() throws Exception {
        ResponseEntity<String> response = exchange(HttpMethod.GET, "/test/error-dispatch/ok", false);

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertStandardFailureBody(response, "Authentication required.");
    }

    @Test
    void unsupportedMethodWithValidTokenReturns405WithStandardBody() throws Exception {
        ResponseEntity<String> response = exchange(HttpMethod.DELETE, "/test/error-dispatch/ok", true);

        assertThat(response.getStatusCode().value()).isEqualTo(405);
        assertStandardFailureBody(response, "Method not allowed.");
    }

    @Test
    void directErrorPathRequestWithoutTokenStillReturns401() throws Exception {
        ResponseEntity<String> response = exchange(HttpMethod.GET, "/error", false);

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertStandardFailureBody(response, "Authentication required.");
    }

    private ResponseEntity<String> exchange(HttpMethod method, String path, boolean authenticated) {
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        if (authenticated) {
            headers.setBearerAuth(TOKEN);
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(headers), String.class);
    }

    private void assertStandardFailureBody(ResponseEntity<String> response, String message) throws Exception {
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.path("success").isBoolean()).isTrue();
        assertThat(body.path("success").booleanValue()).isFalse();
        assertThat(body.path("message").asText()).isEqualTo(message);
        assertThat(body.path("data").isNull()).isTrue();
        assertThat(body.path("errors").isNull()).isTrue();
        assertThat(body.path("timestamp").isTextual()).isTrue();
        assertThat(body.has("status")).isFalse();
        assertThat(body.has("path")).isFalse();
        assertThat(body.has("trace")).isFalse();
    }

    @TestConfiguration
    static class TestEndpointsConfig {

        @Bean
        ErrorDispatchTestEndpoints errorDispatchTestEndpoints() {
            return new ErrorDispatchTestEndpoints();
        }
    }

    @RestController
    static class ErrorDispatchTestEndpoints {

        @GetMapping("/test/error-dispatch/ok")
        String ok() {
            return "ok";
        }

        @GetMapping("/test/error-dispatch/boom")
        String boom() {
            throw new IllegalStateException("error-dispatch-boom");
        }
    }
}
