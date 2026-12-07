package com.repocare.backend.glucose.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** HTTP boundary of {@code GET /api/v1/glucose/analytics}: the real service over MOCKED repositories. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class GlucoseAnalyticsHttpBoundaryTests {

    private static final String PATH = "/api/v1/glucose/analytics";
    private static final String COMPARE = "/api/v1/glucose/analytics/compare";
    private static final String TOKEN = "Bearer valid-token";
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
    private GlucoseSourceRepository sources;

    @MockitoBean
    private GlucoseRecordRepository records;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
        when(sources.findAll(anyString())).thenReturn(List.of());
    }

    @Test
    void analyticsRequiresAFirebaseToken() throws Exception {
        mockMvc.perform(get(PATH).param("timeZone", "Asia/Riyadh")).andExpect(status().isUnauthorized());
        verifyNoInteractions(sources, records);
    }

    @Test
    void analyticsUsesOnlyTheAuthenticatedUserAndIsNeverCached(CapturedOutput output) throws Exception {
        mockMvc.perform(get(PATH).param("timeZone", "Asia/Riyadh").param("days", "30").param("uid", "someone-else")
                        .header("Authorization", TOKEN))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.methodologyVersion").value("glucose-analytics-1"))
                .andExpect(jsonPath("$.data.period.days").value(30))
                .andExpect(jsonPath("$.data.period.timeZone").value("Asia/Riyadh"))
                .andExpect(jsonPath("$.data.period.startDate").isString())
                .andExpect(jsonPath("$.data.sufficiency.status").value("NO_DATA"))
                .andExpect(jsonPath("$.data.metrics.gmiPercent").doesNotExist())
                .andExpect(jsonPath("$.data.metrics.ranges.length()").value(5))
                .andExpect(jsonPath("$.data.metrics.ranges[0].upperMgDl").value(54.0))
                .andExpect(jsonPath("$.data.metrics.ranges[0].upperInclusive").value(false))
                .andExpect(jsonPath("$.data.treatments.insulinComplete").value(false))
                .andExpect(jsonPath("$.data.methodology.references[0]").value("doi:10.2337/dci19-0028"));
        verify(sources).findAll("uid-123");
        verify(sources, never()).findAll("someone-else");
        // Query values are never logged (the request log has the path only).
        assertThat(output.getAll()).doesNotContain("someone-else").doesNotContain("Asia/Riyadh");
    }

    @Test
    void invalidParametersAreRejectedWithACodeBeforeAnyRead() throws Exception {
        expectCode(get(PATH), "INVALID_TIME_ZONE");
        expectCode(get(PATH).param("timeZone", "+03:00"), "INVALID_TIME_ZONE");
        expectCode(get(PATH).param("timeZone", "Asia/Riyadh").param("days", "abc"), "INVALID_PRESET");
        expectCode(get(PATH).param("timeZone", "Asia/Riyadh").param("days", "90"), "INVALID_PRESET");
        expectCode(get(PATH).param("timeZone", "Asia/Riyadh").param("startDate", "2026-11-01")
                .param("endDate", "not-a-date"), "INVALID_RANGE");
        expectCode(get(PATH).param("timeZone", "Asia/Riyadh").param("startDate", "2026-10-01")
                .param("endDate", "2026-11-30"), "INVALID_RANGE");
        expectCode(get(PATH).param("timeZone", "Asia/Riyadh").param("source", "OTHER"), "INVALID_SOURCE");
        verify(records, never()).findReadings(anyString(), any(), any(), any());
    }

    @Test
    void comparisonRequiresAFirebaseToken() throws Exception {
        mockMvc.perform(get(COMPARE).param("timeZone", "Asia/Riyadh")).andExpect(status().isUnauthorized());
        verifyNoInteractions(sources, records);
    }

    @Test
    void comparisonUsesOnlyTheAuthenticatedUserAndIsNeverCached(CapturedOutput output) throws Exception {
        mockMvc.perform(get(COMPARE).param("timeZone", "Asia/Riyadh").param("days", "14")
                        .param("uid", "someone-else").header("Authorization", TOKEN))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.mode").value("AUTOMATIC"))
                .andExpect(jsonPath("$.data.days").value(14))
                .andExpect(jsonPath("$.data.status").value("NO_COMMON_SOURCE"))
                .andExpect(jsonPath("$.data.a.period.days").value(14))
                .andExpect(jsonPath("$.data.b.period.anchor").value("PRECEDING"))
                .andExpect(jsonPath("$.data.a.metrics").doesNotExist())
                .andExpect(jsonPath("$.data.deltas").doesNotExist())
                .andExpect(jsonPath("$.data.rules.similarTirPp").value(1.0));
        verify(sources).findAll("uid-123");
        verify(sources, never()).findAll("someone-else");
        assertThat(output.getAll()).doesNotContain("someone-else").doesNotContain("Asia/Riyadh");
    }

    @Test
    void customComparisonParametersAreValidatedBeforeAnyRead() throws Exception {
        expectCode(get(COMPARE), "INVALID_TIME_ZONE");
        expectCode(get(COMPARE).param("timeZone", "Asia/Riyadh").param("days", "10"), "INVALID_PRESET");
        expectCode(get(COMPARE).param("timeZone", "Asia/Riyadh").param("aStartDate", "2026-11-01"),
                "INVALID_RANGE");
        expectCode(get(COMPARE).param("timeZone", "Asia/Riyadh").param("aStartDate", "2026-11-01")
                .param("bStartDate", "nope"), "INVALID_RANGE");
        expectCode(get(COMPARE).param("timeZone", "Asia/Riyadh").param("aStartDate", "2026-01-01")
                .param("bStartDate", "2026-01-04"), "PERIODS_OVERLAP");
        expectCode(get(COMPARE).param("timeZone", "Asia/Riyadh").param("aStartDate", "2999-01-01")
                .param("bStartDate", "2026-01-01"), "PERIOD_IN_FUTURE");
        expectCode(get(COMPARE).param("timeZone", "Asia/Riyadh").param("sourceId", "site-1"), "INVALID_SOURCE");
        verifyNoInteractions(records);
    }

    private void expectCode(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            String code) throws Exception {
        mockMvc.perform(request.header("Authorization", TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errors[0].field").value("glucose"))
                .andExpect(jsonPath("$.errors[0].message").value(code));
    }
}
