package com.repocare.backend.alert;

import com.repocare.backend.alert.dto.AlertResponse;
import com.repocare.backend.alert.dto.GetAlertsResponse;
import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.repository.AlertStatusUpdate;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.firebase.repository.HealthAlertWriteRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class HealthAlertService {

    private static final Logger LOGGER = LoggerFactory.getLogger(HealthAlertService.class);

    private static final Set<String> STATUSES = Set.of("UNREAD", "READ", "DISMISSED");
    private static final Set<String> SEVERITIES = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> SOURCE_TYPES = Set.of(
            "SYSTEM", "PROFILE", "MEDICAL_REPORT", "SENSOR_READING", "DEVICE", "MEAL_ANALYSIS");
    private static final Set<String> CLIENT_STATUSES = Set.of("READ", "DISMISSED");
    private static final Set<String> REASON_CODES = Set.of(
            "ABNORMAL_BIOMARKER",
            "REPORT_PROCESSING_FAILED",
            "REPORT_UNSUPPORTED",
            "PROFILE_INCOMPLETE",
            "DEVICE_LOW_BATTERY",
            "DEVICE_DISCONNECTED",
            "SENSOR_SYNC_STALE",
            "MEAL_HIGH_RISK");

    private final HealthAlertReadRepository healthAlertReadRepository;
    private final HealthAlertWriteRepository healthAlertWriteRepository;
    private final HealthAlertNotificationDeliveryService notificationDeliveryService;
    private final Clock clock;

    @Autowired
    public HealthAlertService(
            HealthAlertReadRepository healthAlertReadRepository,
            HealthAlertWriteRepository healthAlertWriteRepository,
            HealthAlertNotificationDeliveryService notificationDeliveryService
    ) {
        this(healthAlertReadRepository, healthAlertWriteRepository, notificationDeliveryService, Clock.systemUTC());
    }

    HealthAlertService(
            HealthAlertReadRepository healthAlertReadRepository,
            HealthAlertWriteRepository healthAlertWriteRepository,
            HealthAlertNotificationDeliveryService notificationDeliveryService,
            Clock clock
    ) {
        this.healthAlertReadRepository = healthAlertReadRepository;
        this.healthAlertWriteRepository = healthAlertWriteRepository;
        this.notificationDeliveryService = notificationDeliveryService;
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

        // The decision is re-made on the state read inside the transaction, so a concurrent change or deletion
        // cannot be overwritten: DISMISSED stays terminal and a deleted alert is 404, not 500.
        Instant now = clock.instant();
        AlertStatusUpdate update = healthAlertWriteRepository.updateStatus(
                alert.firestoreDocumentId(),
                principal.uid(),
                current -> transition(current, requestedStatus, now));
        return switch (update.result()) {
            case NOT_FOUND -> throw new ResourceNotFoundException("Health alert not found.");
            case REJECTED -> throw new InvalidAlertStatusTransitionException("Dismissed alerts cannot be marked as read.");
            case UNCHANGED, UPDATED -> toResponse(update.alert());
        };
    }

    /** The v1 transition table (shared/api-contracts/alerts.md). Pure: Firestore may run it more than once. */
    static AlertStatusUpdate transition(HealthAlertDocument current, String requestedStatus, Instant now) {
        if (requestedStatus.equals(current.status())) {
            return AlertStatusUpdate.unchanged(current);
        }
        if ("DISMISSED".equals(current.status())) {
            return AlertStatusUpdate.rejected(current);
        }
        if ("READ".equals(requestedStatus)) {
            return AlertStatusUpdate.updated(withLifecycle(current, "READ", now, current.dismissedAt(), now));
        }
        return AlertStatusUpdate.updated(withLifecycle(current, "DISMISSED", current.readAt(), now, now));
    }

    public boolean createIfAbsent(HealthAlertCreationRequest request) {
        validateCreationRequest(request);
        Instant now = clock.instant();
        String alertId = deterministicAlertId(request);
        HealthAlertDocument alert = new HealthAlertDocument(
                alertId,
                request.uid(),
                alertId,
                request.reasonCode(),
                request.title(),
                request.message(),
                request.severity(),
                request.sourceType(),
                request.sourceId(),
                "UNREAD",
                now,
                null,
                null,
                now);
        boolean created = healthAlertWriteRepository.createIfAbsent(alert);
        if (created && ("MEDIUM".equals(alert.severity()) || "HIGH".equals(alert.severity()))) {
            try {
                notificationDeliveryService.deliver(alert);
            } catch (RuntimeException exception) {
                // The persisted alert remains authoritative even if delivery fails unexpectedly.
                LOGGER.warn("Health Alert push delivery failed for alert {}.", alert.alertId());
            }
        }
        return created;
    }

    public void deleteBySourceExceptReasonCodes(
            String uid,
            String sourceType,
            String sourceId,
            Set<String> retainedReasonCodes
    ) {
        healthAlertWriteRepository.deleteByUidAndSourceExceptReasonCodes(
                uid,
                sourceType,
                sourceId,
                Set.copyOf(retainedReasonCodes));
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

    private void validateCreationRequest(HealthAlertCreationRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        requireText(request.uid(), "uid");
        requireText(request.reasonCode(), "reasonCode");
        requireText(request.title(), "title");
        requireText(request.message(), "message");
        requireText(request.severity(), "severity");
        requireText(request.sourceType(), "sourceType");
        if (!REASON_CODES.contains(request.reasonCode())) {
            throw new IllegalArgumentException("Unsupported alert reason code.");
        }
        if (!SEVERITIES.contains(request.severity())) {
            throw new IllegalArgumentException("Unsupported alert severity.");
        }
        if (!SOURCE_TYPES.contains(request.sourceType())) {
            throw new IllegalArgumentException("Unsupported alert source type.");
        }
    }

    private void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank.");
        }
    }

    private String deterministicAlertId(HealthAlertCreationRequest request) {
        String identity = lengthPrefixed(request.uid())
                + lengthPrefixed(request.reasonCode())
                + lengthPrefixed(request.sourceType())
                + lengthPrefixed(request.sourceId());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8));
            return "alert_" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private String lengthPrefixed(String value) {
        String safeValue = value == null ? "" : value;
        return safeValue.length() + ":" + safeValue;
    }

    private static HealthAlertDocument withLifecycle(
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
