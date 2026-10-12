package com.repocare.backend.healthsummary;

import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.healthsummary.dto.AttentionItemResponse;
import com.repocare.backend.healthsummary.dto.BiomarkerHighlightResponse;
import com.repocare.backend.healthsummary.dto.ConnectedDeviceSummaryResponse;
import com.repocare.backend.healthsummary.dto.GetHealthSummaryResponse;
import com.repocare.backend.healthsummary.dto.HealthAlertSummaryResponse;
import com.repocare.backend.healthsummary.dto.ScoreBasisItemResponse;
import java.util.List;

/** Maps a persisted Health Summary snapshot to the public response, and builds the contract empty state. */
final class HealthSummaryResponseMapper {

    private static final String EMPTY_STATE_SUMMARY =
            "Not enough recent health data is available yet to generate a complete health summary. "
                    + "Add your age, height, and weight to your profile to calculate your Heart Health Score.";
    private static final List<String> SCORE_COMPONENTS = List.of("BMI", "LIPIDS", "GLUCOSE");

    private HealthSummaryResponseMapper() {
    }

    /** The empty state returned when no snapshot exists; {@code lastUpdated} is null. */
    static GetHealthSummaryResponse emptyState() {
        return new GetHealthSummaryResponse(
                null,
                SCORE_COMPONENTS.stream()
                        .map(component -> new ScoreBasisItemResponse(
                                component, "UNAVAILABLE", null, "MISSING_PROFILE_DATA", null, null, null))
                        .toList(),
                "INCOMPLETE",
                List.of(),
                EMPTY_STATE_SUMMARY,
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                null,
                null);
    }

    static GetHealthSummaryResponse toResponse(HealthSummaryDocument summary) {
        return new GetHealthSummaryResponse(
                summary.healthScore(),
                emptyIfNull(summary.scoreBasis()).stream()
                        .map(item -> new ScoreBasisItemResponse(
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
                        .map(item -> new AttentionItemResponse(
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
                        .map(biomarker -> new BiomarkerHighlightResponse(
                                biomarker.code(),
                                biomarker.displayName(),
                                biomarker.value(),
                                biomarker.valueComparator() == null ? null : biomarker.valueComparator().name(),
                                biomarker.unit(),
                                biomarker.flag(),
                                biomarker.sourceReportId(),
                                biomarker.reportDate()))
                        .toList(),
                emptyIfNull(summary.activeAlerts()).stream()
                        .map(alert -> new HealthAlertSummaryResponse(
                                alert.alertId(),
                                alert.title(),
                                alert.message(),
                                alert.severity(),
                                alert.sourceType(),
                                alert.sourceId()))
                        .toList(),
                emptyIfNull(summary.connectedDevices()).stream()
                        .map(device -> new ConnectedDeviceSummaryResponse(
                                device.deviceId(),
                                device.deviceName(),
                                device.lastSyncAt(),
                                device.status()))
                        .toList(),
                summary.lastSensorSync(),
                summary.lastUpdated());
    }

    private static <T> List<T> emptyIfNull(List<T> values) {
        return values == null ? List.of() : values;
    }
}
