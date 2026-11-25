package com.repocare.backend.alert;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.alert.dto.AlertResponse;
import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HealthAlertHttpBoundaryTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final AlertResponse READ_RESPONSE = new AlertResponse(
            "alert-1",
            "ABNORMAL_BIOMARKER",
            "Report results need attention",
            "One or more report results need your attention.",
            "MEDIUM",
            "MEDICAL_REPORT",
            "report-1",
            "READ",
            Instant.parse("2026-09-20T10:00:00Z"),
            Instant.parse("2026-09-20T12:00:00Z"),
            null,
            Instant.parse("2026-09-20T12:00:00Z"));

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
    private HealthAlertService healthAlertService;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
    }

    @Test
    void authenticatedPatchReturnsUpdatedAlertAndReasonCode() throws Exception {
        when(healthAlertService.updateStatus(PRINCIPAL, "alert-1", "READ")).thenReturn(READ_RESPONSE);

        mockMvc.perform(patch("/api/v1/alerts/alert-1/status")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READ\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Health alert status updated successfully."))
                .andExpect(jsonPath("$.data.alertId").value("alert-1"))
                .andExpect(jsonPath("$.data.reasonCode").value("ABNORMAL_BIOMARKER"))
                .andExpect(jsonPath("$.data.status").value("READ"))
                .andExpect(jsonPath("$.data.readAt").value("2026-09-20T12:00:00Z"));

        verify(healthAlertService).updateStatus(PRINCIPAL, "alert-1", "READ");
    }

    @Test
    void unauthenticatedPatchReturnsUnauthorized() throws Exception {
        mockMvc.perform(patch("/api/v1/alerts/alert-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READ\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required."));

        verifyNoInteractions(healthAlertService);
    }

    @Test
    void missingAndBlankStatusReturnUnprocessableEntityBeforeService() throws Exception {
        for (String body : new String[]{"{}", "{\"status\":null}", "{\"status\":\"  \"}"}) {
            mockMvc.perform(patch("/api/v1/alerts/alert-1/status")
                            .header("Authorization", "Bearer valid-token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.message").value("Validation failed."))
                    .andExpect(jsonPath("$.errors[0].field").value("status"));
        }
        verifyNoInteractions(healthAlertService);
    }

    @Test
    void requestedUnreadReturnsUnprocessableEntity() throws Exception {
        when(healthAlertService.updateStatus(PRINCIPAL, "alert-1", "UNREAD"))
                .thenThrow(new InvalidFilterException("status", "Status must be READ or DISMISSED."));

        mockMvc.perform(patch("/api/v1/alerts/alert-1/status")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"UNREAD\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field").value("status"));
    }

    @Test
    void dismissedToReadIsAnInvalidTransitionReturningBadRequest() throws Exception {
        when(healthAlertService.updateStatus(PRINCIPAL, "alert-1", "READ"))
                .thenThrow(new InvalidAlertStatusTransitionException("Dismissed alerts cannot be marked as read."));

        mockMvc.perform(patch("/api/v1/alerts/alert-1/status")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READ\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.errors[0].field").value("status"))
                .andExpect(jsonPath("$.errors[0].message")
                        .value("Dismissed alerts cannot be marked as read."));
    }

    @Test
    void alertNotOwnedByAuthenticatedUserReturnsNotFound() throws Exception {
        when(healthAlertService.updateStatus(PRINCIPAL, "missing", "DISMISSED"))
                .thenThrow(new ResourceNotFoundException("Health alert not found."));

        mockMvc.perform(patch("/api/v1/alerts/missing/status")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISMISSED\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Health alert not found."));
    }

    @Test
    void persistenceFailureReturnsInternalServerErrorWithoutLeakingDetails() throws Exception {
        when(healthAlertService.updateStatus(PRINCIPAL, "alert-1", "READ"))
                .thenThrow(new FirestorePersistenceException("write failed"));

        mockMvc.perform(patch("/api/v1/alerts/alert-1/status")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READ\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Unexpected server error."));
    }
}
