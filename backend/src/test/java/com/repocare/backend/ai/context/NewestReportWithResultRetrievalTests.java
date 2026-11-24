package com.repocare.backend.ai.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.device.DeviceService;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.HealthSummaryService;
import com.repocare.backend.profile.ProfileService;
import com.repocare.backend.report.MedicalReportService;
import com.repocare.backend.report.dto.BiomarkerResponse;
import com.repocare.backend.report.dto.GetMedicalReportResponse;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorReadingService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Q3 D: the newest COMPLETED report of the owner holding a value for one biomarker, bounded and revalidated. */
class NewestReportWithResultRetrievalTests {
    private static final AuthenticatedFirebasePrincipal OWNER =
            new AuthenticatedFirebasePrincipal("owner", null, null, false);
    private static final LocalDate DATE = LocalDate.parse("2026-10-01");
    private static final Instant TIME = Instant.parse("2026-10-01T12:00:00Z");
    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final MedicalReportService medical = mock(MedicalReportService.class);
    private final HealthSummaryService summary = mock(HealthSummaryService.class);
    private final PersonalContextRetrievalService service = new PersonalContextRetrievalService(summary, medical,
            mock(HealthAlertService.class), mock(SensorReadingService.class),
            mock(DeviceService.class), mock(ProfileService.class), reports);

    @Test
    void newestCompletedOwnedReportHoldingAValueIsSelectedAndRevalidated() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("lipid-latest", "owner", "COMPLETED", DATE, row("TOTAL_CHOLESTEROL", 190.0)),
                report("cbc-missing-value", "owner", "COMPLETED", DATE.minusDays(5), row("HGB", null)),
                report("cbc-pending", "owner", "PROCESSING", DATE.minusDays(6), row("HGB", 13.0)),
                report("cbc-foreign", "intruder", "COMPLETED", DATE.minusDays(7), row("HGB", 12.0)),
                report("cbc-older", "owner", "COMPLETED", DATE.minusDays(30), row("Hemoglobin", 14.5)),
                report("cbc-oldest", "owner", "COMPLETED", DATE.minusDays(90), row("HGB", 15.0))));
        when(medical.getReport(OWNER, "cbc-older")).thenReturn(detail("cbc-older", "COMPLETED"));

        var found = service.retrieveNewestMedicalReportWith(OWNER, "HGB");

        assertThat(found).get().extracting(RetrievedPersonalContext::contextId).isEqualTo("cbc-older");
        verify(reports).findByUidOrderByUploadedAtDesc("owner");
        verify(medical).getReport(OWNER, "cbc-older");
        verifyNoMoreInteractions(reports, medical);
        verifyNoInteractions(summary);
    }

    @Test
    void searchIsBoundedToTheTwentyNewestCompletedReports() {
        var candidates = new ArrayList<MedicalReportDocument>();
        for (int i = 0; i < 20; i++) candidates.add(report("lipid-" + i, "owner", "COMPLETED", DATE.minusDays(i),
                row("TOTAL_CHOLESTEROL", 190.0)));
        candidates.add(report("cbc-21st", "owner", "COMPLETED", DATE.minusDays(40), row("HGB", 14.5)));
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(candidates);

        assertThat(service.retrieveNewestMedicalReportWith(OWNER, "HGB")).isEmpty();
        assertThat(PersonalContextRetrievalService.MAX_REPORTS_SEARCHED_FOR_RESULT).isEqualTo(20);
        verifyNoInteractions(medical, summary);
    }

    @Test
    void noReportHoldingTheResultIsEmptyWithoutAnyDetailRead() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("lipid", "owner", "COMPLETED", DATE, row("TOTAL_CHOLESTEROL", 190.0))));
        assertThat(service.retrieveNewestMedicalReportWith(OWNER, "HGB")).isEmpty();
        verifyNoInteractions(medical, summary);
    }

    @Test
    void invalidatedSelectedReportFailsClosedInsteadOfTryingAnotherOne() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("cbc-newer", "owner", "COMPLETED", DATE, row("HGB", 14.5)),
                report("cbc-older", "owner", "COMPLETED", DATE.minusDays(30), row("HGB", 13.0))));
        when(medical.getReport(OWNER, "cbc-newer")).thenReturn(detail("cbc-newer", "PROCESSING"));
        assertThatThrownBy(() -> service.retrieveNewestMedicalReportWith(OWNER, "HGB"))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(medical).getReport(OWNER, "cbc-newer");
        verifyNoMoreInteractions(medical);
    }

    @Test
    void noCompletedReportIsADistinctNotFoundWithTheSameMessage() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("pending", "owner", "PROCESSING", DATE, row("HGB", 14.5))));
        assertThatThrownBy(() -> service.retrieveLatestMedicalReport(OWNER))
                .isInstanceOf(NoCompletedMedicalReportException.class)
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Medical report not found.");
        verifyNoInteractions(medical, summary);
    }

    @Test
    void aSelectedLatestReportThatFailsRevalidationIsAPlainNotFound() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("latest", "owner", "COMPLETED", DATE, row("HGB", 14.5))));
        when(medical.getReport(OWNER, "latest")).thenReturn(detail("latest", "PROCESSING"));
        assertThatThrownBy(() -> service.retrieveLatestMedicalReport(OWNER))
                .isInstanceOf(ResourceNotFoundException.class)
                .isNotInstanceOf(NoCompletedMedicalReportException.class);
    }

    private static MedicalReportDocument report(String id, String uid, String status, LocalDate date, BiomarkerDocument row) {
        return new MedicalReportDocument(id, uid, id, "Synthetic report", null, List.of(), status, date,
                TIME, TIME, null, null, "NEVER_EMBED_RAW_TEXT", null, null, null, null, null, null, List.of(row), null, null);
    }

    // Legacy stored code "Hemoglobin" maps to HGB through the chat stored-code table.
    private static BiomarkerDocument row(String code, Double value) {
        return new BiomarkerDocument(code, code, DetectedReportType.CBC, value, null, "g/dL", null, null, null,
                null, null, null, 1);
    }

    private static GetMedicalReportResponse detail(String id, String status) {
        return new GetMedicalReportResponse(id, "Synthetic report", "CBC", List.of("CBC"), status, DATE, TIME, TIME,
                List.of(new BiomarkerResponse("HGB", "Hemoglobin", "CBC", 14.5, "EQ", "g/dL", 13.0, 17.0, "RANGE", "NORMAL", 1)));
    }
}
