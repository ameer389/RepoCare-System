package com.repocare.backend.sensor.googlehealth;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import com.repocare.backend.sensor.googlehealth.dto.ConnectGoogleHealthResponse;
import java.net.URI;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "repocare.google-health.enabled=true",
        "repocare.google-health.client-id=test-client",
        "repocare.google-health.client-secret=test-secret",
        "repocare.google-health.redirect-uri=https://backend.example.com/api/v1/devices/google-health/callback",
        "repocare.google-health.token-keys=" + GoogleHealthTestSupport.KEY_ONE,
        "repocare.google-health.token-active-key-id=k1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
class GoogleHealthHttpBoundaryTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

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

    @MockitoBean
    private GoogleHealthOAuthService oauthService;

    @MockitoBean
    private GoogleHealthConnectionService connectionService;

    @MockitoBean
    private GoogleHealthSyncService syncService;

    @MockitoBean
    private GoogleHealthDataDeletionService deletionService;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
    }

    @Test
    void callbackIsPublicAndRedirectsToTheApp() throws Exception {
        when(oauthService.completeAuthorization("code-1", "state-1", null))
                .thenReturn(URI.create("repocare://devices/google-health?result=connected"));

        mockMvc.perform(get("/api/v1/devices/google-health/callback").param("code", "code-1").param("state", "state-1"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "repocare://devices/google-health?result=connected"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"));
    }

    @Test
    void onlyGetIsPublicOnTheCallbackPath() throws Exception {
        mockMvc.perform(post("/api/v1/devices/google-health/callback"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(oauthService);
    }

    @Test
    void connectRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/api/v1/devices/google-health/connect"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/devices/google-health/status"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/devices/google-health/connection"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(oauthService, connectionService);
    }

    @Test
    void connectReturnsAuthorizationUrlForTheAuthenticatedUser() throws Exception {
        when(oauthService.startAuthorization("uid-123")).thenReturn(new ConnectGoogleHealthResponse(
                "https://accounts.google.com/o/oauth2/v2/auth?state=x", Instant.parse("2026-11-12T10:10:00Z")));

        mockMvc.perform(post("/api/v1/devices/google-health/connect").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.authorizationUrl").value("https://accounts.google.com/o/oauth2/v2/auth?state=x"));
        verify(oauthService).startAuthorization("uid-123");
    }

    @Test
    void tokenEndpointInvalidClientDuringSyncReturns502WithTheStandardBody(CapturedOutput output) throws Exception {
        when(syncService.sync("uid-123", GoogleHealthSyncService.Trigger.MANUAL))
                .thenThrow(new GoogleHealthApiException(401, "invalid_client"));

        mockMvc.perform(post("/api/v1/devices/google-health/sync").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Google Health is temporarily unavailable. Please try again later."))
                .andExpect(jsonPath("$.data").doesNotExist());
        org.assertj.core.api.Assertions.assertThat(output.getOut())
                .contains("Google Health upstream failure: status=401 reason=invalid_client");
    }

    @Test
    void undecryptableTokenDuringSyncReturns503AndLogsOnlyTheKeyId(CapturedOutput output) throws Exception {
        when(syncService.sync("uid-123", GoogleHealthSyncService.Trigger.MANUAL))
                .thenThrow(new GoogleHealthTokenKeyUnavailableException("k-retired",
                        "Provider secret was encrypted with an unknown key."));

        mockMvc.perform(post("/api/v1/devices/google-health/sync").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Google Health is temporarily unavailable. Please try again later."))
                .andExpect(jsonPath("$.data").doesNotExist());
        org.assertj.core.api.Assertions.assertThat(output.getOut())
                .contains("category=TOKEN_KEY_UNAVAILABLE keyId=k-retired")
                .doesNotContain(GoogleHealthTestSupport.KEY_ONE.substring(3));
    }

    @Test
    void throttledManualSyncReturns429WithRetryAfter() throws Exception {
        when(syncService.sync("uid-123", GoogleHealthSyncService.Trigger.MANUAL))
                .thenThrow(new GoogleHealthThrottledException(java.time.Duration.ofSeconds(42)));

        mockMvc.perform(post("/api/v1/devices/google-health/sync").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"));
    }

    @Test
    void appOpenTriggerIsPassedThrough() throws Exception {
        when(syncService.sync("uid-123", GoogleHealthSyncService.Trigger.APP_OPEN)).thenReturn(
                new com.repocare.backend.sensor.googlehealth.dto.GoogleHealthSyncResponse("SKIPPED_RECENT", null,
                        java.util.List.of(), java.util.List.of(), java.util.List.of(), 0));

        mockMvc.perform(post("/api/v1/devices/google-health/sync").param("trigger", "app_open")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result").value("SKIPPED_RECENT"));
    }

    @Test
    void dataDeletionRequiresExplicitConfirmation() throws Exception {
        mockMvc.perform(delete("/api/v1/devices/google-health/data").header("Authorization", "Bearer valid-token")
                        .contentType("application/json").content("{\"confirm\":false}"))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(delete("/api/v1/devices/google-health/data").header("Authorization", "Bearer valid-token")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isUnprocessableEntity());
        verifyNoInteractions(deletionService);
    }

    @Test
    void dataDeletionReturns202WhileRunningAnd200WhenDone() throws Exception {
        when(deletionService.deleteStoredData("uid-123"))
                .thenReturn(new com.repocare.backend.sensor.googlehealth.dto.GoogleHealthStatusResponse
                        .DataDeletionResponse("RUNNING", Instant.parse("2026-11-12T10:00:00Z"), null, 300L))
                .thenReturn(new com.repocare.backend.sensor.googlehealth.dto.GoogleHealthStatusResponse
                        .DataDeletionResponse("DONE", Instant.parse("2026-11-12T10:00:00Z"),
                                Instant.parse("2026-11-12T10:00:30Z"), 450L));

        mockMvc.perform(delete("/api/v1/devices/google-health/data").header("Authorization", "Bearer valid-token")
                        .contentType("application/json").content("{\"confirm\":true}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("RUNNING"));
        mockMvc.perform(delete("/api/v1/devices/google-health/data").header("Authorization", "Bearer valid-token")
                        .contentType("application/json").content("{\"confirm\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deletedDocuments").value(450));
    }

    @Test
    void healthDataReadsRequireAuthenticationAndValidateFilters() throws Exception {
        mockMvc.perform(get("/api/v1/sensor-readings/daily").param("metric", "steps"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/sensor-readings/samples").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(get("/api/v1/sensor-readings/sessions").param("type", "NAP")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void conflictsMapTo409WithReason() throws Exception {
        when(oauthService.startAuthorization("uid-123"))
                .thenThrow(new GoogleHealthConflictException("Google Health is already connected.", "ALREADY_CONNECTED"));

        mockMvc.perform(post("/api/v1/devices/google-health/connect").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Google Health is already connected."))
                .andExpect(jsonPath("$.errors[0].message").value("ALREADY_CONNECTED"));
    }
}
