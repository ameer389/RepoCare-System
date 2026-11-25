package com.repocare.backend.report;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.report.dto.UploadMedicalReportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MedicalReportUploadHttpBoundaryTests {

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
    private MedicalReportService medicalReportService;

    @Test
    void uploadWithoutAuthenticationReturns401AndDoesNotReachService() throws Exception {
        mockMvc.perform(multipart("/api/v1/reports")
                        .file("file", "pdf".getBytes())
                        .param("reportType", "CBC")
                        .param("reportDate", "2026-06-20"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required."));

        verifyNoInteractions(medicalReportService);
    }

    @Test
    void authenticatedMultipartUploadReachesServiceAndReturnsCreatedResponse() throws Exception {
        AuthenticatedFirebasePrincipal principal =
                new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
        when(tokenVerifier.verify("valid-token")).thenReturn(principal);
        when(medicalReportService.uploadReport(any(), any(), eq("CBC"), eq("Annual CBC"), eq("2026-06-20")))
                .thenReturn(new UploadMedicalReportResponse("rep-123", "PROCESSING"));

        mockMvc.perform(multipart("/api/v1/reports")
                        .file("file", "pdf".getBytes())
                        .param("reportType", "CBC")
                        .param("reportName", "Annual CBC")
                        .param("reportDate", "2026-06-20")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.data.reportId").value("rep-123"))
                .andExpect(jsonPath("$.data.status").value("PROCESSING"))
                .andExpect(jsonPath("$.data.storagePath").doesNotExist());

        verify(medicalReportService).uploadReport(any(), any(), eq("CBC"), eq("Annual CBC"), eq("2026-06-20"));
    }

    @Test
    void medicalReportValidationExceptionReturnsBadRequest() throws Exception {
        AuthenticatedFirebasePrincipal principal =
                new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
        when(tokenVerifier.verify("valid-token")).thenReturn(principal);
        when(medicalReportService.uploadReport(any(), any(), eq("CBC"), any(), any()))
                .thenThrow(new MedicalReportValidationException(List.of(new ApiError("reportDate", "Report date is required."))));

        mockMvc.perform(multipart("/api/v1/reports")
                        .file("file", "pdf".getBytes())
                        .param("reportType", "CBC")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.errors[0].field").value("reportDate"));
    }

    @Test
    void multipartOverflowUsesGenericPayloadTooLargeMessage() throws Exception {
        AuthenticatedFirebasePrincipal principal =
                new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
        when(tokenVerifier.verify("valid-token")).thenReturn(principal);
        when(medicalReportService.uploadReport(any(), any(), any(), any(), any()))
                .thenThrow(new MaxUploadSizeExceededException(1));

        mockMvc.perform(multipart("/api/v1/reports")
                        .file("file", "pdf".getBytes())
                        .param("reportType", "CBC")
                        .param("reportDate", "2026-06-20")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value("Uploaded file exceeds the maximum allowed size."))
                .andExpect(jsonPath("$.data", nullValue()));
    }

    @Test
    void malformedMultipartReportUploadReturnsBadRequestWithTheStandardErrorBody() throws Exception {
        AuthenticatedFirebasePrincipal principal =
                new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
        when(tokenVerifier.verify("valid-token")).thenReturn(principal);
        when(medicalReportService.uploadReport(any(), any(), any(), any(), any()))
                .thenThrow(new MultipartException("Failed to parse multipart servlet request; boundary=secret-detail"));

        mockMvc.perform(multipart("/api/v1/reports")
                        .file("file", "pdf".getBytes())
                        .param("reportType", "CBC")
                        .param("reportDate", "2026-06-20")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors[0].field").value("file"))
                .andExpect(jsonPath("$.errors[0].message").value("Report upload could not be read."))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("secret-detail"))));
    }

    @Test
    void tooLongReportNameReturnsUnprocessableEntity() throws Exception {
        AuthenticatedFirebasePrincipal principal =
                new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
        when(tokenVerifier.verify("valid-token")).thenReturn(principal);
        when(medicalReportService.uploadReport(any(), any(), any(), any(), any()))
                .thenThrow(new MedicalReportUnprocessableException(List.of(
                        new ApiError("reportName", "Report name must be at most 100 characters."))));

        mockMvc.perform(multipart("/api/v1/reports")
                        .file("file", "pdf".getBytes())
                        .param("reportType", "CBC")
                        .param("reportName", "x".repeat(101))
                        .param("reportDate", "2026-06-20")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.errors[0].field").value("reportName"))
                .andExpect(jsonPath("$.errors[0].message").value("Report name must be at most 100 characters."));
    }
}
