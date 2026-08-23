package com.repocare.backend.alert;

import com.repocare.backend.alert.dto.AlertResponse;
import com.repocare.backend.alert.dto.GetAlertsResponse;
import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class HealthAlertService {

    private static final Set<String> STATUSES = Set.of("UNREAD", "READ", "DISMISSED");
    private static final Set<String> SEVERITIES = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> SOURCE_TYPES = Set.of(
            "SYSTEM", "PROFILE", "MEDICAL_REPORT", "REPORT_INSIGHT", "SENSOR_READING",
            "MEAL_ANALYSIS", "HEALTH_SUMMARY");

    private final HealthAlertReadRepository healthAlertReadRepository;

    public HealthAlertService(HealthAlertReadRepository healthAlertReadRepository) {
        this.healthAlertReadRepository = healthAlertReadRepository;
    }

    public GetAlertsResponse getAlerts(
            AuthenticatedFirebasePrincipal principal,
            String status,
            String severity,
            String sourceType
    ) {
        validateFilter("status", status, STATUSES);
        validateFilter("severity", severity, SEVERITIES);
        validateFilter("sourceType", sourceType, SOURCE_TYPES);

        List<AlertResponse> alerts = healthAlertReadRepository.findByUid(principal.uid()).stream()
                .filter(alert -> status == null ? !"DISMISSED".equals(alert.status()) : status.equals(alert.status()))
                .filter(alert -> severity == null || severity.equals(alert.severity()))
                .filter(alert -> sourceType == null || sourceType.equals(alert.sourceType()))
                .map(this::toResponse)
                .toList();
        return new GetAlertsResponse(alerts);
    }

    private void validateFilter(String field, String value, Set<String> allowedValues) {
        if (value != null && !allowedValues.contains(value)) {
            throw new InvalidFilterException(field, "Unsupported " + field + " filter value.");
        }
    }

    private AlertResponse toResponse(HealthAlertDocument alert) {
        return new AlertResponse(
                alert.alertId(),
                alert.title(),
                alert.message(),
                alert.severity(),
                alert.sourceType(),
                alert.sourceId(),
                alert.status(),
                alert.createdAt(),
                alert.readAt(),
                alert.dismissedAt(),
                alert.updatedAt());
    }
}
