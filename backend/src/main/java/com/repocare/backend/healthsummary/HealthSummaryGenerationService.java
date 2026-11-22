package com.repocare.backend.healthsummary;

import com.repocare.backend.common.time.RepoCareTime;
import com.repocare.backend.firebase.document.AttentionItemDocument;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.BiomarkerHighlightDocument;
import com.repocare.backend.firebase.document.ConnectedDeviceSummaryDocument;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.document.HealthAlertSummaryDocument;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ScoreBasisItemDocument;
import com.repocare.backend.firebase.document.ScoreHistoryItemDocument;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.firebase.repository.HealthProfileRepository;
import com.repocare.backend.firebase.repository.HealthSummaryReadRepository;
import com.repocare.backend.firebase.repository.HealthSummaryWriteRepository;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.healthsummary.evidence.EvidenceBiomarker;
import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import com.repocare.backend.healthsummary.evidence.EvidenceReports;
import com.repocare.backend.healthsummary.evidence.EvidenceSelection;
import com.repocare.backend.healthsummary.evidence.HealthSummaryEvidence;
import com.repocare.backend.healthsummary.history.ScoreHistory;
import com.repocare.backend.healthsummary.score.HeartHealthScore;
import com.repocare.backend.healthsummary.score.HeartHealthScoreCalculator;
import com.repocare.backend.healthsummary.score.ScoreBasisItem;
import com.repocare.backend.healthsummary.status.AttentionItem;
import com.repocare.backend.healthsummary.status.HealthStatus;
import com.repocare.backend.healthsummary.status.OverallStatusCalculator;
import com.repocare.backend.healthsummary.summary.BiomarkerHighlight;
import com.repocare.backend.healthsummary.summary.LatestReport;
import com.repocare.backend.healthsummary.summary.LatestReportSelector;
import com.repocare.backend.healthsummary.summary.LatestSummaryWriter;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Compute on read (shared/domain/health-summary.md): reads current source truth for one uid, computes one coherent
 * snapshot with today's history item, and persists it with a single whole-document write. Any exception before the
 * write leaves the stored snapshot unchanged; failure isolation is handled by {@link HealthSummaryService}.
 */
@Service
public class HealthSummaryGenerationService {

    /** Active alerts: the same alerts as the default GET /api/v1/alerts view (DISMISSED hidden). */
    static final Set<String> ACTIVE_ALERT_STATUSES = Set.of("UNREAD", "READ");

    /** Devices statuses shown as connected. DISCONNECTED and UNKNOWN are left out. Reuses the Devices values. */
    static final Set<String> CONNECTED_DEVICE_STATUSES = Set.of("CONNECTED", "SYNCED", "LOW_BATTERY");

    private final HealthProfileRepository healthProfileRepository;
    private final MedicalReportReadRepository medicalReportReadRepository;
    private final HealthAlertReadRepository healthAlertReadRepository;
    private final DeviceReadRepository deviceReadRepository;
    private final HealthSummaryReadRepository healthSummaryReadRepository;
    private final HealthSummaryWriteRepository healthSummaryWriteRepository;
    private final Clock clock;

    @Autowired
    public HealthSummaryGenerationService(
            HealthProfileRepository healthProfileRepository,
            MedicalReportReadRepository medicalReportReadRepository,
            HealthAlertReadRepository healthAlertReadRepository,
            DeviceReadRepository deviceReadRepository,
            HealthSummaryReadRepository healthSummaryReadRepository,
            HealthSummaryWriteRepository healthSummaryWriteRepository
    ) {
        this(healthProfileRepository, medicalReportReadRepository, healthAlertReadRepository, deviceReadRepository,
                healthSummaryReadRepository, healthSummaryWriteRepository, Clock.systemUTC());
    }

    HealthSummaryGenerationService(
            HealthProfileRepository healthProfileRepository,
            MedicalReportReadRepository medicalReportReadRepository,
            HealthAlertReadRepository healthAlertReadRepository,
            DeviceReadRepository deviceReadRepository,
            HealthSummaryReadRepository healthSummaryReadRepository,
            HealthSummaryWriteRepository healthSummaryWriteRepository,
            Clock clock
    ) {
        this.healthProfileRepository = healthProfileRepository;
        this.medicalReportReadRepository = medicalReportReadRepository;
        this.healthAlertReadRepository = healthAlertReadRepository;
        this.deviceReadRepository = deviceReadRepository;
        this.healthSummaryReadRepository = healthSummaryReadRepository;
        this.healthSummaryWriteRepository = healthSummaryWriteRepository;
        this.clock = clock;
    }

    public GetHealthSummaryResponse rebuild(String uid) {
        Optional<HealthProfileDocument> profile = healthProfileRepository.findByUid(uid);
        List<EvidenceReport> reports = medicalReportReadRepository.findByUidOrderByUploadedAtDesc(uid).stream()
                .filter(report -> EvidenceReports.COMPLETED.equals(report.status()))
                .map(HealthSummaryGenerationService::toEvidenceReport)
                .toList();
        List<HealthAlertSummaryDocument> activeAlerts = healthAlertReadRepository.findByUid(uid).stream()
                .filter(alert -> alert.status() != null && ACTIVE_ALERT_STATUSES.contains(alert.status()))
                .map(HealthSummaryGenerationService::toAlertSummary)
                .toList();
        // Devices only fill the dashboard device fields. They never feed the score, status, or attention items.
        List<ConnectedDeviceSummaryDocument> connectedDevices = connectedDevices(
                deviceReadRepository.findByUidOrderByUpdatedAtDesc(uid));
        Instant lastSensorSync = connectedDevices.stream()
                .map(ConnectedDeviceSummaryDocument::lastSyncAt)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
        List<ScoreHistoryItemDocument> previousHistory = healthSummaryReadRepository.findByUid(uid)
                .map(HealthSummaryDocument::scoreHistory)
                .orElse(List.of());

        Instant now = clock.instant();
        LocalDate today = RepoCareTime.today(clock);
        HealthSummaryEvidence evidence = EvidenceSelection.select(reports,
                profile.map(HealthProfileDocument::getChronicConditions).orElse(List.of()), today);
        HeartHealthScore score = HeartHealthScoreCalculator.calculate(
                profile.map(HealthProfileDocument::getAge).orElse(null),
                profile.map(HealthProfileDocument::getHeightCm).orElse(null),
                profile.map(HealthProfileDocument::getWeightKg).orElse(null),
                evidence);
        HealthStatus status = OverallStatusCalculator.calculate(reports, today, score.bmi());
        LatestReport latestReport = LatestReportSelector.select(reports);
        String latestSummary = LatestSummaryWriter.write(score, status, evidence.knownDiabetes());

        HealthSummaryDocument document = new HealthSummaryDocument(
                uid,
                uid,
                score.healthScore(),
                score.scoreBasis().stream().map(HealthSummaryGenerationService::toScoreBasisItem).toList(),
                status.overallStatus().name(),
                status.attentionItems().stream().map(HealthSummaryGenerationService::toAttentionItem).toList(),
                latestSummary,
                latestReport.reportId(),
                latestReport.reportDate(),
                latestReport.biomarkers().stream().map(HealthSummaryGenerationService::toHighlight).toList(),
                activeAlerts,
                connectedDevices,
                lastSensorSync,
                ScoreHistory.update(previousHistory, today, score.healthScore()),
                now);
        healthSummaryWriteRepository.replace(document);
        return HealthSummaryResponseMapper.toResponse(document);
    }

    /**
     * Connected devices, most recently synced first. Devices that never synced come last. The sort is stable, so ties
     * keep the repository's updatedAt-descending order.
     */
    static List<ConnectedDeviceSummaryDocument> connectedDevices(List<DeviceDocument> devices) {
        return devices.stream()
                .filter(device -> device.status() != null && CONNECTED_DEVICE_STATUSES.contains(device.status()))
                .sorted(Comparator.comparing(DeviceDocument::lastSyncAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .map(device -> new ConnectedDeviceSummaryDocument(
                        device.deviceId(),
                        device.deviceName(),
                        device.lastSyncAt(),
                        device.status()))
                .toList();
    }

    private static EvidenceReport toEvidenceReport(MedicalReportDocument report) {
        return new EvidenceReport(
                report.reportId(),
                report.status(),
                report.reportDate(),
                report.uploadedAt(),
                report.processedAt(),
                report.biomarkers().stream().map(HealthSummaryGenerationService::toEvidenceBiomarker).toList());
    }

    private static EvidenceBiomarker toEvidenceBiomarker(BiomarkerDocument biomarker) {
        return new EvidenceBiomarker(
                biomarker.code(),
                biomarker.displayName(),
                biomarker.value(),
                biomarker.valueComparator(),
                biomarker.unit(),
                biomarker.flag(),
                biomarker.panelType() == null ? null : biomarker.panelType().name(),
                biomarker.order());
    }

    private static HealthAlertSummaryDocument toAlertSummary(HealthAlertDocument alert) {
        return new HealthAlertSummaryDocument(
                alert.alertId(),
                alert.title(),
                alert.message(),
                alert.severity(),
                alert.sourceType(),
                alert.sourceId());
    }

    private static ScoreBasisItemDocument toScoreBasisItem(ScoreBasisItem item) {
        return new ScoreBasisItemDocument(
                item.component().name(),
                item.status().name(),
                item.points(),
                item.reason() == null ? null : item.reason().name(),
                item.sourceType() == null ? null : item.sourceType().name(),
                item.sourceReportId(),
                item.reportDate());
    }

    private static AttentionItemDocument toAttentionItem(AttentionItem item) {
        return new AttentionItemDocument(
                item.type().name(),
                item.panel(),
                item.count(),
                item.sourceReportId(),
                item.reportDate());
    }

    private static BiomarkerHighlightDocument toHighlight(BiomarkerHighlight highlight) {
        return new BiomarkerHighlightDocument(
                highlight.code(),
                highlight.displayName(),
                highlight.value(),
                highlight.valueComparator(),
                highlight.unit(),
                highlight.flag(),
                highlight.sourceReportId(),
                highlight.reportDate());
    }
}
