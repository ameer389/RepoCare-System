package com.repocare.backend.insight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ReportExpectationType;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Report insight responses through the real HTTP stack: JSON shape from shared/api-contracts/report-insights.md,
 * Accept-Language selection, unchanged 404s, and no Firestore access beyond the mocked report read.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReportInsightHttpBoundaryTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final List<String> CONTRACT_FIELDS = List.of("insightId", "reportId", "language", "summary",
            "biomarkerExplanations", "abnormalFindings", "recommendedFollowUp", "sourceAttribution",
            "knowledgeVersion", "generatedAt", "updatedAt");

    @Autowired
    private MockMvc mockMvc;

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

    @MockitoBean
    private MedicalReportReadRepository medicalReportReadRepository;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
    }

    @Test
    void responseMatchesTheContractShapeWithoutRiskLevelAndWithoutFirestoreAccess() throws Exception {
        stubReport("COMPLETED", biomarker("HGB", 1, "NORMAL"), biomarker("WBC", 7, "NORMAL"));

        String content = mockMvc.perform(insight("rep-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Report insight retrieved successfully."))
                .andExpect(jsonPath("$.data.riskLevel").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        JsonNode data = objectMapper.readTree(content).get("data");
        List<String> fields = new ArrayList<>();
        data.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyElementsOf(CONTRACT_FIELDS);
        assertThat(data.get("insightId").asText()).isEqualTo("insight_rep-1");
        assertThat(data.get("recommendedFollowUp").isNull()).isTrue();
        assertThat(data.get("abnormalFindings").isEmpty()).isTrue();
        assertThat(data.get("generatedAt")).isEqualTo(data.get("updatedAt"));
        assertThat(data.get("biomarkerExplanations").get(0).has("flag")).isTrue();
        verify(medicalReportReadRepository).findByUidAndReportId("uid-123", "rep-1");
        verifyNoInteractions(firestore);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "<none>, en",
            "en, en",
            "ar, ar",
            "ar-SA, ar",
            "'en;q=0.9, ar;q=0.8', en",
            "'ar;q=0.8, en;q=0.5', ar",
            ";;;, en"
    }, nullValues = "<none>")
    void languageFollowsAcceptLanguage(String header, String language) throws Exception {
        stubReport("COMPLETED", biomarker("HGB", 1, "LOW"));
        MockHttpServletRequestBuilder request = insight("rep-1");
        if (header != null) {
            request.header("Accept-Language", header);
        }

        String content = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.language").value(language))
                .andReturn().getResponse().getContentAsString();

        String summary = objectMapper.readTree(content).at("/data/summary").asText();
        assertThat(summary).startsWith(language.equals("ar") ? "في هذا التقرير" : "This report has");
    }

    @Test
    void unknownOrOtherUsersReportKeepsTheUnchanged404() throws Exception {
        when(medicalReportReadRepository.findByUidAndReportId("uid-123", "rep-other")).thenReturn(Optional.empty());

        mockMvc.perform(insight("rep-other"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Medical report not found."));
        verify(medicalReportReadRepository).findByUidAndReportId("uid-123", "rep-other");
        verifyNoInteractions(firestore);
    }

    @ParameterizedTest
    @CsvSource({"PROCESSING", "UNSUPPORTED", "FAILED"})
    void reportThatIsNotCompletedKeepsTheUnchanged404(String reportStatus) throws Exception {
        stubReport(reportStatus, biomarker("HGB", 1, "LOW"));

        mockMvc.perform(insight("rep-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Report insight is not available for this report."));
        verifyNoInteractions(firestore);
    }

    @Test
    void completedReportWithoutMeasuredValuesReturnsTheNotAvailable404() throws Exception {
        stubReport("COMPLETED", new BiomarkerDocument("HGB", "HGB name", DetectedReportType.CBC, null, null, "unit",
                null, null, ReferenceRule.NONE, ReferenceSource.NONE, null, null, 1));

        mockMvc.perform(insight("rep-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Report insight is not available for this report."));
        verifyNoInteractions(firestore);
    }

    private MockHttpServletRequestBuilder insight(String reportId) {
        return get("/api/v1/reports/{reportId}/insight", reportId).header("Authorization", "Bearer valid-token");
    }

    private void stubReport(String reportStatus, BiomarkerDocument... biomarkers) {
        when(medicalReportReadRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.of(
                new MedicalReportDocument("doc", "uid-123", "rep-1", "CBC", ReportExpectationType.CBC,
                        List.of(DetectedReportType.CBC), reportStatus, LocalDate.parse("2026-06-20"),
                        Instant.parse("2026-06-20T13:25:11Z"), null, null, null, null, null, null, null, null, null,
                        null, List.of(biomarkers), Instant.parse("2026-06-20T13:25:11Z"),
                        Instant.parse("2026-06-20T13:25:11Z"))));
    }

    private static BiomarkerDocument biomarker(String code, int order, String flag) {
        return new BiomarkerDocument(code, code + " name", DetectedReportType.CBC, 10.0, ValueComparator.EQ, "unit",
                1.0, 20.0, ReferenceRule.RANGE, ReferenceSource.REPORT, "1 - 20", flag, order);
    }
}
