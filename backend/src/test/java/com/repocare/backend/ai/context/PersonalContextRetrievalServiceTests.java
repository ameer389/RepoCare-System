package com.repocare.backend.ai.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.alert.dto.AlertResponse;
import com.repocare.backend.alert.dto.GetAlertsResponse;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.device.DeviceService;
import com.repocare.backend.device.dto.DeviceResponse;
import com.repocare.backend.device.dto.GetDevicesResponse;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.HealthSummaryService;
import com.repocare.backend.healthsummary.dto.AttentionItemResponse;
import com.repocare.backend.healthsummary.dto.BiomarkerHighlightResponse;
import com.repocare.backend.healthsummary.dto.ConnectedDeviceSummaryResponse;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.healthsummary.dto.HealthAlertSummaryResponse;
import com.repocare.backend.healthsummary.dto.ScoreBasisItemResponse;
import com.repocare.backend.insight.InsightLanguage;
import com.repocare.backend.insight.ReportInsightService;
import com.repocare.backend.insight.dto.AbnormalFindingResponse;
import com.repocare.backend.insight.dto.ReportInsightResponse;
import com.repocare.backend.profile.ProfileService;
import com.repocare.backend.profile.dto.GetProfileResponse;
import com.repocare.backend.report.MedicalReportService;
import com.repocare.backend.report.dto.BiomarkerResponse;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorReadingService;
import com.repocare.backend.sensor.dto.GetLatestSensorReadingsResponse;
import com.repocare.backend.sensor.dto.SensorReadingResponse;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class PersonalContextRetrievalServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private final HealthSummaryService healthSummaryService = mock(HealthSummaryService.class);
    private final MedicalReportService medicalReportService = mock(MedicalReportService.class);
    private final ReportInsightService reportInsightService = mock(ReportInsightService.class);
    private final HealthAlertService healthAlertService = mock(HealthAlertService.class);
    private final SensorReadingService sensorReadingService = mock(SensorReadingService.class);
    private final DeviceService deviceService = mock(DeviceService.class);
    private final ProfileService profileService = mock(ProfileService.class);

    private final PersonalContextRetrievalService service = new PersonalContextRetrievalService(
            healthSummaryService,
            medicalReportService,
            reportInsightService,
            healthAlertService,
            sensorReadingService,
            deviceService,
            profileService,
            mock(MedicalReportReadRepository.class));

    @Test
    void retrieveHealthSummaryDelegatesWithAuthenticatedPrincipalAndMapsSafeContext() {
        when(healthSummaryService.getHealthSummary(PRINCIPAL)).thenReturn(new GetHealthSummaryResponse(
                82,
                List.of(),
                "STABLE",
                List.of(),
                "Your recent health data looks stable.",
                "rep-1",
                LocalDate.parse("2026-07-01"),
                List.of(
                        new BiomarkerHighlightResponse(
                                "GLUCOSE", "Glucose", 104.0, "EQ", "mg/dL", "HIGH", "rep-1",
                                LocalDate.parse("2026-07-01")),
                        new BiomarkerHighlightResponse(
                                "EGFR", "eGFR", 60.0, "GT", "mL/min/1.73m2", "NORMAL", "rep-1",
                                LocalDate.parse("2026-07-01")),
                        new BiomarkerHighlightResponse(
                                "HDL_C", "HDL Cholesterol", null, null, "mg/dL", null, "rep-1",
                                LocalDate.parse("2026-07-01"))),
                List.of(new HealthAlertSummaryResponse(
                        "alert-1", "Glucose needs attention", "Review this marker.", "MEDIUM", "MEDICAL_REPORT", "rep-1")),
                List.of(new ConnectedDeviceSummaryResponse(
                        "dev-1", "Oximeter", Instant.parse("2026-07-04T12:00:00Z"), "CONNECTED")),
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse("2026-07-04T12:10:00Z")));

        RetrievedPersonalContext context = service.retrieveHealthSummary(PRINCIPAL);

        assertThat(context.contextType()).isEqualTo(PersonalContextTypes.HEALTH_SUMMARY);
        assertThat(context.contextId()).isEqualTo("healthSummary");
        assertThat(context.status()).isEqualTo(PersonalContextStatus.AVAILABLE);
        HealthSummaryContext payload = (HealthSummaryContext) context.payload();
        assertThat(payload.latestBiomarkers()).extracting("code").containsExactly("GLUCOSE", "EGFR", "HDL_C");
        assertThat(payload.latestBiomarkers().get(0).value()).isEqualTo(104.0);
        // Real Health Summary comparators are propagated as-is; null stays null and is never inferred as EQ.
        assertThat(payload.latestBiomarkers()).extracting(BiomarkerHighlightContext::valueComparator)
                .containsExactly("EQ", "GT", null);
        assertThat(payload.activeAlerts()).extracting("alertId").containsExactly("alert-1");
        assertThat(payload.connectedDevices()).extracting("deviceId").containsExactly("dev-1");
        verify(healthSummaryService).getHealthSummary(PRINCIPAL);
    }

    @Test
    void retrieveHealthSummaryCarriesScoreBasisAndAttentionItems() {
        LocalDate reportDate = LocalDate.parse("2026-06-20");
        when(healthSummaryService.getHealthSummary(PRINCIPAL)).thenReturn(new GetHealthSummaryResponse(
                null,
                List.of(
                        new ScoreBasisItemResponse("BMI", "USED", 100, null, "PROFILE", null, null),
                        new ScoreBasisItemResponse("LIPIDS", "UNAVAILABLE", null, "NO_RECENT_RESULT", null, null, null),
                        new ScoreBasisItemResponse("GLUCOSE", "UNAVAILABLE", null, "RESULT_NOT_SCORABLE",
                                "MEDICAL_REPORT", "rep-1", reportDate)),
                "ATTENTION",
                List.of(
                        new AttentionItemResponse("PROFILE_BMI", null, 1, null, null),
                        new AttentionItemResponse("MEDICAL_REPORT", "BLOOD_GLUCOSE", 1, "rep-1", reportDate)),
                "Summary.",
                "rep-1",
                reportDate,
                List.of(),
                List.of(),
                List.of(),
                null,
                Instant.parse("2026-10-12T09:00:00Z")));

        HealthSummaryContext payload = (HealthSummaryContext) service.retrieveHealthSummary(PRINCIPAL).payload();

        assertThat(payload.healthScore()).isNull();
        assertThat(payload.overallStatus()).isEqualTo("ATTENTION");
        assertThat(payload.scoreBasis()).containsExactly(
                new ScoreBasisItemContext("BMI", "USED", 100, null, "PROFILE", null, null),
                new ScoreBasisItemContext("LIPIDS", "UNAVAILABLE", null, "NO_RECENT_RESULT", null, null, null),
                new ScoreBasisItemContext("GLUCOSE", "UNAVAILABLE", null, "RESULT_NOT_SCORABLE",
                        "MEDICAL_REPORT", "rep-1", reportDate));
        assertThat(payload.attentionItems()).containsExactly(
                new AttentionItemContext("PROFILE_BMI", null, 1, null, null),
                new AttentionItemContext("MEDICAL_REPORT", "BLOOD_GLUCOSE", 1, "rep-1", reportDate));
    }

    @Test
    void healthSummaryContextConvenienceConstructorLeavesNewListsEmpty() {
        HealthSummaryContext context = new HealthSummaryContext(80, "GOOD", "Summary", "rep-1", null,
                List.of(), List.of(), List.of(), null, null);

        assertThat(context.scoreBasis()).isEmpty();
        assertThat(context.attentionItems()).isEmpty();
    }

    @Test
    void retrieveMedicalReportCarriesPanelTypeAndReferenceRule() {
        when(medicalReportService.getReport(PRINCIPAL, "rep-1")).thenReturn(completedReport());

        MedicalReportContext payload = (MedicalReportContext) service.retrieveMedicalReport(PRINCIPAL, "rep-1")
                .payload();

        assertThat(payload.biomarkers()).extracting(
                        MedicalReportBiomarkerContext::panelType, MedicalReportBiomarkerContext::referenceRule)
                .containsExactly(tuple("BLOOD_GLUCOSE", "RANGE"));
    }

    @Test
    void medicalReportBiomarkerConvenienceConstructorsNeverDefaultComparatorToEq() {
        MedicalReportBiomarkerContext withoutComparator =
                new MedicalReportBiomarkerContext("ALT", "ALT", 42.0, "U/L", 1.0, 40.0, "HIGH");
        MedicalReportBiomarkerContext withComparator =
                new MedicalReportBiomarkerContext("ALT", "ALT", 42.0, "GT", "U/L", 1.0, 40.0, "HIGH");

        assertThat(withoutComparator.valueComparator()).isNull();
        assertThat(withoutComparator.panelType()).isNull();
        assertThat(withoutComparator.referenceRule()).isNull();
        assertThat(withComparator.valueComparator()).isEqualTo("GT");
        assertThat(withComparator.panelType()).isNull();
        assertThat(withComparator.referenceRule()).isNull();
    }

    @Test
    void retrieveHealthProfileProducesMinimizedContextWithoutIdentityFields() {
        when(profileService.getProfile(PRINCIPAL)).thenReturn(new GetProfileResponse(
                "uid-123",
                "user@example.com",
                "User Name",
                34,
                "FEMALE",
                165.0,
                62.5,
                List.of("hypertension"),
                List.of("improve sleep"),
                List.of("penicillin"),
                List.of("metformin")));

        RetrievedPersonalContext context = service.retrieveHealthProfile(PRINCIPAL);

        HealthProfileContext payload = (HealthProfileContext) context.payload();
        assertThat(payload.age()).isEqualTo(34);
        assertThat(payload.medications()).containsExactly("metformin");
        assertThat(recordFields(payload.getClass())).doesNotContain("uid", "email", "fullName");
        verify(profileService).getProfile(PRINCIPAL);
    }

    @Test
    void retrieveCompletedOwnedMedicalReportProducesSafeBiomarkerContext() {
        when(medicalReportService.getReport(PRINCIPAL, "rep-1")).thenReturn(completedReport());

        RetrievedPersonalContext context = service.retrieveMedicalReport(PRINCIPAL, "rep-1");

        MedicalReportContext payload = (MedicalReportContext) context.payload();
        assertThat(context.contextType()).isEqualTo(PersonalContextTypes.MEDICAL_REPORT);
        assertThat(payload.status()).isEqualTo("COMPLETED");
        assertThat(payload.biomarkers()).hasSize(1);
        assertThat(payload.biomarkers().get(0).code()).isEqualTo("GLUCOSE_FASTING");
        assertThat(payload.biomarkers().get(0).value()).isNotNull();
        assertThat(payload.biomarkers().get(0).valueComparator()).isEqualTo("GT");
        assertThat(recordFields(payload.getClass())).doesNotContain(
                "uploadedAt", "processedAt", "storagePath", "rawExtractedText", "extractionVersion");
        assertThat(recordFields(payload.biomarkers().get(0).getClass())).doesNotContain(
                "order", "rawValue", "rawReferenceRange");
        verify(medicalReportService).getReport(PRINCIPAL, "rep-1");
    }

    @Test
    void retrieveMedicalReportKeepsMissingComparatorNullInsteadOfInferringEq() {
        when(medicalReportService.getReport(PRINCIPAL, "rep-1")).thenReturn(completedReport(null));

        RetrievedPersonalContext context = service.retrieveMedicalReport(PRINCIPAL, "rep-1");

        MedicalReportContext payload = (MedicalReportContext) context.payload();
        assertThat(payload.biomarkers()).hasSize(1);
        assertThat(payload.biomarkers().get(0).value()).isEqualTo(104.0);
        assertThat(payload.biomarkers().get(0).valueComparator()).isNull();
    }

    @Test
    void retrieveMedicalReportRejectsNonCompletedReports() {
        when(medicalReportService.getReport(PRINCIPAL, "rep-processing")).thenReturn(new GetMedicalReportResponse(
                "rep-processing",
                "Processing report",
                "CBC",
                List.of(),
                "PROCESSING",
                LocalDate.parse("2026-07-01"),
                Instant.parse("2026-07-01T10:00:00Z"),
                null,
                List.of()));

        assertThatThrownBy(() -> service.retrieveMedicalReport(PRINCIPAL, "rep-processing"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Medical report not found.");
    }

    @Test
    void retrieveMedicalReportPreservesExistingNotFoundForMissingOrUnownedReports() {
        when(medicalReportService.getReport(PRINCIPAL, "rep-other"))
                .thenThrow(new ResourceNotFoundException("Medical report not found."));

        assertThatThrownBy(() -> service.retrieveMedicalReport(PRINCIPAL, "rep-other"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Medical report not found.");

        verify(medicalReportService).getReport(PRINCIPAL, "rep-other");
    }

    @Test
    void retrieveReportInsightPreservesOwnershipThroughExistingServiceAndMapsProcessedFields() {
        when(reportInsightService.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH)).thenReturn(new ReportInsightResponse(
                "insight_rep-1",
                "rep-1",
                "en",
                "One biomarker is above reference range.",
                List.of(),
                List.of(new AbnormalFindingResponse("GLUCOSE", "Glucose", "HIGH", "Glucose is elevated.")),
                "Review with your clinician.",
                "Source: MedlinePlus, National Library of Medicine.",
                "RC_INSIGHTS_V1",
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse("2026-07-04T12:00:00Z")));

        RetrievedPersonalContext context = service.retrieveReportInsight(PRINCIPAL, "rep-1");

        ReportInsightContext payload = (ReportInsightContext) context.payload();
        assertThat(payload.reportId()).isEqualTo("rep-1");
        assertThat(payload.abnormalFindings()).extracting("biomarkerCode").containsExactly("GLUCOSE");
        assertThat(recordFields(payload.getClass())).doesNotContain("generatedAt", "updatedAt", "providerResponse", "riskLevel");
        verify(reportInsightService).getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH);
    }

    @Test
    void retrieveHealthAlertsIsUidScopedAndCanRetrieveOneOwnedAlert() {
        when(healthAlertService.getAlerts(PRINCIPAL, null, null, null)).thenReturn(new GetAlertsResponse(List.of(
                alert("alert-1", "UNREAD"),
                alert("alert-2", "READ"))));

        RetrievedPersonalContext allContext = service.retrieveHealthAlerts(PRINCIPAL);
        RetrievedPersonalContext oneContext = service.retrieveHealthAlert(PRINCIPAL, "alert-2");

        assertThat((List<?>) allContext.payload()).hasSize(2);
        HealthAlertContext onePayload = (HealthAlertContext) oneContext.payload();
        assertThat(onePayload.alertId()).isEqualTo("alert-2");
        assertThat(recordFields(onePayload.getClass())).doesNotContain("readAt", "dismissedAt", "updatedAt", "uid");
        verify(healthAlertService, times(2)).getAlerts(PRINCIPAL, null, null, null);
    }

    @Test
    void retrieveLatestSensorReadingsExcludesInvalidReadingsAndInternalFields() {
        when(sensorReadingService.getLatestReadings(PRINCIPAL, null, null))
                .thenReturn(new GetLatestSensorReadingsResponse(List.of(
                        reading("heartRate", "VALID"),
                        reading("glucose", "INVALID"),
                        reading("spo2", "SUSPECT"))));

        RetrievedPersonalContext context = service.retrieveLatestSensorReadings(PRINCIPAL);

        SensorReadingsContext payload = (SensorReadingsContext) context.payload();
        assertThat(payload.readings()).extracting("readingType").containsExactly("heartRate", "spo2");
        assertThat(recordFields(payload.readings().get(0).getClass())).doesNotContain(
                "uid", "deviceId", "readingId", "source", "receivedAt", "syncBatchId");
        verify(sensorReadingService).getLatestReadings(PRINCIPAL, null, null);
    }

    @Test
    void retrieveDeviceIsUidScopedAndExcludesGatewayFields() {
        when(deviceService.getDevice(PRINCIPAL, "dev-1")).thenReturn(device("dev-1"));

        RetrievedPersonalContext context = service.retrieveDevice(PRINCIPAL, "dev-1");

        DeviceContext payload = (DeviceContext) context.payload();
        assertThat(payload.deviceId()).isEqualTo("dev-1");
        assertThat(recordFields(payload.getClass())).doesNotContain("gatewayId", "createdAt", "updatedAt", "uid");
        verify(deviceService).getDevice(PRINCIPAL, "dev-1");
    }

    @Test
    void retrieveDevicesUsesExistingUidScopedDeviceService() {
        when(deviceService.getDevices(PRINCIPAL)).thenReturn(new GetDevicesResponse(List.of(device("dev-1"))));

        RetrievedPersonalContext context = service.retrieveDevices(PRINCIPAL);

        DevicesContext payload = (DevicesContext) context.payload();
        assertThat(payload.devices()).extracting("deviceId").containsExactly("dev-1");
        assertThat(recordFields(payload.devices().get(0).getClass())).doesNotContain("gatewayId");
        verify(deviceService).getDevices(PRINCIPAL);
    }

    @Test
    void retrieveMealAnalysisReturnsUnsupportedWithoutDuplicatingFeatureInfrastructure() {
        RetrievedPersonalContext context = service.retrieveMealAnalysis(PRINCIPAL, "meal-1");

        assertThat(context.contextType()).isEqualTo(PersonalContextTypes.MEAL_ANALYSIS);
        assertThat(context.contextId()).isEqualTo("meal-1");
        assertThat(context.status()).isEqualTo(PersonalContextStatus.UNSUPPORTED);
        assertThat(context.payload()).isNull();
        assertThat(context.unavailableReason()).contains("not implemented yet");
        verifyNoInteractions(
                healthSummaryService,
                medicalReportService,
                reportInsightService,
                healthAlertService,
                sensorReadingService,
                deviceService,
                profileService);
    }

    private GetMedicalReportResponse completedReport() {
        return completedReport("GT");
    }

    private GetMedicalReportResponse completedReport(String valueComparator) {
        return new GetMedicalReportResponse(
                "rep-1",
                "Annual CBC",
                "CBC",
                List.of("BLOOD_GLUCOSE"),
                "COMPLETED",
                LocalDate.parse("2026-07-01"),
                Instant.parse("2026-07-01T10:00:00Z"),
                Instant.parse("2026-07-01T10:05:00Z"),
                List.of(new BiomarkerResponse(
                        "GLUCOSE_FASTING",
                        "Fasting Blood Glucose",
                        "BLOOD_GLUCOSE",
                        104.0,
                        valueComparator,
                        "mg/dL",
                        70.0,
                        99.0,
                        "RANGE",
                        "HIGH",
                        1)));
    }

    private AlertResponse alert(String alertId, String status) {
        return new AlertResponse(
                alertId,
                "ABNORMAL_BIOMARKER",
                "Health alert",
                "Review your latest data.",
                "MEDIUM",
                "MEDICAL_REPORT",
                "rep-1",
                status,
                Instant.parse("2026-07-04T12:00:00Z"),
                null,
                null,
                Instant.parse("2026-07-04T12:05:00Z"));
    }

    private SensorReadingResponse reading(String readingType, String quality) {
        return new SensorReadingResponse(
                "reading-" + readingType,
                "dev-1",
                "Oximeter",
                readingType,
                97.0,
                "percent",
                quality,
                "RASPBERRY_PI_GATEWAY",
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse("2026-07-04T12:00:05Z"),
                "batch-1");
    }

    private DeviceResponse device(String deviceId) {
        return new DeviceResponse(
                deviceId,
                "Oximeter",
                "PULSE_OXIMETER",
                "RASPBERRY_PI_GATEWAY",
                "gateway-1",
                "CONNECTED",
                87,
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse("2026-07-01T09:00:00Z"),
                Instant.parse("2026-07-04T12:05:00Z"));
    }

    private List<String> recordFields(Class<?> recordClass) {
        return Arrays.stream(recordClass.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
    }
}
