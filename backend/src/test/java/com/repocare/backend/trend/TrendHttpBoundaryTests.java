package com.repocare.backend.trend;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import com.repocare.backend.trend.dto.GetTrendsResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TrendHttpBoundaryTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final GetTrendsResponse EMPTY_RESPONSE =
            new GetTrendsResponse(List.of(), List.of(), null, Instant.parse("2026-09-19T10:00:00Z"));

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
    private TrendService trendService;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
    }

    @Test
    void requestWithoutAuthenticationReturnsUnauthorizedAndDoesNotReachService() throws Exception {
        mockMvc.perform(get("/api/v1/trends"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required."));

        verifyNoInteractions(trendService);
    }

    @Test
    void bindsAuthenticatedPrincipalCategoryDatesAndLimit() throws Exception {
        LocalDate from = LocalDate.of(2026, 1, 1);
        LocalDate to = LocalDate.of(2026, 6, 30);
        when(trendService.getTrends(PRINCIPAL, "BIOMARKER", from, to, 10)).thenReturn(EMPTY_RESPONSE);

        mockMvc.perform(get("/api/v1/trends")
                        .param("category", "BIOMARKER")
                        .param("from", "2026-01-01")
                        .param("to", "2026-06-30")
                        .param("limit", "10")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("No trend data is available yet."))
                .andExpect(jsonPath("$.data.biomarkerTrends").isArray())
                .andExpect(jsonPath("$.data.sensorTrends").isArray())
                .andExpect(jsonPath("$.data.healthScoreTrend", nullValue()))
                .andExpect(jsonPath("$.data.generatedAt").value("2026-09-19T10:00:00Z"));

        verify(trendService).getTrends(PRINCIPAL, "BIOMARKER", from, to, 10);
    }

    @Test
    void invalidCategoryReturnsBadRequest() throws Exception {
        when(trendService.getTrends(PRINCIPAL, "OTHER", null, null, null))
                .thenThrow(new TrendValidationException("category", "Invalid trend category."));

        mockMvc.perform(get("/api/v1/trends")
                        .param("category", "OTHER")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.errors[0].field").value("category"));
    }

    @Test
    void reversedDateRangeReturnsBadRequest() throws Exception {
        LocalDate from = LocalDate.of(2026, 2, 1);
        LocalDate to = LocalDate.of(2026, 1, 1);
        when(trendService.getTrends(PRINCIPAL, null, from, to, null))
                .thenThrow(new TrendValidationException("from", "From date must be on or before to date."));

        mockMvc.perform(get("/api/v1/trends")
                        .param("from", "2026-02-01")
                        .param("to", "2026-01-01")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("from"));
    }

    @Test
    void zeroAndNegativeLimitsReturnBadRequest() throws Exception {
        when(trendService.getTrends(PRINCIPAL, null, null, null, 0))
                .thenThrow(new TrendValidationException("limit", "Limit must be greater than zero."));
        when(trendService.getTrends(PRINCIPAL, null, null, null, -1))
                .thenThrow(new TrendValidationException("limit", "Limit must be greater than zero."));

        for (String limit : List.of("0", "-1")) {
            mockMvc.perform(get("/api/v1/trends")
                            .param("limit", limit)
                            .header("Authorization", "Bearer valid-token"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("limit"));
        }
    }

    @Test
    void malformedDateReturnsBadRequestAtHttpBoundary() throws Exception {
        mockMvc.perform(get("/api/v1/trends")
                        .param("from", "19-09-2026")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.errors[0].field").value("from"));

        verifyNoInteractions(trendService);
    }

    @Test
    void malformedLimitReturnsBadRequestAtHttpBoundary() throws Exception {
        mockMvc.perform(get("/api/v1/trends")
                        .param("limit", "many")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("limit"));
    }
}
