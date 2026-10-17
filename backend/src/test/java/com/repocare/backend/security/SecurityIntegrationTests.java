package com.repocare.backend.security;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.report.ReportFileStorage;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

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

    @Test
    void healthWorksWithoutAuthorizationHeader() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void protectedRequestWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/test/protected"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void malformedBearerHeaderReturns401() throws Exception {
        mockMvc.perform(get("/test/protected").header("Authorization", "Bearer "))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required."));
    }

    @Test
    void invalidTokenReturns401() throws Exception {
        when(tokenVerifier.verify(anyString()))
                .thenThrow(new FirebaseTokenVerificationException("Invalid token."));

        mockMvc.perform(get("/test/protected").header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required."))
                .andExpect(jsonPath("$.errors", nullValue()));
    }

    @Test
    void validTokenCreatesAuthenticatedSecurityContext() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User Example", true));

        mockMvc.perform(get("/test/protected").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.uid").value("uid-123"));

        verify(tokenVerifier, times(1)).verify("valid-token");
    }

    @Test
    void authenticatedPrincipalExposesExpectedFirebaseUid() throws Exception {
        when(tokenVerifier.verify("uid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("firebase-uid", null, null, false));

        mockMvc.perform(get("/test/principal").header("Authorization", "Bearer uid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uid").value("firebase-uid"));
    }

    @Test
    void accessDeniedResponseUsesRepoCareEnvelope() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User Example", true));

        mockMvc.perform(get("/test/forbidden").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Access denied."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @TestConfiguration
    static class TestEndpointsConfig {

        @Bean
        TestEndpoints testEndpoints() {
            return new TestEndpoints();
        }
    }

    @RestController
    static class TestEndpoints {

        @GetMapping("/test/protected")
        Map<String, Object> protectedEndpoint(Authentication authentication) {
            return Map.of(
                    "authenticated", authentication.isAuthenticated(),
                    "uid", ((AuthenticatedFirebasePrincipal) authentication.getPrincipal()).uid());
        }

        @GetMapping("/test/principal")
        Map<String, Object> principal(Authentication authentication) {
            AuthenticatedFirebasePrincipal principal =
                    (AuthenticatedFirebasePrincipal) authentication.getPrincipal();
            return Map.of("uid", principal.uid());
        }

        @GetMapping("/test/forbidden")
        Map<String, Object> forbidden() {
            throw new AccessDeniedException("Denied for security handler verification.");
        }
    }
}
