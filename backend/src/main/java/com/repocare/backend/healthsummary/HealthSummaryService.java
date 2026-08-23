package com.repocare.backend.healthsummary;

import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.repository.HealthSummaryReadRepository;
import com.repocare.backend.healthsummary.dto.BiomarkerHighlightResponse;
import com.repocare.backend.healthsummary.dto.ConnectedDeviceSummaryResponse;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.healthsummary.dto.HealthAlertSummaryResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class HealthSummaryService {

    private static final String INCOMPLETE_SUMMARY =
            "Not enough health data is available yet. Upload a medical report or complete your health profile to generate a better summary.";

    private final HealthSummaryReadRepository healthSummaryReadRepository;

    public HealthSummaryService(HealthSummaryReadRepository healthSummaryReadRepository) {
        this.healthSummaryReadRepository = healthSummaryReadRepository;
    }

    public GetHealthSummaryResponse getHealthSummary(AuthenticatedFirebasePrincipal principal) {
        return healthSummaryReadRepository.findByUid(principal.uid())
                .map(this::toResponse)
                .orElseGet(this::incompleteResponse);
    }

    private GetHealthSummaryResponse toResponse(HealthSummaryDocument summary) {
        return new GetHealthSummaryResponse(
                summary.healthScore(),
                summary.overallStatus(),
                summary.latestSummary(),
                summary.latestReportId(),
                summary.latestReportDate(),
                summary.latestBiomarkers() == null ? List.of() : summary.latestBiomarkers().stream()
                        .map(biomarker -> new BiomarkerHighlightResponse(
                                biomarker.code(),
                                biomarker.displayName(),
                                biomarker.value(),
                                biomarker.unit(),
                                biomarker.flag(),
                                biomarker.sourceReportId(),
                                biomarker.reportDate()))
                        .toList(),
                summary.activeAlerts() == null ? List.of() : summary.activeAlerts().stream()
                        .map(alert -> new HealthAlertSummaryResponse(
                                alert.alertId(),
                                alert.title(),
                                alert.message(),
                                alert.severity(),
                                alert.sourceType(),
                                alert.sourceId()))
                        .toList(),
                summary.connectedDevices() == null ? List.of() : summary.connectedDevices().stream()
                        .map(device -> new ConnectedDeviceSummaryResponse(
                                device.deviceId(),
                                device.deviceName(),
                                device.lastSyncAt(),
                                device.status()))
                        .toList(),
                summary.lastSensorSync(),
                summary.lastUpdated());
    }

    private GetHealthSummaryResponse incompleteResponse() {
        return new GetHealthSummaryResponse(
                null,
                "INCOMPLETE",
                INCOMPLETE_SUMMARY,
                null,
                null,
                List.of(),
                List.of(new HealthAlertSummaryResponse(
                        "alert_incomplete_profile",
                        "Health data incomplete",
                        "Complete your profile or upload a medical report to improve your health summary.",
                        "LOW",
                        "SYSTEM",
                        null)),
                List.of(),
                null,
                Instant.now());
    }
}
