package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.repocare.backend.alert.HealthAlertCreationRequest;
import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.firebase.repository.HealthAlertWriteRepository;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import java.util.Optional;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class MedicalReportAlertIntegrationServiceTests {

    private final HealthAlertService healthAlertService = mock(HealthAlertService.class);
    private final MedicalReportReadRepository reportReadRepository = existingReports();
    private final MedicalReportAlertIntegrationService service =
            new MedicalReportAlertIntegrationService(healthAlertService, reportReadRepository);

    @Test
    void oneDistinctAbnormalCodeCreatesOneMediumAggregateAlert() {
        service.reconcileCompleted("uid-1", "rep-1", List.of(biomarker("HGB", "LOW")));

        HealthAlertCreationRequest request = createdRequest();
        assertThat(request.reasonCode()).isEqualTo("ABNORMAL_BIOMARKER");
        assertThat(request.severity()).isEqualTo("MEDIUM");
        assertThat(request.title()).isEqualTo("Medical report needs attention");
        assertThat(request.message()).isEqualTo("1 result in this report is outside its reference range.");
        assertThat(request.sourceType()).isEqualTo("MEDICAL_REPORT");
        assertThat(request.sourceId()).isEqualTo("rep-1");
    }

    @Test
    void threeDistinctAbnormalCodesRemainMedium() {
        service.reconcileCompleted("uid-1", "rep-1", List.of(
                biomarker("ALT", "HIGH"),
                biomarker("AST", "LOW"),
                biomarker("ALP", "HIGH")));

        HealthAlertCreationRequest request = createdRequest();
        assertThat(request.severity()).isEqualTo("MEDIUM");
        assertThat(request.message()).isEqualTo("3 results in this report are outside their reference ranges.");
    }

    @Test
    void fourDistinctAbnormalCodesUseHighApplicationPriority() {
        service.reconcileCompleted("uid-1", "rep-1", List.of(
                biomarker("ALT", "HIGH"),
                biomarker("AST", "LOW"),
                biomarker("ALP", "HIGH"),
                biomarker("GGT", "LOW")));

        assertThat(createdRequest().severity()).isEqualTo("HIGH");
    }

    @Test
    void duplicateCanonicalCodeCountsOnceEvenWithLowAndHighRows() {
        service.reconcileCompleted("uid-1", "rep-1", List.of(
                biomarker("HGB", "LOW"),
                biomarker("HGB", "HIGH"),
                biomarker("WBC", "NORMAL")));

        assertThat(createdRequest().message())
                .isEqualTo("1 result in this report is outside its reference range.");
    }

    @Test
    void normalNullAndUnclassifiedFlagsDoNotCountOrInferFromValuesAndReferences() {
        BiomarkerDocument numericallyOutsideButNormal = new BiomarkerDocument(
                "ALT", "ALT", DetectedReportType.LFT, 9999.0, ValueComparator.GT, "U/L",
                0.0, 40.0, ReferenceRule.LTE, ReferenceSource.REPORT, "<=40", "NORMAL", 1);
        service.reconcileCompleted("uid-1", "rep-1", List.of(
                numericallyOutsideButNormal,
                biomarker("AST", null)));

        verify(healthAlertService).deleteBySourceExceptReasonCodes(
                "uid-1", "MEDICAL_REPORT", "rep-1", Set.of());
        verify(healthAlertService, never()).createIfAbsent(any());
    }

    @Test
    void failedAndUnsupportedMappingsUseApprovedDeterministicContent() {
        service.reconcileFailed("uid-1", "rep-failed");
        service.reconcileUnsupported("uid-1", "rep-unsupported");

        ArgumentCaptor<HealthAlertCreationRequest> captor = ArgumentCaptor.forClass(HealthAlertCreationRequest.class);
        verify(healthAlertService, org.mockito.Mockito.times(2)).createIfAbsent(captor.capture());
        assertThat(captor.getAllValues()).containsExactly(
                new HealthAlertCreationRequest(
                        "uid-1", "REPORT_PROCESSING_FAILED", "Report processing failed",
                        "We couldn't process this medical report. You can try again.",
                        "MEDIUM", "MEDICAL_REPORT", "rep-failed"),
                new HealthAlertCreationRequest(
                        "uid-1", "REPORT_UNSUPPORTED", "Report type not supported",
                        "This medical report does not contain a supported report type.",
                        "LOW", "MEDICAL_REPORT", "rep-unsupported"));
    }

    @Test
    void finalStateRemovesIncompatibleReasonsBeforeEnsuringDesiredAlert() {
        service.reconcileFailed("uid-1", "rep-1");

        InOrder order = inOrder(healthAlertService);
        order.verify(healthAlertService).deleteBySourceExceptReasonCodes(
                "uid-1", "MEDICAL_REPORT", "rep-1", Set.of());
        order.verify(healthAlertService).createIfAbsent(any());
    }

    @Test
    void retryAndDeleteCleanupAreSourceScoped() {
        service.clearForRetry("uid-1", "rep-1");
        service.clearForDeletedReport("uid-1", "rep-2");

        verify(healthAlertService).deleteBySourceExceptReasonCodes(
                "uid-1", "MEDICAL_REPORT", "rep-1", Set.of());
        verify(healthAlertService).deleteBySourceExceptReasonCodes(
                "uid-1", "MEDICAL_REPORT", "rep-2", Set.of());
    }

    @Test
    void failedRetryCanCreateFreshUnreadFailureAlertAfterCleanup() {
        service.clearForRetry("uid-1", "rep-1");
        service.reconcileFailed("uid-1", "rep-1");

        verify(healthAlertService, org.mockito.Mockito.times(2)).deleteBySourceExceptReasonCodes(
                "uid-1", "MEDICAL_REPORT", "rep-1", Set.of());
        assertThat(createdRequest().reasonCode()).isEqualTo("REPORT_PROCESSING_FAILED");
    }

    @Test
    void finalFailedReplacesReadFailureAlertWithFreshUnreadLifecycle() {
        Instant originalCreatedAt = Instant.parse("2026-06-20T08:00:00Z");
        AtomicReference<HealthAlertDocument> storedAlert = new AtomicReference<>(new HealthAlertDocument(
                "old-document",
                "uid-1",
                "old-alert",
                "REPORT_PROCESSING_FAILED",
                "Report processing failed",
                "Old message",
                "MEDIUM",
                "MEDICAL_REPORT",
                "rep-1",
                "READ",
                originalCreatedAt,
                Instant.parse("2026-06-20T09:00:00Z"),
                null,
                Instant.parse("2026-06-20T09:00:00Z")));
        HealthAlertWriteRepository writeRepository = mock(HealthAlertWriteRepository.class);
        doAnswer(invocation -> {
            storedAlert.set(null);
            return null;
        }).when(writeRepository).deleteByUidAndSourceExceptReasonCodes(
                "uid-1", "MEDICAL_REPORT", "rep-1", Set.of());
        org.mockito.Mockito.when(writeRepository.createIfAbsent(any(HealthAlertDocument.class)))
                .thenAnswer(invocation -> {
                    HealthAlertDocument created = invocation.getArgument(0);
                    return storedAlert.compareAndSet(null, created);
                });
        HealthAlertService realAlertService = new HealthAlertService(
                mock(HealthAlertReadRepository.class), writeRepository,
                mock(com.repocare.backend.alert.HealthAlertNotificationDeliveryService.class));

        new MedicalReportAlertIntegrationService(realAlertService, existingReports()).reconcileFailed("uid-1", "rep-1");

        HealthAlertDocument refreshed = storedAlert.get();
        assertThat(refreshed.status()).isEqualTo("UNREAD");
        assertThat(refreshed.readAt()).isNull();
        assertThat(refreshed.dismissedAt()).isNull();
        assertThat(refreshed.createdAt()).isEqualTo(refreshed.updatedAt());
        assertThat(refreshed.createdAt()).isAfter(originalCreatedAt);
        assertThat(refreshed.reasonCode()).isEqualTo("REPORT_PROCESSING_FAILED");
    }

    @Test
    void alertPersistenceFailureIsContained() {
        doThrow(new RuntimeException("alert store unavailable"))
                .when(healthAlertService)
                .deleteBySourceExceptReasonCodes(any(), any(), any(), any());

        assertThatCode(() -> service.reconcileFailed("uid-1", "rep-1"))
                .doesNotThrowAnyException();
    }

    @Test
    void outcomeAlertCreatedAfterTheReportWasDeletedIsRemovedAgain() {
        org.mockito.Mockito.when(reportReadRepository.findByUidAndReportId("uid-1", "rep-gone"))
                .thenReturn(Optional.empty());

        service.reconcileCompleted("uid-1", "rep-gone", List.of(biomarker("HGB", "LOW")));
        service.reconcileFailed("uid-1", "rep-gone");
        service.reconcileUnsupported("uid-1", "rep-gone");

        // Each outcome: clear incompatible alerts, create its alert, then remove everything for the deleted report.
        List<String> calls = org.mockito.Mockito.mockingDetails(healthAlertService).getInvocations().stream()
                .map(invocation -> invocation.getMethod().getName().equals("createIfAbsent")
                        ? "create"
                        : "delete except " + invocation.getArgument(3))
                .toList();
        assertThat(calls).containsExactly(
                "delete except [ABNORMAL_BIOMARKER]", "create", "delete except []",
                "delete except []", "create", "delete except []",
                "delete except [REPORT_UNSUPPORTED]", "create", "delete except []");
    }

    @Test
    void outcomeAlertForAnExistingReportIsKept() {
        service.reconcileFailed("uid-1", "rep-1");

        verify(healthAlertService).createIfAbsent(any());
        verify(healthAlertService, org.mockito.Mockito.times(1))
                .deleteBySourceExceptReasonCodes("uid-1", "MEDICAL_REPORT", "rep-1", Set.of());
        verify(reportReadRepository).findByUidAndReportId("uid-1", "rep-1");
    }

    private static MedicalReportReadRepository existingReports() {
        MedicalReportReadRepository repository = mock(MedicalReportReadRepository.class);
        org.mockito.Mockito.when(repository.findByUidAndReportId(any(), any()))
                .thenReturn(Optional.of(mock(MedicalReportDocument.class)));
        return repository;
    }

    private HealthAlertCreationRequest createdRequest() {
        ArgumentCaptor<HealthAlertCreationRequest> captor = ArgumentCaptor.forClass(HealthAlertCreationRequest.class);
        verify(healthAlertService).createIfAbsent(captor.capture());
        return captor.getValue();
    }

    private BiomarkerDocument biomarker(String code, String flag) {
        return new BiomarkerDocument(
                code,
                code,
                DetectedReportType.CBC,
                10.0,
                ValueComparator.EQ,
                "unit",
                1.0,
                9.0,
                ReferenceRule.RANGE,
                ReferenceSource.REPORT,
                "1 - 9",
                flag,
                1);
    }
}
