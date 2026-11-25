package com.repocare.backend.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.repository.AlertStatusUpdate;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.firebase.repository.HealthAlertWriteRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class HealthAlertServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final Instant CREATED_AT = Instant.parse("2026-07-03T17:30:00Z");
    private static final Instant NOW = Instant.parse("2026-09-20T12:00:00Z");

    private final HealthAlertReadRepository readRepository = mock(HealthAlertReadRepository.class);
    private final HealthAlertWriteRepository writeRepository = mock(HealthAlertWriteRepository.class);
    private final HealthAlertNotificationDeliveryService deliveryService =
            mock(HealthAlertNotificationDeliveryService.class);
    private final List<AlertStatusUpdate.Result> results = new ArrayList<>();
    private final HealthAlertService service = new HealthAlertService(
            readRepository,
            writeRepository,
            deliveryService,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void getAlertsReturnsReasonCodePassesUidHidesDismissedAndPreservesNewestFirstOrder() {
        when(readRepository.findByUid("uid-123")).thenReturn(List.of(
                alert("new-alert", "UNREAD", "MEDIUM", "MEDICAL_REPORT", CREATED_AT.plusSeconds(60)),
                alert("old-alert", "READ", "LOW", "PROFILE", CREATED_AT),
                alert("dismissed-alert", "DISMISSED", "LOW", "SYSTEM", CREATED_AT.minusSeconds(60))));

        var response = service.getAlerts(PRINCIPAL, null, null, null);

        assertThat(response.alerts()).extracting("alertId").containsExactly("new-alert", "old-alert");
        assertThat(response.alerts().get(0).reasonCode()).isEqualTo("ABNORMAL_BIOMARKER");
        verify(readRepository).findByUid("uid-123");
    }

    @Test
    void getAlertsAcceptsDeviceSourceFilter() {
        when(readRepository.findByUid("uid-123")).thenReturn(List.of(
                alert("device-alert", "UNREAD", "MEDIUM", "DEVICE", CREATED_AT),
                alert("profile-alert", "READ", "LOW", "PROFILE", CREATED_AT.minusSeconds(60))));

        var response = service.getAlerts(PRINCIPAL, null, null, "DEVICE");

        assertThat(response.alerts()).extracting("alertId").containsExactly("device-alert");
    }

    @Test
    void getAlertsPreservesStatusSeverityAndSourceFiltering() {
        when(readRepository.findByUid("uid-123")).thenReturn(List.of(
                alert("alert-1", "UNREAD", "MEDIUM", "MEDICAL_REPORT", CREATED_AT),
                alert("alert-2", "READ", "LOW", "PROFILE", CREATED_AT.minusSeconds(60)),
                alert("alert-3", "DISMISSED", "LOW", "SYSTEM", CREATED_AT.minusSeconds(120))));

        var response = service.getAlerts(PRINCIPAL, "DISMISSED", "LOW", "SYSTEM");

        assertThat(response.alerts()).extracting("alertId").containsExactly("alert-3");
    }

    @Test
    void getAlertsRejectsUnsupportedStatusFilter() {
        assertThatThrownBy(() -> service.getAlerts(PRINCIPAL, "ARCHIVED", null, null))
                .isInstanceOf(InvalidFilterException.class)
                .hasMessage("Unsupported status filter value.");
    }

    @Test
    void getAlertsRejectsRemovedAndUnknownSourceTypes() {
        for (String sourceType : List.of("REPORT_INSIGHT", "HEALTH_SUMMARY", "OTHER")) {
            assertThatThrownBy(() -> service.getAlerts(PRINCIPAL, null, null, sourceType))
                    .isInstanceOf(InvalidFilterException.class)
                    .hasMessage("Unsupported sourceType filter value.");
        }
        verifyNoInteractions(readRepository);
    }

    @Test
    void getAlertsExcludesMalformedLegacyAlertsWithoutReasonCode() {
        HealthAlertDocument missingReason = withReasonCode(
                alert("legacy-null", "UNREAD", "LOW", "SYSTEM", CREATED_AT), null);
        HealthAlertDocument blankReason = withReasonCode(
                alert("legacy-blank", "UNREAD", "LOW", "SYSTEM", CREATED_AT), "  ");
        when(readRepository.findByUid("uid-123")).thenReturn(List.of(
                missingReason,
                blankReason,
                alert("valid", "UNREAD", "LOW", "SYSTEM", CREATED_AT)));

        var response = service.getAlerts(PRINCIPAL, null, null, null);

        assertThat(response.alerts()).extracting("alertId").containsExactly("valid");
    }

    @Test
    void unreadToReadSetsFirstReadAndUpdatedTimestamps() {
        HealthAlertDocument alert = alert("alert-1", "UNREAD", "MEDIUM", "MEDICAL_REPORT", CREATED_AT);
        when(readRepository.findByUidAndAlertId("uid-123", "alert-1")).thenReturn(Optional.of(alert));
        storedAs(alert);

        var response = service.updateStatus(PRINCIPAL, "alert-1", "READ");

        assertThat(response.status()).isEqualTo("READ");
        assertThat(response.readAt()).isEqualTo(NOW);
        assertThat(response.dismissedAt()).isNull();
        assertThat(response.updatedAt()).isEqualTo(NOW);
        assertThat(results).containsExactly(AlertStatusUpdate.Result.UPDATED);
        verify(writeRepository).updateStatus(eq("doc-alert-1"), eq("uid-123"), any());
    }

    @Test
    void readToReadIsIdempotentAndDoesNotWriteOrRewriteTimestamps() {
        Instant firstReadAt = Instant.parse("2026-08-01T10:00:00Z");
        Instant previousUpdatedAt = Instant.parse("2026-08-01T10:00:00Z");
        HealthAlertDocument alert = withLifecycle(
                alert("alert-1", "READ", "MEDIUM", "MEDICAL_REPORT", CREATED_AT),
                "READ", firstReadAt, null, previousUpdatedAt);
        when(readRepository.findByUidAndAlertId("uid-123", "alert-1")).thenReturn(Optional.of(alert));
        storedAs(alert);

        var response = service.updateStatus(PRINCIPAL, "alert-1", "READ");

        assertThat(response.readAt()).isEqualTo(firstReadAt);
        assertThat(response.updatedAt()).isEqualTo(previousUpdatedAt);
        assertThat(results).containsExactly(AlertStatusUpdate.Result.UNCHANGED);
    }

    @Test
    void unreadToDismissedLeavesReadAtNullAndSetsDismissedAndUpdatedTimestamps() {
        HealthAlertDocument alert = alert("alert-1", "UNREAD", "LOW", "SYSTEM", CREATED_AT);
        when(readRepository.findByUidAndAlertId("uid-123", "alert-1")).thenReturn(Optional.of(alert));
        storedAs(alert);

        var response = service.updateStatus(PRINCIPAL, "alert-1", "DISMISSED");

        assertThat(response.status()).isEqualTo("DISMISSED");
        assertThat(response.readAt()).isNull();
        assertThat(response.dismissedAt()).isEqualTo(NOW);
        assertThat(response.updatedAt()).isEqualTo(NOW);
        assertThat(results).containsExactly(AlertStatusUpdate.Result.UPDATED);
    }

    @Test
    void readToDismissedPreservesReadAt() {
        Instant firstReadAt = Instant.parse("2026-08-01T10:00:00Z");
        HealthAlertDocument alert = withLifecycle(
                alert("alert-1", "READ", "LOW", "PROFILE", CREATED_AT),
                "READ", firstReadAt, null, firstReadAt);
        when(readRepository.findByUidAndAlertId("uid-123", "alert-1")).thenReturn(Optional.of(alert));
        storedAs(alert);

        var response = service.updateStatus(PRINCIPAL, "alert-1", "DISMISSED");

        assertThat(response.readAt()).isEqualTo(firstReadAt);
        assertThat(response.dismissedAt()).isEqualTo(NOW);
        assertThat(response.updatedAt()).isEqualTo(NOW);
        assertThat(results).containsExactly(AlertStatusUpdate.Result.UPDATED);
    }

    @Test
    void dismissedToDismissedIsIdempotent() {
        Instant dismissedAt = Instant.parse("2026-08-02T10:00:00Z");
        HealthAlertDocument alert = withLifecycle(
                alert("alert-1", "DISMISSED", "LOW", "SYSTEM", CREATED_AT),
                "DISMISSED", null, dismissedAt, dismissedAt);
        when(readRepository.findByUidAndAlertId("uid-123", "alert-1")).thenReturn(Optional.of(alert));
        storedAs(alert);

        var response = service.updateStatus(PRINCIPAL, "alert-1", "DISMISSED");

        assertThat(response.dismissedAt()).isEqualTo(dismissedAt);
        assertThat(response.updatedAt()).isEqualTo(dismissedAt);
        assertThat(results).containsExactly(AlertStatusUpdate.Result.UNCHANGED);
    }

    @Test
    void dismissedToReadIsRejectedWithoutWriting() {
        HealthAlertDocument alert = withLifecycle(
                alert("alert-1", "DISMISSED", "LOW", "SYSTEM", CREATED_AT),
                "DISMISSED", null, CREATED_AT.plusSeconds(60), CREATED_AT.plusSeconds(60));
        when(readRepository.findByUidAndAlertId("uid-123", "alert-1")).thenReturn(Optional.of(alert));
        storedAs(alert);

        assertThatThrownBy(() -> service.updateStatus(PRINCIPAL, "alert-1", "READ"))
                .isInstanceOf(InvalidAlertStatusTransitionException.class)
                .hasMessage("Dismissed alerts cannot be marked as read.");
        assertThat(results).containsExactly(AlertStatusUpdate.Result.REJECTED);
    }

    @Test
    void readRequestRacingWithADismissKeepsDismissedTerminal() {
        HealthAlertDocument seenAtLookup = alert("alert-1", "UNREAD", "MEDIUM", "MEDICAL_REPORT", CREATED_AT);
        HealthAlertDocument dismissedMeanwhile = withLifecycle(
                seenAtLookup, "DISMISSED", null, CREATED_AT.plusSeconds(30), CREATED_AT.plusSeconds(30));
        when(readRepository.findByUidAndAlertId("uid-123", "alert-1")).thenReturn(Optional.of(seenAtLookup));
        storedAs(dismissedMeanwhile);

        assertThatThrownBy(() -> service.updateStatus(PRINCIPAL, "alert-1", "READ"))
                .isInstanceOf(InvalidAlertStatusTransitionException.class);
        assertThat(results).containsExactly(AlertStatusUpdate.Result.REJECTED);
    }

    @Test
    void dismissRacingWithAReadUsesTheStateInsideTheTransaction() {
        HealthAlertDocument seenAtLookup = alert("alert-1", "UNREAD", "MEDIUM", "MEDICAL_REPORT", CREATED_AT);
        Instant readMeanwhile = CREATED_AT.plusSeconds(30);
        when(readRepository.findByUidAndAlertId("uid-123", "alert-1")).thenReturn(Optional.of(seenAtLookup));
        storedAs(withLifecycle(seenAtLookup, "READ", readMeanwhile, null, readMeanwhile));

        var response = service.updateStatus(PRINCIPAL, "alert-1", "DISMISSED");

        assertThat(response.status()).isEqualTo("DISMISSED");
        assertThat(response.readAt()).isEqualTo(readMeanwhile);
        assertThat(response.dismissedAt()).isEqualTo(NOW);
    }

    @Test
    void alertDeletedBetweenLookupAndUpdateIsNotFoundNotAServerError() {
        when(readRepository.findByUidAndAlertId("uid-123", "alert-1"))
                .thenReturn(Optional.of(alert("alert-1", "UNREAD", "MEDIUM", "MEDICAL_REPORT", CREATED_AT)));
        when(writeRepository.updateStatus(eq("doc-alert-1"), eq("uid-123"), any()))
                .thenReturn(AlertStatusUpdate.notFound());

        assertThatThrownBy(() -> service.updateStatus(PRINCIPAL, "alert-1", "READ"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Health alert not found.");
    }

    @Test
    void rejectsUnreadUnknownBlankAndNullRequestedStatusesBeforeLookup() {
        for (String status : new String[]{"UNREAD", "ARCHIVED", "", " ", null}) {
            assertThatThrownBy(() -> service.updateStatus(PRINCIPAL, "alert-1", status))
                    .isInstanceOf(InvalidFilterException.class)
                    .hasMessage("Status must be READ or DISMISSED.");
        }
        verifyNoInteractions(readRepository, writeRepository);
    }

    @Test
    void missingOwnedAlertReturnsNotFoundWithoutWriting() {
        when(readRepository.findByUidAndAlertId("uid-123", "missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateStatus(PRINCIPAL, "missing", "READ"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Health alert not found.");
        verifyNoInteractions(writeRepository);
    }

    @Test
    void statusLookupUsesOnlyAuthenticatedUidForOwnershipIsolation() {
        when(readRepository.findByUidAndAlertId("uid-123", "other-user-alert")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateStatus(PRINCIPAL, "other-user-alert", "DISMISSED"))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(readRepository).findByUidAndAlertId("uid-123", "other-user-alert");
        verifyNoInteractions(writeRepository);
    }

    @Test
    void createIfAbsentBuildsUnreadAlertWithDeterministicLifecycleTimestamps() {
        HealthAlertCreationRequest request = creationRequest(
                "uid-123", "ABNORMAL_BIOMARKER", "MEDICAL_REPORT", "rep-1");
        when(writeRepository.createIfAbsent(org.mockito.ArgumentMatchers.any())).thenReturn(true);

        assertThat(service.createIfAbsent(request)).isTrue();

        ArgumentCaptor<HealthAlertDocument> captor = ArgumentCaptor.forClass(HealthAlertDocument.class);
        verify(writeRepository).createIfAbsent(captor.capture());
        HealthAlertDocument document = captor.getValue();
        assertThat(document.firestoreDocumentId()).isEqualTo(document.alertId());
        assertThat(document.alertId()).startsWith("alert_");
        assertThat(document.uid()).isEqualTo("uid-123");
        assertThat(document.reasonCode()).isEqualTo("ABNORMAL_BIOMARKER");
        assertThat(document.status()).isEqualTo("UNREAD");
        assertThat(document.readAt()).isNull();
        assertThat(document.dismissedAt()).isNull();
        assertThat(document.createdAt()).isEqualTo(NOW);
        assertThat(document.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void dedupIdentityIsStableAndSeparatesReasonReportAndOwner() {
        service.createIfAbsent(creationRequest(
                "uid-123", "REPORT_PROCESSING_FAILED", "MEDICAL_REPORT", "rep-1"));
        service.createIfAbsent(creationRequest(
                "uid-123", "REPORT_PROCESSING_FAILED", "MEDICAL_REPORT", "rep-1"));
        service.createIfAbsent(creationRequest(
                "uid-123", "REPORT_UNSUPPORTED", "MEDICAL_REPORT", "rep-1"));
        service.createIfAbsent(creationRequest(
                "uid-123", "REPORT_PROCESSING_FAILED", "MEDICAL_REPORT", "rep-2"));
        service.createIfAbsent(creationRequest(
                "other-uid", "REPORT_PROCESSING_FAILED", "MEDICAL_REPORT", "rep-1"));

        ArgumentCaptor<HealthAlertDocument> captor = ArgumentCaptor.forClass(HealthAlertDocument.class);
        verify(writeRepository, times(5)).createIfAbsent(captor.capture());
        List<String> ids = captor.getAllValues().stream().map(HealthAlertDocument::alertId).toList();
        assertThat(ids.get(0)).isEqualTo(ids.get(1));
        assertThat(ids.get(2)).isNotEqualTo(ids.get(0));
        assertThat(ids.get(3)).isNotEqualTo(ids.get(0));
        assertThat(ids.get(4)).isNotEqualTo(ids.get(0));
    }

    @Test
    void repeatedCreationReturnsDeduplicatedRepositoryOutcome() {
        HealthAlertCreationRequest request = creationRequest(
                "uid-123", "REPORT_PROCESSING_FAILED", "MEDICAL_REPORT", "rep-1");
        when(writeRepository.createIfAbsent(org.mockito.ArgumentMatchers.any()))
                .thenReturn(true, false);

        assertThat(service.createIfAbsent(request)).isTrue();
        assertThat(service.createIfAbsent(request)).isFalse();

        ArgumentCaptor<HealthAlertDocument> captor = ArgumentCaptor.forClass(HealthAlertDocument.class);
        verify(writeRepository, times(2)).createIfAbsent(captor.capture());
        assertThat(captor.getAllValues().get(0).alertId())
                .isEqualTo(captor.getAllValues().get(1).alertId());
        verify(deliveryService, times(1)).deliver(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void newlyCreatedLowDoesNotAttemptPush() {
        when(writeRepository.createIfAbsent(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        HealthAlertCreationRequest request = new HealthAlertCreationRequest(
                "uid-123", "REPORT_UNSUPPORTED", "Title", "Message", "LOW", "MEDICAL_REPORT", "rep-1");

        assertThat(service.createIfAbsent(request)).isTrue();

        verifyNoInteractions(deliveryService);
    }

    @Test
    void newlyCreatedMediumAndHighEachAttemptPushOnce() {
        when(writeRepository.createIfAbsent(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        HealthAlertCreationRequest medium = creationRequest(
                "uid-123", "ABNORMAL_BIOMARKER", "MEDICAL_REPORT", "rep-1");
        HealthAlertCreationRequest high = new HealthAlertCreationRequest(
                "uid-123", "ABNORMAL_BIOMARKER", "Title", "Message", "HIGH", "MEDICAL_REPORT", "rep-2");

        assertThat(service.createIfAbsent(medium)).isTrue();
        assertThat(service.createIfAbsent(high)).isTrue();

        ArgumentCaptor<HealthAlertDocument> captor = ArgumentCaptor.forClass(HealthAlertDocument.class);
        verify(deliveryService, times(2)).deliver(captor.capture());
        assertThat(captor.getAllValues()).extracting(HealthAlertDocument::severity)
                .containsExactly("MEDIUM", "HIGH");
    }

    @Test
    void deduplicatedHighDoesNotDeliver() {
        when(writeRepository.createIfAbsent(org.mockito.ArgumentMatchers.any())).thenReturn(false);
        HealthAlertCreationRequest high = new HealthAlertCreationRequest(
                "uid-123", "ABNORMAL_BIOMARKER", "Title", "Message", "HIGH", "MEDICAL_REPORT", "rep-2");

        assertThat(service.createIfAbsent(high)).isFalse();

        verifyNoInteractions(deliveryService);
    }

    @Test
    void deliveryExceptionCannotUndoSuccessfulPersistence() {
        when(writeRepository.createIfAbsent(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        doThrow(new IllegalStateException("provider failure"))
                .when(deliveryService).deliver(org.mockito.ArgumentMatchers.any());

        assertThat(service.createIfAbsent(creationRequest(
                "uid-123", "ABNORMAL_BIOMARKER", "MEDICAL_REPORT", "rep-1"))).isTrue();

        verify(writeRepository).createIfAbsent(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void sourceCleanupDelegatesExactOwnedScopeAndRetainedReasons() {
        service.deleteBySourceExceptReasonCodes(
                "uid-123", "MEDICAL_REPORT", "rep-1", java.util.Set.of("ABNORMAL_BIOMARKER"));

        verify(writeRepository).deleteByUidAndSourceExceptReasonCodes(
                "uid-123", "MEDICAL_REPORT", "rep-1", java.util.Set.of("ABNORMAL_BIOMARKER"));
    }

    /** Stubs the transactional update as if {@code stored} were the state read inside the transaction. */
    private void storedAs(HealthAlertDocument stored) {
        when(writeRepository.updateStatus(eq(stored.firestoreDocumentId()), eq("uid-123"), any()))
                .thenAnswer(invocation -> {
                    Function<HealthAlertDocument, AlertStatusUpdate> transition = invocation.getArgument(2);
                    AlertStatusUpdate update = transition.apply(stored);
                    results.add(update.result());
                    return update;
                });
    }

    private HealthAlertDocument alert(
            String alertId,
            String status,
            String severity,
            String sourceType,
            Instant createdAt
    ) {
        return new HealthAlertDocument(
                "doc-" + alertId,
                "uid-123",
                alertId,
                "ABNORMAL_BIOMARKER",
                "Title",
                "Message",
                severity,
                sourceType,
                null,
                status,
                createdAt,
                null,
                null,
                createdAt);
    }

    private HealthAlertCreationRequest creationRequest(
            String uid,
            String reasonCode,
            String sourceType,
            String sourceId
    ) {
        return new HealthAlertCreationRequest(
                uid,
                reasonCode,
                "Title",
                "Message",
                "MEDIUM",
                sourceType,
                sourceId);
    }

    private HealthAlertDocument withReasonCode(HealthAlertDocument alert, String reasonCode) {
        return new HealthAlertDocument(
                alert.firestoreDocumentId(), alert.uid(), alert.alertId(), reasonCode, alert.title(), alert.message(),
                alert.severity(), alert.sourceType(), alert.sourceId(), alert.status(), alert.createdAt(), alert.readAt(),
                alert.dismissedAt(), alert.updatedAt());
    }

    private HealthAlertDocument withLifecycle(
            HealthAlertDocument alert,
            String status,
            Instant readAt,
            Instant dismissedAt,
            Instant updatedAt
    ) {
        return new HealthAlertDocument(
                alert.firestoreDocumentId(), alert.uid(), alert.alertId(), alert.reasonCode(), alert.title(),
                alert.message(), alert.severity(), alert.sourceType(), alert.sourceId(), status, alert.createdAt(),
                readAt, dismissedAt, updatedAt);
    }
}
