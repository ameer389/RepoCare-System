package com.repocare.backend.alert;

import com.repocare.backend.alert.dto.AlertResponse;
import com.repocare.backend.alert.dto.GetAlertsResponse;
import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.firebase.repository.HealthAlertWriteRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class HealthAlertService {

    private static final Set<String> STATUSES = Set.of("UNREAD", "READ", "DISMISSED");
    private static final Set<String> SEVERITIES = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> SOURCE_TYPES = Set.of(
            "SYSTEM", "PROFILE", "MEDICAL_REPORT", "SENSOR_READING", "DEVICE", "MEAL_ANALYSIS");
    private static final Set<String> CLIENT_STATUSES = Set.of("READ", "DISMISSED");

    private final HealthAlertReadRepository healthAlertReadRepository;
    private final HealthAlertWriteRepository healthAlertWriteRepository;
    private final Clock clock;

    @Autowired
    public HealthAlertService(
            HealthAlertReadRepository healthAlertReadRepository,
            HealthAlertWriteRepository healthAlertWriteRepository
    ) {
        this(healthAlertReadRepository, healthAlertWriteRepository, Clock.systemUTC());
    }

    HealthAlertService(
            HealthAlertReadRepository healthAlertReadRepository,
            HealthAlertWriteRepository healthAlertWriteRepository,
            Clock clock
    ) {
        this.healthAlertReadRepository = healthAlertReadRepository;
        this.healthAlertWriteRepository = healthAlertWriteRepository;
        this.clock = clock;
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
                .filter(alert -> alert.reasonCode() != null && !alert.reasonCode().isBlank())
                .filter(alert -> status == null ? !"DISMISSED".equals(alert.status()) : status.equals(alert.status()))
                .filter(alert -> severity == null || severity.equals(alert.severity()))
                .filter(alert -> sourceType == null || sourceType.equals(alert.sourceType()))
                .map(this::toResponse)
                .toList();
        return new GetAlertsResponse(alerts);
    }

    public AlertResponse updateStatus(
            AuthenticatedFirebasePrincipal principal,
            String alertId,
            String requestedStatus
    ) {
        Objects.requireNonNull(principal, "principal must not be null");
        if (requestedStatus == null || !CLIENT_STATUSES.contains(requestedStatus)) {
            throw new InvalidFilterException("status", "Status must be READ or DISMISSED.");
        }

        HealthAlertDocument alert = healthAlertReadRepository
                .findByUidAndAlertId(principal.uid(), alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Health alert not found."));

        if (requestedStatus.equals(alert.status())) {
            return toResponse(alert);
        }
        if ("DISMISSED".equals(alert.status())) {
            throw new InvalidFilterException("status", "Dismissed alerts cannot be marked as read.");
        }

        Instant now = clock.instant();
        HealthAlertDocument updated;
        if ("READ".equals(requestedStatus)) {
            healthAlertWriteRepository.markRead(alert.firestoreDocumentId(), now, now);
            updated = withLifecycle(alert, "READ", now, alert.dismissedAt(), now);
        } else {
            healthAlertWriteRepository.dismiss(alert.firestoreDocumentId(), now, now);
            updated = withLifecycle(alert, "DISMISSED", alert.readAt(), now, now);
        }
        return toResponse(updated);
    }

    private void validateFilter(String field, String value, Set<String> allowedValues) {
        if (value != null && !allowedValues.contains(value)) {
            throw new InvalidFilterException(field, "Unsupported " + field + " filter value.");
        }
    }

    private AlertResponse toResponse(HealthAlertDocument alert) {
        return new AlertResponse(
                alert.alertId(),
                alert.reasonCode(),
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

    private HealthAlertDocument withLifecycle(
            HealthAlertDocument alert,
            String status,
            Instant readAt,
            Instant dismissedAt,
            Instant updatedAt
    ) {
        return new HealthAlertDocument(
                alert.firestoreDocumentId(),
                alert.uid(),
                alert.alertId(),
                alert.reasonCode(),
                alert.title(),
                alert.message(),
                alert.severity(),
                alert.sourceType(),
                alert.sourceId(),
                status,
                alert.createdAt(),
                readAt,
                dismissedAt,
                updatedAt);
    }
}
