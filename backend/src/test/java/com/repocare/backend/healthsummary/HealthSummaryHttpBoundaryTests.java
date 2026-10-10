package com.repocare.backend.healthsummary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.document.AttentionItemDocument;
import com.repocare.backend.firebase.document.BiomarkerHighlightDocument;
import com.repocare.backend.firebase.document.HealthAlertSummaryDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.ScoreBasisItemDocument;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.HealthSummaryReadRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Serializes Health Summary responses through the real HTTP stack and compares {@code data} with the
 * examples in {@code shared/dto-specs/health-summary/GetHealthSummaryResponse.md}. Comparison uses the
 * compact JSON text, so field order, values, and explicit nulls must all match.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HealthSummaryHttpBoundaryTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private static final String CONTRACT_EMPTY_STATE = """
            {
              "healthScore": null,
              "scoreBasis": [
                {
                  "component": "BMI",
                  "status": "UNAVAILABLE",
                  "points": null,
                  "reason": "MISSING_PROFILE_DATA",
                  "sourceType": null,
                  "sourceReportId": null,
                  "reportDate": null
                },
                {
                  "component": "LIPIDS",
                  "status": "UNAVAILABLE",
                  "points": null,
                  "reason": "MISSING_PROFILE_DATA",
                  "sourceType": null,
                  "sourceReportId": null,
                  "reportDate": null
                },
                {
                  "component": "GLUCOSE",
                  "status": "UNAVAILABLE",
                  "points": null,
                  "reason": "MISSING_PROFILE_DATA",
                  "sourceType": null,
                  "sourceReportId": null,
                  "reportDate": null
                }
              ],
              "overallStatus": "INCOMPLETE",
              "attentionItems": [],
              "latestSummary": "Not enough recent health data is available yet to generate a complete health summary. Add your age, height, and weight to your profile to calculate your Heart Health Score.",
              "latestReportId": null,
              "latestReportDate": null,
              "latestBiomarkers": [],
              "activeAlerts": [],
              "connectedDevices": [],
              "lastSensorSync": null,
              "lastUpdated": null
            }
            """;

    private static final String CONTRACT_SUMMARY_WITH_SCORE = """
            {
              "healthScore": 87,
              "scoreBasis": [
                {
                  "component": "BMI",
                  "status": "USED",
                  "points": 100,
                  "reason": null,
                  "sourceType": "PROFILE",
                  "sourceReportId": null,
                  "reportDate": null
                },
                {
                  "component": "LIPIDS",
                  "status": "USED",
                  "points": 100,
                  "reason": null,
                  "sourceType": "MEDICAL_REPORT",
                  "sourceReportId": "rep_120001",
                  "reportDate": "2026-05-15"
                },
                {
                  "component": "GLUCOSE",
                  "status": "USED",
                  "points": 60,
                  "reason": null,
                  "sourceType": "MEDICAL_REPORT",
                  "sourceReportId": "rep_123456",
                  "reportDate": "2026-06-20"
                }
              ],
              "overallStatus": "ATTENTION",
              "attentionItems": [
                {
                  "type": "MEDICAL_REPORT",
                  "panel": "BLOOD_GLUCOSE",
                  "count": 1,
                  "sourceReportId": "rep_123456",
                  "reportDate": "2026-06-20"
                }
              ],
              "latestSummary": "Your estimated Heart Health Score is 87/100. 1 result in your blood glucose tests may need attention.",
              "latestReportId": "rep_123456",
              "latestReportDate": "2026-06-20",
              "latestBiomarkers": [
                {
                  "code": "GLUCOSE_FASTING",
                  "displayName": "Fasting Blood Glucose",
                  "value": 104.0,
                  "valueComparator": "EQ",
                  "unit": "mg/dL",
                  "flag": "HIGH",
                  "sourceReportId": "rep_123456",
                  "reportDate": "2026-06-20"
                },
                {
                  "code": "EGFR",
                  "displayName": "Estimated Glomerular Filtration Rate",
                  "value": 60.0,
                  "valueComparator": "GT",
                  "unit": "mL/min/1.73m²",
                  "flag": "NORMAL",
                  "sourceReportId": "rep_123456",
                  "reportDate": "2026-06-20"
                }
              ],
              "activeAlerts": [
                {
                  "alertId": "alert_001",
                  "title": "Glucose needs attention",
                  "message": "Your glucose value is above the reference range in your latest report.",
                  "severity": "MEDIUM",
                  "sourceType": "MEDICAL_REPORT",
                  "sourceId": "rep_123456"
                }
              ],
              "connectedDevices": [],
              "lastSensorSync": null,
              "lastUpdated": "2026-07-03T17:30:00Z"
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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

    @MockitoBean
    private HealthSummaryReadRepository healthSummaryReadRepository;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
    }

    @Test
    void emptyStateMatchesContractExampleExactly() throws Exception {
        when(healthSummaryReadRepository.findByUid("uid-123")).thenReturn(Optional.empty());

        JsonNode body = getHealthSummary();

        assertThat(body.get("success").asBoolean()).isTrue();
        assertThat(body.get("message").asText()).isEqualTo("Health summary retrieved successfully.");
        assertThat(body.get("data").toString()).isEqualTo(objectMapper.readTree(CONTRACT_EMPTY_STATE).toString());
        verify(healthSummaryReadRepository).findByUid("uid-123");
    }

    @Test
    void storedSnapshotSerializesInContractFieldOrderWithNullsPresent() throws Exception {
        when(healthSummaryReadRepository.findByUid("uid-123")).thenReturn(Optional.of(contractSnapshot()));

        JsonNode body = getHealthSummary();

        assertThat(body.get("data").toString())
                .isEqualTo(objectMapper.readTree(CONTRACT_SUMMARY_WITH_SCORE).toString());
    }

    private JsonNode getHealthSummary() throws Exception {
        String content = mockMvc.perform(get("/api/v1/health-summary")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return objectMapper.readTree(content);
    }

    private HealthSummaryDocument contractSnapshot() {
        LocalDate reportDate = LocalDate.parse("2026-06-20");
        return new HealthSummaryDocument(
                "uid-123",
                "uid-123",
                87,
                List.of(
                        new ScoreBasisItemDocument("BMI", "USED", 100, null, "PROFILE", null, null),
                        new ScoreBasisItemDocument("LIPIDS", "USED", 100, null, "MEDICAL_REPORT", "rep_120001",
                                LocalDate.parse("2026-05-15")),
                        new ScoreBasisItemDocument("GLUCOSE", "USED", 60, null, "MEDICAL_REPORT", "rep_123456",
                                reportDate)),
                "ATTENTION",
                List.of(new AttentionItemDocument("MEDICAL_REPORT", "BLOOD_GLUCOSE", 1, "rep_123456", reportDate)),
                "Your estimated Heart Health Score is 87/100. 1 result in your blood glucose tests may need attention.",
                "rep_123456",
                reportDate,
                List.of(
                        new BiomarkerHighlightDocument("GLUCOSE_FASTING", "Fasting Blood Glucose", 104.0,
                                ValueComparator.EQ, "mg/dL", "HIGH", "rep_123456", reportDate),
                        new BiomarkerHighlightDocument("EGFR", "Estimated Glomerular Filtration Rate", 60.0,
                                ValueComparator.GT, "mL/min/1.73m²", "NORMAL", "rep_123456", reportDate)),
                List.of(new HealthAlertSummaryDocument(
                        "alert_001",
                        "Glucose needs attention",
                        "Your glucose value is above the reference range in your latest report.",
                        "MEDIUM",
                        "MEDICAL_REPORT",
                        "rep_123456")),
                List.of(),
                null,
                List.of(new ScoreHistoryItemDocument(LocalDate.parse("2026-07-03"), 87, "REPOCARE_HS_V1")),
                Instant.parse("2026-07-03T17:30:00Z"));
    }
}
