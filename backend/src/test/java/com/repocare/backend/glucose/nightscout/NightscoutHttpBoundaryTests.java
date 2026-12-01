package com.repocare.backend.glucose.nightscout;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.glucose.nightscout.NightscoutException.Kind;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.StatusResponse;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Duration;
import java.time.Instant;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The HTTP boundary of the Nightscout endpoints with the feature enabled (services MOCKED). */
@SpringBootTest(properties = {
        "repocare.nightscout.enabled=true",
        "repocare.nightscout.token-keys=k1:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
        "repocare.nightscout.token-active-key-id=k1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.junit.jupiter.api.extension.ExtendWith(OutputCaptureExtension.class)
class NightscoutHttpBoundaryTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final String KEY = "repocare-0123456789abcdef";
    private static final StatusResponse CONNECTED = new StatusResponse("SYNCING", "site.nightscoutpro.com",
            Instant.parse("2026-12-01T10:00:00Z"), null, null, null, null, null, false, null);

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
    private NightscoutConnectionService connectionService;

    @MockitoBean
    private NightscoutSyncService syncService;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
    }

    private static String body(String siteUrl, String accessKey) {
        return "{\"siteUrl\":\"" + siteUrl + "\",\"accessKey\":\"" + accessKey + "\"}";
    }

    @Test
    void everyRouteRequiresAFirebaseToken() throws Exception {
        mockMvc.perform(post("/api/v1/devices/nightscout/connect").contentType(MediaType.APPLICATION_JSON)
                .content(body("https://site.nightscoutpro.com", KEY))).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/devices/nightscout/status")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/devices/nightscout/sync")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/devices/nightscout/connection")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/devices/nightscout/glucose")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/devices/nightscout/coverage")).andExpect(status().isUnauthorized());
        verifyNoInteractions(connectionService, syncService);
    }

    @Test
    void connectUsesTheAuthenticatedUserAndNeverEchoesTheKey(CapturedOutput output) throws Exception {
        when(connectionService.connect("uid-123", "https://site.nightscoutpro.com", KEY)).thenReturn(CONNECTED);

        mockMvc.perform(post("/api/v1/devices/nightscout/connect").header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body("https://site.nightscoutpro.com", KEY)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.state").value("SYNCING"))
                .andExpect(jsonPath("$.data.siteHost").value("site.nightscoutpro.com"))
                .andExpect(content().string(Matchers.not(Matchers.containsString(KEY))));
        verify(connectionService).connect("uid-123", "https://site.nightscoutpro.com", KEY);
        org.assertj.core.api.Assertions.assertThat(output.getAll()).doesNotContain(KEY);
    }

    @Test
    void connectErrorsCarryAStableCode() throws Exception {
        when(connectionService.connect("uid-123", "https://evil.example.com", KEY))
                .thenThrow(new NightscoutException(Kind.SITE_NOT_ALLOWED));

        mockMvc.perform(post("/api/v1/devices/nightscout/connect").header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body("https://evil.example.com", KEY)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errors[0].field").value("nightscout"))
                .andExpect(jsonPath("$.errors[0].message").value("SITE_NOT_ALLOWED"));
    }

    @Test
    void blankFieldsAreRejectedBeforeAnyServiceCall() throws Exception {
        mockMvc.perform(post("/api/v1/devices/nightscout/connect").header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body("", "")))
                .andExpect(status().isUnprocessableEntity());   // the repository's validation convention
        verifyNoInteractions(connectionService);
    }

    @Test
    void throttledSyncReturns429WithRetryAfterAndConflictsReturn409() throws Exception {
        when(syncService.syncNow("uid-123")).thenThrow(new NightscoutException(Kind.THROTTLED, Duration.ofSeconds(42)));
        mockMvc.perform(post("/api/v1/devices/nightscout/sync").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"))
                .andExpect(jsonPath("$.errors[0].message").value("THROTTLED"));

        org.mockito.Mockito.doThrow(new NightscoutException(Kind.AUTH_FAILED)).when(syncService).syncNow("uid-123");
        mockMvc.perform(post("/api/v1/devices/nightscout/sync").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].message").value("AUTH_FAILED"));
    }

    @Test
    void anUnparseableRangeIsABadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/devices/nightscout/glucose").param("from", "yesterday")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("INVALID_RANGE"));
    }
}
