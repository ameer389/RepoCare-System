package com.repocare.backend.ai.context;

import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.alert.dto.AlertResponse;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.device.DeviceService;
import com.repocare.backend.device.dto.DeviceResponse;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.HealthSummaryService;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import com.repocare.backend.healthsummary.evidence.EvidenceReports;
import com.repocare.backend.profile.ProfileService;
import com.repocare.backend.profile.dto.GetProfileResponse;
import com.repocare.backend.report.MedicalReportService;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorReadingService;
import com.repocare.backend.sensor.dto.SensorReadingResponse;
import com.repocare.backend.sensor.googlehealth.GoogleHealthConnectionService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PersonalContextRetrievalService {

    private static final String HEALTH_SUMMARY_CONTEXT_ID = "healthSummary";
    private static final String LATEST_SENSOR_CONTEXT_ID = "latestSensorReadings";
    private static final String DEVICES_CONTEXT_ID = "devices";
    private static final String PROFILE_CONTEXT_ID = "profile";
    private static final String RECENT_MEALS_CONTEXT_ID = "recentMeals";
    private static final String COMPLETED_REPORT_STATUS = "COMPLETED";
    private static final Logger LOGGER = LoggerFactory.getLogger(PersonalContextRetrievalService.class);
    /** Device type chat uses for the Google Health connection; never a stored device. */
    public static final String GOOGLE_HEALTH_DEVICE_TYPE = "GOOGLE_HEALTH";
    private static final String VALID_READING_QUALITY = "VALID";
    private static final String MEDICAL_REPORT_SOURCE = "MEDICAL_REPORT";
    /** Band reading types chat may show, in display order; other sensor types are never projected. */
    public static final List<String> BAND_READING_TYPES = List.of("heartRate", "spo2", "bodyTemperature");
    // Enough history to step past a run of unreliable readings to the newest VALID one.
    private static final int BAND_READINGS_PER_TYPE = 20;
    /** Most recent COMPLETED reports searched for a single requested biomarker. */
    public static final int MAX_REPORTS_SEARCHED_FOR_RESULT = 20;

    private final HealthSummaryService healthSummaryService;
    private final MedicalReportService medicalReportService;
    private final HealthAlertService healthAlertService;
    private final SensorReadingService sensorReadingService;
    private final DeviceService deviceService;
    private final ProfileService profileService;
    private final MedicalReportReadRepository medicalReportReadRepository;

    private final ObjectProvider<GoogleHealthConnectionService> googleHealth;
    private final ObjectProvider<RecentMealReader> meals;

    @Autowired
    public PersonalContextRetrievalService(
            HealthSummaryService healthSummaryService,
            MedicalReportService medicalReportService,
            HealthAlertService healthAlertService,
            SensorReadingService sensorReadingService,
            DeviceService deviceService,
            ProfileService profileService,
            MedicalReportReadRepository medicalReportReadRepository,
            ObjectProvider<GoogleHealthConnectionService> googleHealth,
            ObjectProvider<RecentMealReader> meals
    ) {
        this.healthSummaryService = healthSummaryService;
        this.medicalReportService = medicalReportService;
        this.healthAlertService = healthAlertService;
        this.sensorReadingService = sensorReadingService;
        this.deviceService = deviceService;
        this.profileService = profileService;
        this.medicalReportReadRepository = medicalReportReadRepository;
        this.googleHealth = googleHealth;
        this.meals = meals;
    }

    /** Without meal history (meals in chat answer with the fixed unavailable message). */
    public PersonalContextRetrievalService(
            HealthSummaryService healthSummaryService,
            MedicalReportService medicalReportService,
            HealthAlertService healthAlertService,
            SensorReadingService sensorReadingService,
            DeviceService deviceService,
            ProfileService profileService,
            MedicalReportReadRepository medicalReportReadRepository,
            ObjectProvider<GoogleHealthConnectionService> googleHealth
    ) {
        this(healthSummaryService, medicalReportService, healthAlertService, sensorReadingService, deviceService,
                profileService, medicalReportReadRepository, googleHealth, null);
    }

    /** Without the optional Google Health integration. */
    public PersonalContextRetrievalService(
            HealthSummaryService healthSummaryService,
            MedicalReportService medicalReportService,
            HealthAlertService healthAlertService,
            SensorReadingService sensorReadingService,
            DeviceService deviceService,
            ProfileService profileService,
            MedicalReportReadRepository medicalReportReadRepository
    ) {
        this(healthSummaryService, medicalReportService, healthAlertService, sensorReadingService, deviceService,
                profileService, medicalReportReadRepository, null, null);
    }

    /**
     * Existence check for the chat prompt rule: true when the user has any band reading or any COMPLETED medical
     * report. UID-scoped reads only; one band reading is read first. Null when the check itself fails, which the
     * prompt treats as unknown (the model may still never claim the user has no data).
     */
    public Boolean hasPersonalData(AuthenticatedFirebasePrincipal principal) {
        try {
            if (!sensorReadingService.getReadings(principal, null, null, null, null, 1).readings().isEmpty()) return true;
            return medicalReportReadRepository.existsCompletedByUid(principal.uid());
        } catch (RuntimeException failure) {
            LOGGER.warn("Personal data existence check failed: {}", failure.getClass().getSimpleName());
            return null;
        }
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
                .orElseThrow(NoCompletedMedicalReportException::new);
        // Revalidate ownership and COMPLETED status; deletion/invalidation must not select an older report.
        return retrieveMedicalReport(principal, reportId);
    }

    /**
     * The newest COMPLETED report of this user holding a value for the canonical code, in evidence order (newest
     * first) among at most {@link #MAX_REPORTS_SEARCHED_FOR_RESULT} reports. UID-scoped read; the chosen report is
     * re-read through the ownership- and status-verified report seam. Empty when none of them holds it.
     */
    public Optional<RetrievedPersonalContext> retrieveNewestMedicalReportWith(AuthenticatedFirebasePrincipal principal,
            String canonicalCode) {
        Optional<String> reportId = medicalReportReadRepository.findByUidOrderByUploadedAtDesc(principal.uid()).stream()
                .filter(report -> principal.uid().equals(report.uid()))
                .filter(report -> EvidenceReports.COMPLETED.equals(report.status()))
                .filter(report -> report.reportId() != null && !report.reportId().isBlank())
                .sorted(Comparator.comparing(report -> new EvidenceReport(report.reportId(), report.status(),
                        report.reportDate(), report.uploadedAt(), report.processedAt(), List.of()), EvidenceReports.ORDER))
                .limit(MAX_REPORTS_SEARCHED_FOR_RESULT)
                .filter(report -> report.biomarkers().stream().anyMatch(biomarker -> biomarker != null
                        && biomarker.value() != null && canonicalCode.equals(ChatBiomarkerLexicon.storedCode(biomarker.code()))))
                .map(MedicalReportDocument::reportId)
                .findFirst();
        return reportId.map(id -> retrieveMedicalReport(principal, id));
    }

    /**
     * The newest COMPLETED report of this user that contains the panel (CBC, LIPID_PROFILE, KFT, LFT or BLOOD_GLUCOSE),
     * among at most {@link #MAX_REPORTS_SEARCHED_FOR_RESULT} reports in evidence order. UID-scoped read; the chosen
     * report is re-read through the ownership- and status-verified report seam. Empty when none of them holds it.
     */
    public Optional<RetrievedPersonalContext> retrieveNewestMedicalReportWithPanel(AuthenticatedFirebasePrincipal principal,
            String panel) {
        Optional<String> reportId = medicalReportReadRepository.findByUidOrderByUploadedAtDesc(principal.uid()).stream()
                .filter(report -> principal.uid().equals(report.uid()))
                .filter(report -> EvidenceReports.COMPLETED.equals(report.status()))
                .filter(report -> report.reportId() != null && !report.reportId().isBlank())
                .sorted(Comparator.comparing(report -> new EvidenceReport(report.reportId(), report.status(),
                        report.reportDate(), report.uploadedAt(), report.processedAt(), List.of()), EvidenceReports.ORDER))
                .limit(MAX_REPORTS_SEARCHED_FOR_RESULT)
                .filter(report -> report.biomarkers().stream().anyMatch(biomarker -> biomarker != null
                        && biomarker.panelType() != null && panel.equals(biomarker.panelType().name())))
                .map(MedicalReportDocument::reportId)
                .findFirst();
        return reportId.map(id -> retrieveMedicalReport(principal, id));
    }

    /** Most recent COMPLETED reports compared with a report name typed in chat. */
    public static final int MAX_REPORTS_SEARCHED_FOR_NAME = 50;

    /** An owned COMPLETED report whose name the user typed; matches counts the reports sharing that name. */
    public record NamedMedicalReport(RetrievedPersonalContext report, LocalDate reportDate, int matches) { }

    /**
     * Q7b: the newest COMPLETED report of this user whose reportName, or fileName without its extension, equals the
     * typed text (case-insensitive, trimmed, Arabic-normalized), among at most {@link #MAX_REPORTS_SEARCHED_FOR_NAME}
     * reports in evidence order (newest first). UID-scoped read; the chosen report is re-read through the ownership- and
     * status-verified report seam. Empty when none matches. Names are never logged.
     */
    public Optional<NamedMedicalReport> retrieveNewestMedicalReportNamed(AuthenticatedFirebasePrincipal principal,
            String typedName) {
        String wanted = reportNameKey(typedName);
        if (wanted.isEmpty()) return Optional.empty();
        List<MedicalReportDocument> matches = medicalReportReadRepository.findByUidOrderByUploadedAtDesc(principal.uid()).stream()
                .filter(report -> principal.uid().equals(report.uid()))
                .filter(report -> EvidenceReports.COMPLETED.equals(report.status()))
                .filter(report -> report.reportId() != null && !report.reportId().isBlank())
                .sorted(Comparator.comparing(report -> new EvidenceReport(report.reportId(), report.status(),
                        report.reportDate(), report.uploadedAt(), report.processedAt(), List.of()), EvidenceReports.ORDER))
                .limit(MAX_REPORTS_SEARCHED_FOR_NAME)
                .filter(report -> wanted.equals(reportNameKey(report.reportName()))
                        || wanted.equals(reportNameKey(withoutExtension(report.fileName()))))
                .toList();
        if (matches.isEmpty()) return Optional.empty();
        MedicalReportDocument newest = matches.get(0);
        return Optional.of(new NamedMedicalReport(retrieveMedicalReport(principal, newest.reportId()), newest.reportDate(),
                matches.size()));
    }

    /**
     * True when the typed text equals (same key as the name lookup) the reportName, or fileName without its extension, of
     * this user's report. UID-scoped read; names are never logged. A failed read counts as a match, so a possible report
     * name is withheld from the provider rather than forwarded.
     */
    public boolean isNameOfOwnedReport(AuthenticatedFirebasePrincipal principal, String reportId, String typedName) {
        String wanted = reportNameKey(typedName);
        if (wanted.isEmpty()) return false;
        try {
            return medicalReportReadRepository.findByUidAndReportId(principal.uid(), reportId)
                    .filter(report -> principal.uid().equals(report.uid()))
                    .map(report -> wanted.equals(reportNameKey(report.reportName()))
                            || wanted.equals(reportNameKey(withoutExtension(report.fileName()))))
                    .orElse(false);
        } catch (RuntimeException failure) {
            LOGGER.warn("Report name check failed: {}", failure.getClass().getSimpleName());
            return true;
        }
    }

    /**
     * Comparison key for report names: NFKC, lower case, Arabic diacritics and tatweel removed, alef / alef maksura /
     * taa marbuta / hamza seats folded, Arabic-Indic digits to ASCII, punctuation and spaces collapsed.
     */
    public static String reportNameKey(String name) {
        if (name == null) return "";
        String text = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC).toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[\\u0610-\\u061a\\u064b-\\u065f\\u0670\\u06d6-\\u06ed\\u0640]", "")
                .replaceAll("[أإآٱ]", "ا").replace('ى', 'ي').replace('ة', 'ه').replace('ئ', 'ي').replace('ؤ', 'و');
        StringBuilder digits = new StringBuilder();
        text.codePoints().forEach(c -> digits.appendCodePoint(Character.getType(c) == Character.DECIMAL_DIGIT_NUMBER
                ? '0' + Character.digit(c, 10) : c));
        return digits.toString().replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    private static String withoutExtension(String fileName) {
        if (fileName == null) return null;
        String base = fileName.replaceAll("^.*[\\\\/]", "");
        return base.replaceFirst("\\.[A-Za-z0-9]{1,5}$", "");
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
        List<DeviceContext> devices = new ArrayList<>(deviceService.getDevices(principal).devices().stream()
                .map(this::toDeviceContext)
                .toList());
        googleHealthDevice(principal).ifPresent(devices::add);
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

    /**
     * Without a mealId: the user's COMPLETED meals from the last 7 days (at most 10, newest first). With a mealId: that
     * owned COMPLETED meal, else not found. UID-scoped through Meal Analysis; each meal carries its date, meal name,
     * stored food categories and stored note keys only (no image, food names or AI text).
     */
    public RetrievedPersonalContext retrieveMealAnalysis(
            AuthenticatedFirebasePrincipal principal,
            String mealId
    ) {
        RecentMealReader reader = meals == null ? null : meals.getIfAvailable();
        if (reader == null) {
            return RetrievedPersonalContext.unsupported(
                    PersonalContextTypes.MEAL_ANALYSIS,
                    mealId,
                    "Meal analysis",
                    "Meal Analysis backend retrieval is not available.");
        }
        if (mealId != null) {
            MealContext meal = reader.meal(principal.uid(), mealId)
                    .orElseThrow(() -> new ResourceNotFoundException("Meal analysis not found."));
            return RetrievedPersonalContext.available(PersonalContextTypes.MEAL_ANALYSIS, mealId, "Meal analysis",
                    new MealHistoryContext(List.of(meal), true));
        }
        return RetrievedPersonalContext.available(PersonalContextTypes.MEAL_ANALYSIS, RECENT_MEALS_CONTEXT_ID,
                "Recent meals", new MealHistoryContext(reader.recentMeals(principal.uid()), false));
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
        List<String> linkedReportIds = alerts.stream()
                .filter(alert -> MEDICAL_REPORT_SOURCE.equals(alert.sourceType()) && alert.sourceId() != null)
                .map(AlertResponse::sourceId)
                .toList();
        medicalReportReadRepository.findByUidAndReportIds(principal.uid(), linkedReportIds).stream()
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

    /** The Google Health connection as a chat device, when the optional integration is enabled and linked. */
    private java.util.Optional<DeviceContext> googleHealthDevice(AuthenticatedFirebasePrincipal principal) {
        GoogleHealthConnectionService service = googleHealth == null ? null : googleHealth.getIfAvailable();
        if (service == null) return java.util.Optional.empty();
        try {
            var status = service.status(principal.uid());
            if (status == null || status.status() == null
                    || GoogleHealthConnectionService.STATUS_NOT_CONNECTED.equals(status.status())) return java.util.Optional.empty();
            return java.util.Optional.of(new DeviceContext(GOOGLE_HEALTH_DEVICE_TYPE, "Google Health",
                    GOOGLE_HEALTH_DEVICE_TYPE, "EXTERNAL_API", status.status(), null, status.lastSyncAt()));
        } catch (RuntimeException failure) {
            // Failure isolation: the stored devices still answer the question.
            LOGGER.warn("Google Health status unavailable for chat: {}", failure.getClass().getSimpleName());
            return java.util.Optional.empty();
        }
    }

    private <T> List<T> emptyIfNull(List<T> values) {
        return values == null ? List.of() : values;
    }
}
