package com.repocare.backend.ai.context;

import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.alert.dto.AlertResponse;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.device.DeviceService;
import com.repocare.backend.device.dto.DeviceResponse;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.HealthSummaryService;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import com.repocare.backend.healthsummary.evidence.EvidenceReports;
import com.repocare.backend.insight.InsightLanguage;
import com.repocare.backend.insight.ReportInsightService;
import com.repocare.backend.insight.dto.ReportInsightResponse;
import com.repocare.backend.profile.ProfileService;
import com.repocare.backend.profile.dto.GetProfileResponse;
import com.repocare.backend.report.MedicalReportService;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorReadingService;
import com.repocare.backend.sensor.dto.SensorReadingResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class PersonalContextRetrievalService {

    private static final String HEALTH_SUMMARY_CONTEXT_ID = "healthSummary";
    private static final String LATEST_SENSOR_CONTEXT_ID = "latestSensorReadings";
    private static final String DEVICES_CONTEXT_ID = "devices";
    private static final String PROFILE_CONTEXT_ID = "profile";
    private static final String COMPLETED_REPORT_STATUS = "COMPLETED";
    private static final String INVALID_READING_QUALITY = "INVALID";
    private static final String VALID_READING_QUALITY = "VALID";
    private static final String MEDICAL_REPORT_SOURCE = "MEDICAL_REPORT";
    /** Band reading types chat may show, in display order; other sensor types are never projected. */
    public static final List<String> BAND_READING_TYPES = List.of("heartRate", "spo2", "bodyTemperature");
    // Enough history to step past a run of unreliable readings to the newest VALID one.
    private static final int BAND_READINGS_PER_TYPE = 20;

    private final HealthSummaryService healthSummaryService;
    private final MedicalReportService medicalReportService;
    private final ReportInsightService reportInsightService;
    private final HealthAlertService healthAlertService;
    private final SensorReadingService sensorReadingService;
    private final DeviceService deviceService;
    private final ProfileService profileService;
    private final MedicalReportReadRepository medicalReportReadRepository;

    public PersonalContextRetrievalService(
            HealthSummaryService healthSummaryService,
            MedicalReportService medicalReportService,
            ReportInsightService reportInsightService,
            HealthAlertService healthAlertService,
            SensorReadingService sensorReadingService,
            DeviceService deviceService,
            ProfileService profileService,
            MedicalReportReadRepository medicalReportReadRepository
    ) {
        this.healthSummaryService = healthSummaryService;
        this.medicalReportService = medicalReportService;
        this.reportInsightService = reportInsightService;
        this.healthAlertService = healthAlertService;
        this.sensorReadingService = sensorReadingService;
        this.deviceService = deviceService;
        this.profileService = profileService;
        this.medicalReportReadRepository = medicalReportReadRepository;
    }

    public RetrievedPersonalContext retrieveLatestMedicalReport(AuthenticatedFirebasePrincipal principal) {
        // Fresh UID-scoped reads only: never rebuild or use a cached Health Summary pointer.
        String reportId = medicalReportReadRepository.findByUidOrderByUploadedAtDesc(principal.uid()).stream()
                .filter(report -> principal.uid().equals(report.uid()))
                .filter(report -> EvidenceReports.COMPLETED.equals(report.status()))
                .map(report -> new EvidenceReport(report.reportId(), report.status(), report.reportDate(),
                        report.uploadedAt(), report.processedAt(), List.of()))
                .min(EvidenceReports.ORDER)
                .map(EvidenceReport::reportId)
                .filter(id -> !id.isBlank())
                .orElseThrow(() -> new ResourceNotFoundException("Medical report not found."));
        // Revalidate ownership and COMPLETED status; deletion/invalidation must not select an older report.
        return retrieveMedicalReport(principal, reportId);
    }

    public RetrievedPersonalContext retrieveHealthSummary(AuthenticatedFirebasePrincipal principal) {
        GetHealthSummaryResponse summary = healthSummaryService.getHealthSummary(principal);
        return RetrievedPersonalContext.available(
                PersonalContextTypes.HEALTH_SUMMARY,
                HEALTH_SUMMARY_CONTEXT_ID,
                "Current health summary",
                new HealthSummaryContext(
                        summary.healthScore(),
                        emptyIfNull(summary.scoreBasis()).stream()
                                .map(item -> new ScoreBasisItemContext(
                                        item.component(),
                                        item.status(),
                                        item.points(),
                                        item.reason(),
                                        item.sourceType(),
                                        item.sourceReportId(),
                                        item.reportDate()))
                                .toList(),
                        summary.overallStatus(),
                        emptyIfNull(summary.attentionItems()).stream()
                                .map(item -> new AttentionItemContext(
                                        item.type(),
                                        item.panel(),
                                        item.count(),
                                        item.sourceReportId(),
                                        item.reportDate()))
                                .toList(),
                        summary.latestSummary(),
                        summary.latestReportId(),
                        summary.latestReportDate(),
                        emptyIfNull(summary.latestBiomarkers()).stream()
                                .map(biomarker -> new BiomarkerHighlightContext(
                                        biomarker.code(),
                                        biomarker.displayName(),
                                        biomarker.value(),
                                        biomarker.valueComparator(),
                                        biomarker.unit(),
                                        biomarker.flag(),
                                        biomarker.sourceReportId(),
                                        biomarker.reportDate()))
                                .toList(),
                        emptyIfNull(summary.activeAlerts()).stream()
                                .map(alert -> new HealthAlertContext(
                                        alert.alertId(),
                                        alert.title(),
                                        alert.message(),
                                        alert.severity(),
                                        alert.sourceType(),
                                        alert.sourceId(),
                                        null,
                                        null))
                                .toList(),
                        emptyIfNull(summary.connectedDevices()).stream()
                                .map(device -> new DeviceSummaryContext(
                                        device.deviceId(),
                                        device.deviceName(),
                                        device.lastSyncAt(),
                                        device.status()))
                                .toList(),
                        summary.lastSensorSync(),
                        summary.lastUpdated()));
    }

    public RetrievedPersonalContext retrieveMedicalReport(
            AuthenticatedFirebasePrincipal principal,
            String reportId
    ) {
        GetMedicalReportResponse report = medicalReportService.getReport(principal, reportId);
        if (!COMPLETED_REPORT_STATUS.equals(report.status())) {
            throw new ResourceNotFoundException("Medical report not found.");
        }

        return RetrievedPersonalContext.available(
                PersonalContextTypes.MEDICAL_REPORT,
                report.reportId(),
                report.reportName(),
                new MedicalReportContext(
                        report.reportId(),
                        report.reportName(),
                        report.reportType(),
                        report.status(),
                        report.reportDate(),
                        emptyIfNull(report.biomarkers()).stream()
                                .map(biomarker -> new MedicalReportBiomarkerContext(
                                        biomarker.code(),
                                        biomarker.displayName(),
                                        biomarker.panelType(),
                                        biomarker.value(),
                                        biomarker.valueComparator(),
                                        biomarker.unit(),
                                        biomarker.referenceMin(),
                                        biomarker.referenceMax(),
                                        biomarker.referenceRule(),
                                        biomarker.flag()))
                                .toList()));
    }

    public RetrievedPersonalContext retrieveReportInsight(
            AuthenticatedFirebasePrincipal principal,
            String reportId
    ) {
        ReportInsightResponse insight = reportInsightService.getInsight(principal, reportId, InsightLanguage.ENGLISH);
        return RetrievedPersonalContext.available(
                PersonalContextTypes.REPORT_INSIGHT,
                insight.reportId(),
                "Report insight",
                new ReportInsightContext(
                        insight.reportId(),
                        insight.summary(),
                        emptyIfNull(insight.abnormalFindings()).stream()
                                .map(finding -> new AbnormalFindingContext(
                                        finding.biomarkerCode(),
                                        finding.displayName(),
                                        finding.flag(),
                                        finding.message()))
                                .toList(),
                        insight.recommendedFollowUp()));
    }

    public RetrievedPersonalContext retrieveHealthAlerts(AuthenticatedFirebasePrincipal principal) {
        List<AlertResponse> owned = healthAlertService.getAlerts(principal, null, null, null).alerts();
        Map<String, LocalDate> reportDates = linkedReportDates(principal, owned);
        List<HealthAlertContext> alerts = owned.stream()
                .map(alert -> toHealthAlertContext(alert, reportDates))
                .toList();
        return RetrievedPersonalContext.available(
                PersonalContextTypes.HEALTH_ALERT,
                "healthAlerts",
                "Active health alerts",
                alerts);
    }

    public RetrievedPersonalContext retrieveHealthAlert(
            AuthenticatedFirebasePrincipal principal,
            String alertId
    ) {
        HealthAlertContext alert = healthAlertService.getAlerts(principal, null, null, null).alerts().stream()
                .filter(candidate -> alertId.equals(candidate.alertId()))
                .findFirst()
                .map(found -> toHealthAlertContext(found, linkedReportDates(principal, List.of(found))))
                .orElseThrow(() -> new ResourceNotFoundException("Health alert not found."));
        return RetrievedPersonalContext.available(
                PersonalContextTypes.HEALTH_ALERT,
                alert.alertId(),
                alert.title(),
                alert);
    }

    public RetrievedPersonalContext retrieveLatestSensorReadings(AuthenticatedFirebasePrincipal principal) {
        return retrieveLatestSensorReadings(principal, null, null);
    }

    public RetrievedPersonalContext retrieveLatestSensorReadings(
            AuthenticatedFirebasePrincipal principal,
            String deviceId,
            String readingType
    ) {
        List<SensorReadingContext> readings = sensorReadingService
                .getLatestReadings(principal, deviceId, readingType)
                .latestReadings()
                .stream()
                .filter(this::isUsableReading)
                .map(reading -> new SensorReadingContext(
                        reading.readingType(),
                        reading.value(),
                        reading.unit(),
                        reading.quality(),
                        reading.deviceName(),
                        reading.recordedAt()))
                .toList();
        return RetrievedPersonalContext.available(
                PersonalContextTypes.SENSOR_READING,
                sensorContextId(deviceId, readingType),
                "Latest sensor readings",
                new SensorReadingsContext(readings));
    }

    /**
     * Chat band readings: for heartRate, spo2 and bodyTemperature, the newest reading of the type (any quality) and,
     * when that one is not VALID, also the newest VALID one. Preparation uses only VALID readings and notes the
     * skipped newer one. UID-scoped through the existing sensor service; no internal identifiers are kept.
     */
    public RetrievedPersonalContext retrieveBandReadings(AuthenticatedFirebasePrincipal principal) {
        List<SensorReadingContext> readings = new ArrayList<>();
        for (String type : BAND_READING_TYPES) {
            List<SensorReadingResponse> newestFirst = sensorReadingService
                    .getReadings(principal, null, type, null, null, BAND_READINGS_PER_TYPE)
                    .readings().stream()
                    .filter(reading -> type.equals(reading.readingType()) && reading.recordedAt() != null)
                    .sorted(Comparator.comparing(SensorReadingResponse::recordedAt).reversed())
                    .toList();
            if (newestFirst.isEmpty()) continue;
            SensorReadingResponse newest = newestFirst.get(0);
            readings.add(toSensorReadingContext(newest));
            if (!VALID_READING_QUALITY.equals(newest.quality())) newestFirst.stream()
                    .filter(reading -> VALID_READING_QUALITY.equals(reading.quality()))
                    .findFirst()
                    .ifPresent(valid -> readings.add(toSensorReadingContext(valid)));
        }
        return RetrievedPersonalContext.available(
                PersonalContextTypes.SENSOR_READING,
                LATEST_SENSOR_CONTEXT_ID,
                "Latest sensor readings",
                new SensorReadingsContext(readings));
    }

    public RetrievedPersonalContext retrieveDevices(AuthenticatedFirebasePrincipal principal) {
        List<DeviceContext> devices = deviceService.getDevices(principal).devices().stream()
                .map(this::toDeviceContext)
                .toList();
        return RetrievedPersonalContext.available(
                PersonalContextTypes.DEVICE,
                DEVICES_CONTEXT_ID,
                "Connected devices",
                new DevicesContext(devices));
    }

    public RetrievedPersonalContext retrieveDevice(
            AuthenticatedFirebasePrincipal principal,
            String deviceId
    ) {
        DeviceResponse device = deviceService.getDevice(principal, deviceId);
        return RetrievedPersonalContext.available(
                PersonalContextTypes.DEVICE,
                device.deviceId(),
                device.deviceName(),
                toDeviceContext(device));
    }

    public RetrievedPersonalContext retrieveHealthProfile(AuthenticatedFirebasePrincipal principal) {
        GetProfileResponse profile = profileService.getProfile(principal);
        return RetrievedPersonalContext.available(
                PersonalContextTypes.PROFILE,
                PROFILE_CONTEXT_ID,
                "Health profile",
                new HealthProfileContext(
                        profile.age(),
                        profile.gender(),
                        profile.heightCm(),
                        profile.weightKg(),
                        emptyIfNull(profile.chronicConditions()),
                        emptyIfNull(profile.healthGoals()),
                        emptyIfNull(profile.allergies()),
                        emptyIfNull(profile.medications())));
    }

    public RetrievedPersonalContext retrieveMealAnalysis(
            AuthenticatedFirebasePrincipal principal,
            String mealId
    ) {
        return RetrievedPersonalContext.unsupported(
                PersonalContextTypes.MEAL_ANALYSIS,
                mealId,
                "Meal analysis",
                "Meal Analysis backend retrieval is not implemented yet.");
    }

    private HealthAlertContext toHealthAlertContext(AlertResponse alert, Map<String, LocalDate> reportDates) {
        return new HealthAlertContext(
                alert.alertId(),
                alert.title(),
                alert.message(),
                alert.severity(),
                alert.sourceType(),
                alert.sourceId(),
                alert.status(),
                alert.createdAt(),
                alert.reasonCode(),
                MEDICAL_REPORT_SOURCE.equals(alert.sourceType()) && alert.sourceId() != null
                        ? reportDates.get(alert.sourceId()) : null);
    }

    /** One UID-scoped report read, only when an alert links to a medical report; never another user's report. */
    private Map<String, LocalDate> linkedReportDates(AuthenticatedFirebasePrincipal principal, List<AlertResponse> alerts) {
        if (alerts.stream().noneMatch(alert -> MEDICAL_REPORT_SOURCE.equals(alert.sourceType()))) return Map.of();
        Map<String, LocalDate> dates = new HashMap<>();
        medicalReportReadRepository.findByUidOrderByUploadedAtDesc(principal.uid()).stream()
                .filter(report -> principal.uid().equals(report.uid()) && report.reportId() != null
                        && report.reportDate() != null)
                .forEach(report -> dates.putIfAbsent(report.reportId(), report.reportDate()));
        return dates;
    }

    private SensorReadingContext toSensorReadingContext(SensorReadingResponse reading) {
        return new SensorReadingContext(
                reading.readingType(),
                reading.value(),
                reading.unit(),
                Objects.requireNonNullElse(reading.quality(), "UNKNOWN"),
                reading.deviceName(),
                reading.recordedAt());
    }

    private DeviceContext toDeviceContext(DeviceResponse device) {
        return new DeviceContext(
                device.deviceId(),
                device.deviceName(),
                device.deviceType(),
                device.connectionSource(),
                device.status(),
                device.batteryLevel(),
                device.lastSyncAt());
    }

    private boolean isUsableReading(SensorReadingResponse reading) {
        return !INVALID_READING_QUALITY.equals(reading.quality());
    }

    private String sensorContextId(String deviceId, String readingType) {
        if (deviceId != null && !deviceId.isBlank() && readingType != null && !readingType.isBlank()) {
            return deviceId + ":" + readingType;
        }
        if (deviceId != null && !deviceId.isBlank()) {
            return deviceId;
        }
        if (readingType != null && !readingType.isBlank()) {
            return readingType;
        }
        return LATEST_SENSOR_CONTEXT_ID;
    }

    private <T> List<T> emptyIfNull(List<T> values) {
        return values == null ? List.of() : values;
    }
}
