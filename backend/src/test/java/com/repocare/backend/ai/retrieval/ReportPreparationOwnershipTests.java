package com.repocare.backend.ai.retrieval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.device.DeviceService;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.HealthSummaryService;
import com.repocare.backend.insight.ReportInsightService;
import com.repocare.backend.profile.ProfileService;
import com.repocare.backend.report.MedicalReportService;
import com.repocare.backend.report.dto.*;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorReadingService;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportPreparationOwnershipTests {
    private final AuthenticatedFirebasePrincipal owner = new AuthenticatedFirebasePrincipal("owner", null, null, true);
    private final MedicalReportService medical = mock(MedicalReportService.class);
    private final MedicalReportReadRepository reads = mock(MedicalReportReadRepository.class);
    private final HealthSummaryService summary = mock(HealthSummaryService.class);
    private final ReportInsightService insights = mock(ReportInsightService.class);
    private final ResponseContextPreparationService preparation = new ResponseContextPreparationService(
            new PersonalContextRetrievalService(summary, medical, insights, mock(HealthAlertService.class),
                    mock(SensorReadingService.class), mock(DeviceService.class), mock(ProfileService.class), reads), new ObjectMapper());
    private final LocalDate date = LocalDate.of(2026, 10, 1);

    @ParameterizedTest
    @ValueSource(strings = {"foreign", "deleted", "missing"})
    void ownedReadFailureNeverSelectsAnotherReport(String id) {
        when(medical.getReport(owner, id)).thenThrow(new ResourceNotFoundException("Medical report not found."));
        assertThatThrownBy(() -> preparation.prepareReport(new RetrievalRequest(owner, "Summarize this report", "MEDICAL_REPORT", id), List.of()))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(medical).getReport(owner, id);
        verifyNoMoreInteractions(medical);
        verifyNoInteractions(reads, summary, insights);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROCESSING", "FAILED", "UPLOADED"})
    void incompleteReportsAreRejectedByExistingContextService(String status) {
        when(medical.getReport(owner, "report")).thenReturn(detail("report", status));
        assertThatThrownBy(() -> preparation.prepareReport(new RetrievalRequest(owner, "Summarize this report", "MEDICAL_REPORT", "report"), List.of()))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(reads, summary, insights);
    }

    @Test
    void latestSelectionKeepsEffectiveDateOrderingAndRevalidatesDetail() {
        when(reads.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("uploaded-last", date.minusDays(1), Instant.parse("2026-10-03T12:00:00Z")),
                report("effective-latest", date, Instant.parse("2026-10-01T12:00:00Z"))));
        when(medical.getReport(owner, "effective-latest")).thenReturn(detail("effective-latest", "COMPLETED"));
        var result = preparation.prepareReport(new RetrievalRequest(owner, "Summarize my latest report", null, null), List.of());
        assertThat(result.context().coverage().complete()).isTrue();
        assertThat(result.localReferences().get("R1").contextId()).isEqualTo("effective-latest");
        verify(medical).getReport(owner, "effective-latest");
        verifyNoMoreInteractions(medical);
        verifyNoInteractions(summary, insights);
    }

    @Test
    void deletedLatestDetailDoesNotFallBackToOlderReport() {
        when(reads.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("latest", date, Instant.EPOCH), report("older", date.minusDays(1), Instant.EPOCH)));
        when(medical.getReport(owner, "latest")).thenThrow(new ResourceNotFoundException("Medical report not found."));
        assertThatThrownBy(() -> preparation.prepareReport(new RetrievalRequest(owner, "Summarize my latest report", null, null), List.of()))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(medical).getReport(owner, "latest");
        verifyNoMoreInteractions(medical);
        verifyNoInteractions(summary, insights);
    }

    private GetMedicalReportResponse detail(String id, String status) {
        return new GetMedicalReportResponse(id, "PRIVATE_NAME", "CBC", List.of("CBC"), status, date, Instant.EPOCH, Instant.EPOCH,
                List.of(new BiomarkerResponse("HGB", "Hemoglobin", "CBC", 13.5, "GT", "g/dL", 12.0, 16.0, "RANGE", "NORMAL", 1)));
    }
    private MedicalReportDocument report(String id, LocalDate reportDate, Instant uploaded) {
        return new MedicalReportDocument(id, "owner", id, "PRIVATE_NAME", null, List.of(), "COMPLETED", reportDate,
                uploaded, uploaded, null, null, "RAW_OCR_SECRET", null, null, null, null, null, null, List.of(), null, null);
    }
}
