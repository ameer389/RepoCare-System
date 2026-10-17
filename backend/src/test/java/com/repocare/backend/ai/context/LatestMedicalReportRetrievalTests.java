package com.repocare.backend.ai.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.device.DeviceService;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.HealthSummaryGenerationService;
import com.repocare.backend.healthsummary.HealthSummaryService;
import com.repocare.backend.firebase.repository.HealthSummaryReadRepository;
import com.repocare.backend.insight.ReportInsightService;
import com.repocare.backend.profile.ProfileService;
import com.repocare.backend.report.MedicalReportService;
import com.repocare.backend.report.dto.BiomarkerResponse;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorReadingService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LatestMedicalReportRetrievalTests {
    private static final AuthenticatedFirebasePrincipal OWNER =
            new AuthenticatedFirebasePrincipal("owner", null, null, false);
    private static final LocalDate DATE = LocalDate.parse("2026-06-01");
    private static final Instant TIME = Instant.parse("2026-06-01T12:00:00Z");
    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final MedicalReportService medical = mock(MedicalReportService.class);
    private final HealthSummaryGenerationService rebuild = mock(HealthSummaryGenerationService.class);
    private final HealthSummaryReadRepository summaryReads = mock(HealthSummaryReadRepository.class);
    private final HealthSummaryService summary = spy(new HealthSummaryService(rebuild, summaryReads));
    private final PersonalContextRetrievalService service = new PersonalContextRetrievalService(summary, medical,
            mock(ReportInsightService.class), mock(HealthAlertService.class), mock(SensorReadingService.class),
            mock(DeviceService.class), mock(ProfileService.class), reports);

    @Test
    void effectiveReportDateWinsOverUploadOrderAndOldReportsAreNotWindowedOut() {
        assertSelected("effective-newest", List.of(
                report("uploaded-last", "COMPLETED", DATE.minusDays(1), TIME.plusSeconds(100), TIME.plusSeconds(200)),
                report("effective-newest", "COMPLETED", DATE, TIME, TIME)));
    }

    @Test
    void fallbackUsesRiyadhCalendarDateRatherThanUtcDate() {
        assertSelected("fallback", List.of(
                report("dated", "COMPLETED", DATE, TIME.plusSeconds(100), TIME.plusSeconds(100)),
                report("fallback", "COMPLETED", null, Instant.parse("2026-06-01T22:00:00Z"), TIME)));
    }

    @Test
    void processedAtBreaksEffectiveDateTies() {
        assertSelected("processed-later", List.of(
                report("uploaded-later", "COMPLETED", DATE, TIME.plusSeconds(50), TIME),
                report("processed-later", "COMPLETED", DATE, TIME, TIME.plusSeconds(1))));
    }

    @Test
    void uploadedAtBreaksProcessedAtTies() {
        assertSelected("uploaded-later", List.of(
                report("uploaded-earlier", "COMPLETED", DATE, TIME, TIME),
                report("uploaded-later", "COMPLETED", DATE, TIME.plusSeconds(1), TIME)));
    }

    @Test
    void reportIdAscendingBreaksAllRemainingTies() {
        assertSelected("a", List.of(report("z", "COMPLETED", DATE, TIME, TIME),
                report("a", "COMPLETED", DATE, TIME, TIME)));
    }

    @Test
    void missingDatesAndTimestampsSortLast() {
        assertSelected("dated", List.of(report("undated", "COMPLETED", null, null, null),
                report("dated", "COMPLETED", DATE, null, null)));
    }

    @Test
    void nullProcessedAtSortsAfterAPresentProcessedAt() {
        assertSelected("processed", List.of(report("missing", "COMPLETED", DATE, TIME.plusSeconds(50), null),
                report("processed", "COMPLETED", DATE, TIME, TIME)));
    }

    @Test
    void nullUploadedAtSortsAfterAPresentUploadedAt() {
        assertSelected("uploaded", List.of(report("missing", "COMPLETED", DATE, null, TIME),
                report("uploaded", "COMPLETED", DATE, TIME, TIME)));
    }

    @Test
    void detailReadFailureDoesNotRetryOrSelectAnOlderReport() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("latest", "COMPLETED", DATE, TIME, TIME),
                report("older", "COMPLETED", DATE.minusDays(1), TIME, TIME)));
        var failure = new FirestorePersistenceException("Synthetic detail read failure");
        when(medical.getReport(OWNER, "latest")).thenThrow(failure);
        assertThatThrownBy(() -> service.retrieveLatestMedicalReport(OWNER)).isSameAs(failure);
        verify(medical).getReport(OWNER, "latest");
        verifyNoMoreInteractions(medical);
        verifyNoInteractions(summary, rebuild, summaryReads);
    }

    @Test
    void reportsOlderThanTheSummaryEvidenceWindowRemainEligible() {
        assertSelected("old", List.of(report("old", "COMPLETED", DATE.minusYears(4), TIME, TIME)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROCESSING", "UPLOADED", "FAILED", "REJECTED", "PARTIAL"})
    void nonCompletedReportsAreNeverSelected(String status) {
        assertSelected("completed", List.of(report("newer", status, DATE.plusDays(1), TIME, TIME),
                report("completed", "COMPLETED", DATE, TIME, TIME)));
    }

    @Test
    void noCompletedReportFailsWithoutSummaryFallback() {
        when(reports.findByUidOrderByUploadedAtDesc("owner"))
                .thenReturn(List.of(report("pending", "PROCESSING", DATE, TIME, TIME)));
        assertThatThrownBy(() -> service.retrieveLatestMedicalReport(OWNER))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Medical report not found.");
        verifyNoInteractions(medical, summary, rebuild, summaryReads);
    }

    @Test
    void anEmptyOwnedListIsUnavailable() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of());
        assertThatThrownBy(() -> service.retrieveLatestMedicalReport(OWNER))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(medical, summary, rebuild, summaryReads);
    }

    @Test
    void selectedReportIsRevalidatedAndAllMedicalFieldsArePreserved() {
        when(reports.findByUidOrderByUploadedAtDesc("owner"))
                .thenReturn(List.of(report("latest", "COMPLETED", DATE, TIME, TIME)));
        when(medical.getReport(OWNER, "latest")).thenReturn(detail("latest", "COMPLETED"));

        var context = service.retrieveLatestMedicalReport(OWNER);

        assertThat(context.contextType()).isEqualTo("MEDICAL_REPORT");
        assertThat(context.contextId()).isEqualTo("latest");
        var payload = (MedicalReportContext) context.payload();
        assertThat(payload.biomarkers()).containsExactly(new MedicalReportBiomarkerContext("HGB", "Hemoglobin",
                "CBC", 13.5, "GT", "g/dL", 12.0, 16.0, "RANGE", "NORMAL"));
        var order = inOrder(reports, medical);
        order.verify(reports).findByUidOrderByUploadedAtDesc("owner");
        order.verify(medical).getReport(OWNER, "latest");
        verifyNoMoreInteractions(reports, medical);
        verifyNoInteractions(summary, rebuild, summaryReads);
    }

    @Test
    void repositoryFailureNeverFallsBackToAStoredSummaryPointer() {
        var failure = new FirestorePersistenceException("Synthetic read failure");
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenThrow(failure);
        assertThatThrownBy(() -> service.retrieveLatestMedicalReport(OWNER)).isSameAs(failure);
        verifyNoInteractions(medical, summary, rebuild, summaryReads);
    }

    @Test
    void foreignDocumentIsNotUsedEvenIfReturnedByTheReadBoundary() {
        var foreign = report("foreign", "COMPLETED", DATE, TIME, TIME);
        foreign = new MedicalReportDocument(foreign.firestoreDocumentId(), "other-owner", foreign.reportId(),
                foreign.reportName(), null, List.of(), foreign.status(), DATE, TIME, TIME, null, null, null,
                null, null, null, null, null, null, List.of(), null, null);
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(foreign));
        assertThatThrownBy(() -> service.retrieveLatestMedicalReport(OWNER))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(medical, summary, rebuild, summaryReads);
    }

    @Test
    void deletionOrOwnershipFailureDoesNotTryTheOlderReport() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("latest", "COMPLETED", DATE, TIME, TIME),
                report("older", "COMPLETED", DATE.minusDays(1), TIME, TIME)));
        var failure = new ResourceNotFoundException("Medical report not found.");
        when(medical.getReport(OWNER, "latest")).thenThrow(failure);
        assertThatThrownBy(() -> service.retrieveLatestMedicalReport(OWNER)).isSameAs(failure);
        verify(medical).getReport(OWNER, "latest");
        verifyNoMoreInteractions(medical);
        verifyNoInteractions(summary, rebuild, summaryReads);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROCESSING", "FAILED", "PARTIAL"})
    void invalidatedSelectedReportFailsClosed(String status) {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("latest", "COMPLETED", DATE, TIME, TIME),
                report("older", "COMPLETED", DATE.minusDays(1), TIME, TIME)));
        when(medical.getReport(OWNER, "latest")).thenReturn(detail("latest", status));
        assertThatThrownBy(() -> service.retrieveLatestMedicalReport(OWNER))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(medical).getReport(OWNER, "latest");
        verifyNoMoreInteractions(medical);
        verifyNoInteractions(summary, rebuild, summaryReads);
    }

    private void assertSelected(String id, List<MedicalReportDocument> candidates) {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(candidates);
        when(medical.getReport(OWNER, id)).thenReturn(detail(id, "COMPLETED"));
        assertThat(service.retrieveLatestMedicalReport(OWNER).contextId()).isEqualTo(id);
        verify(reports).findByUidOrderByUploadedAtDesc("owner");
        verify(medical).getReport(OWNER, id);
        verifyNoMoreInteractions(reports, medical);
        verifyNoInteractions(summary, rebuild, summaryReads);
    }

    private MedicalReportDocument report(String id, String status, LocalDate date, Instant uploaded, Instant processed) {
        return new MedicalReportDocument(id, "owner", id, "Synthetic report", null, List.of(), status, date,
                uploaded, processed, null, null, "NEVER_EMBED_RAW_TEXT", null, null, null, null, null,
                null, List.of(), null, null);
    }

    private GetMedicalReportResponse detail(String id, String status) {
        return new GetMedicalReportResponse(id, "Synthetic report", "CBC", List.of("CBC"), status, DATE, TIME, TIME,
                List.of(new BiomarkerResponse("HGB", "Hemoglobin", "CBC", 13.5, "GT", "g/dL",
                        12.0, 16.0, "RANGE", "NORMAL", 1)));
    }
}
