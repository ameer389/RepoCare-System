package com.repocare.backend.healthsummary;

import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.cbcThreeFlags;
import static com.repocare.backend.healthsummary.HealthSummaryDocumentFixtures.profile;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.common.time.RepoCareTime;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.AttentionItemDocument;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.BiomarkerHighlightDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.document.HealthAlertSummaryDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ScoreBasisItemDocument;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.firebase.repository.HealthProfileRepository;
import com.repocare.backend.firebase.repository.HealthSummaryReadRepository;
import com.repocare.backend.firebase.repository.HealthSummaryWriteRepository;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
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

/**
 * Serializes Health Summary responses through the real HTTP stack and compares {@code data} with the
 * examples in {@code shared/dto-specs/health-summary/GetHealthSummaryResponse.md}. Comparison uses the
 * compact JSON text, so field order, values, and explicit nulls must all match. Computed snapshots use the
 * system clock, so report dates are relative to today and {@code lastUpdated} is checked separately.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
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

    private static final String OTHER_UID = "uid-other";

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
    private HealthProfileRepository healthProfileRepository;

    @MockitoBean
    private MedicalReportReadRepository medicalReportReadRepository;

    @MockitoBean
    private HealthAlertReadRepository healthAlertReadRepository;

    // Unstubbed, it returns no devices, so the contract examples keep connectedDevices = [] and lastSensorSync = null.
    @MockitoBean
    private DeviceReadRepository deviceReadRepository;

    @MockitoBean
    private HealthSummaryReadRepository healthSummaryReadRepository;

    @MockitoBean
    private HealthSummaryWriteRepository healthSummaryWriteRepository;

    private TransactionalSummaryWriter summaryWrites;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
        when(healthProfileRepository.findByUid("uid-123")).thenReturn(Optional.empty());
        when(medicalReportReadRepository.findByUidOrderByUploadedAtDesc("uid-123")).thenReturn(List.of());
        when(healthAlertReadRepository.findByUid("uid-123")).thenReturn(List.of());
        when(healthSummaryReadRepository.findByUid("uid-123")).thenReturn(Optional.empty());
        summaryWrites = TransactionalSummaryWriter.stub(healthSummaryWriteRepository);
    }

    @Test
    void computedEmptyStateMatchesContractExampleWithLastUpdatedSet() throws Exception {
        Instant before = Instant.now();

        JsonNode body = getHealthSummary();

        assertThat(body.get("success").asBoolean()).isTrue();
        assertThat(body.get("message").asText()).isEqualTo("Health summary retrieved successfully.");
        Instant lastUpdated = Instant.parse(body.get("data").get("lastUpdated").asText());
        assertThat(lastUpdated).isBetween(before, Instant.now());
        assertThat(withoutLastUpdated(body.get("data")))
                .isEqualTo(withoutLastUpdated(objectMapper.readTree(CONTRACT_EMPTY_STATE)));
        assertThat(persisted().lastUpdated()).isEqualTo(lastUpdated);
    }

    @Test
    void computedSnapshotFromDocumentsMatchesContractExampleWithScore() throws Exception {
        LocalDate today = RepoCareTime.today(Clock.systemUTC());
        LocalDate lipidDate = today.minusDays(150);
        LocalDate glucoseDate = today.minusDays(114);
        when(healthProfileRepository.findByUid("uid-123")).thenReturn(Optional.of(profile("uid-123")));
        when(medicalReportReadRepository.findByUidOrderByUploadedAtDesc("uid-123")).thenReturn(List.of(
                HealthSummaryDocumentFixtures.report("uid-123", "rep_123456", "COMPLETED", glucoseDate,
                        uploadedAt(glucoseDate),
                        contractBiomarker("GLUCOSE_FASTING", "Fasting Blood Glucose", DetectedReportType.BLOOD_GLUCOSE,
                                2, 104.0, ValueComparator.EQ, "mg/dL", "HIGH"),
                        contractBiomarker("EGFR", "Estimated Glomerular Filtration Rate", DetectedReportType.KFT,
                                5, 60.0, ValueComparator.GT, "mL/min/1.73m²", "NORMAL")),
                HealthSummaryDocumentFixtures.report("uid-123", "rep_120001", "COMPLETED", lipidDate,
                        uploadedAt(lipidDate),
                        contractBiomarker("TOTAL_CHOLESTEROL", "Total Cholesterol", DetectedReportType.LIPID_PROFILE,
                                1, 180.0, ValueComparator.EQ, "mg/dL", "NORMAL"),
                        contractBiomarker("HDL_C", "HDL Cholesterol", DetectedReportType.LIPID_PROFILE,
                                2, 55.0, ValueComparator.EQ, "mg/dL", "NORMAL"))));
        when(healthAlertReadRepository.findByUid("uid-123")).thenReturn(List.of(new HealthAlertDocument(
                "alert_001", "uid-123", "alert_001", "ABNORMAL_BIOMARKER", "Glucose needs attention",
                "Your glucose value is above the reference range in your latest report.", "MEDIUM",
                "MEDICAL_REPORT", "rep_123456", "UNREAD", Instant.parse("2026-07-03T17:30:00Z"), null, null,
                Instant.parse("2026-07-03T17:30:00Z"))));

        JsonNode body = getHealthSummary();

        String expected = CONTRACT_SUMMARY_WITH_SCORE
                .replace("2026-05-15", lipidDate.toString())
                .replace("2026-06-20", glucoseDate.toString());
        assertThat(withoutLastUpdated(body.get("data")))
                .isEqualTo(withoutLastUpdated(objectMapper.readTree(expected)));
        assertThat(persisted().scoreHistory()).containsExactly(
                new ScoreHistoryItemDocument(today, 87, "REPOCARE_HS_V1"));
    }

    @Test
    void persistFailureReturnsStoredSnapshotExactlyAndLogsWarnWithUid(CapturedOutput output) throws Exception {
        doThrow(new FirestorePersistenceException("Failed to write health summary."))
                .when(healthSummaryWriteRepository).replaceMergingScoreHistory(any(), any());
        when(healthSummaryReadRepository.findByUid("uid-123")).thenReturn(Optional.of(contractSnapshot()));

        JsonNode body = getHealthSummary();

        assertThat(body.get("data").toString())
                .isEqualTo(objectMapper.readTree(CONTRACT_SUMMARY_WITH_SCORE).toString());
        assertThat(output.getOut()).containsPattern("WARN .*,uid-123\\] .*Health Summary rebuild failed; "
                + "returning last persisted snapshot\\. "
                + "exception=com\\.repocare\\.backend\\.firebase\\.FirestorePersistenceException origin=\\S+:\\d+");
        assertThat(output.getAll()).doesNotContain("Failed to write health summary.");
    }

    @Test
    void anotherUsersDataIsNeverRead() throws Exception {
        when(healthProfileRepository.findByUid(OTHER_UID)).thenReturn(Optional.of(profile(OTHER_UID)));
        when(medicalReportReadRepository.findByUidOrderByUploadedAtDesc(OTHER_UID)).thenReturn(List.of(
                cbcThreeFlags(OTHER_UID, "rep-other", LocalDate.now(), Instant.now())));

        JsonNode body = getHealthSummary();

        assertThat(body.get("data").get("overallStatus").asText()).isEqualTo("INCOMPLETE");
        assertThat(body.get("data").get("latestReportId").isNull()).isTrue();
        verify(healthProfileRepository, never()).findByUid(OTHER_UID);
        verify(medicalReportReadRepository, never()).findByUidOrderByUploadedAtDesc(OTHER_UID);
        verify(healthAlertReadRepository, never()).findByUid(OTHER_UID);
        verify(healthSummaryReadRepository, never()).findByUid(OTHER_UID);
        assertThat(persisted().uid()).isEqualTo("uid-123");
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

    private HealthSummaryDocument persisted() {
        verify(healthSummaryWriteRepository).replaceMergingScoreHistory(any(), any());
        return summaryWrites.written.get(0);
    }

    private static String withoutLastUpdated(JsonNode data) {
        ObjectNode copy = data.deepCopy();
        copy.remove("lastUpdated");
        return copy.toString();
    }

    private static Instant uploadedAt(LocalDate reportDate) {
        return reportDate.atStartOfDay(RepoCareTime.BUSINESS_ZONE).toInstant().plusSeconds(36_000);
    }

    private static BiomarkerDocument contractBiomarker(String code, String displayName, DetectedReportType panel,
            int order, double value, ValueComparator comparator, String unit, String flag) {
        return new BiomarkerDocument(code, displayName, panel, value, comparator, unit, null, null,
                ReferenceRule.RANGE, ReferenceSource.REPORT, null, flag, order);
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
