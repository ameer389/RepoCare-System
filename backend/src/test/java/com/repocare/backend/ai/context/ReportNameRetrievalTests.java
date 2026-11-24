package com.repocare.backend.ai.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.device.DeviceService;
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

/** Q7b: a typed report name selects one of this user's COMPLETED reports only; bounded and revalidated. */
class ReportNameRetrievalTests {
    private static final AuthenticatedFirebasePrincipal OWNER = new AuthenticatedFirebasePrincipal("owner", null, null, false);
    private static final LocalDate DATE = LocalDate.parse("2026-11-01");
    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final MedicalReportService medical = mock(MedicalReportService.class);
    private final PersonalContextRetrievalService service = new PersonalContextRetrievalService(mock(HealthSummaryService.class),
            medical, mock(HealthAlertService.class), mock(SensorReadingService.class), mock(DeviceService.class),
            mock(ProfileService.class), reports);

    @Test
    void nameAndFileNameMatchCaseInsensitivelyAndArabicNormalized() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("lipid", "owner", "COMPLETED", DATE, "Lipids", "lipid.pdf"),
                report("cbc", "owner", "COMPLETED", DATE.minusDays(3), "CBC4", "scan_01.pdf"),
                report("arabic", "owner", "COMPLETED", DATE.minusDays(9), "تحاليل رمضان", "x.jpg")));
        when(medical.getReport(OWNER, "cbc")).thenReturn(detail("cbc"));
        when(medical.getReport(OWNER, "arabic")).thenReturn(detail("arabic"));
        var byName = service.retrieveNewestMedicalReportNamed(OWNER, "  cbc4 ");
        assertThat(byName).get().extracting(n -> n.report().contextId()).isEqualTo("cbc");
        assertThat(byName.get().matches()).isEqualTo(1);
        assertThat(service.retrieveNewestMedicalReportNamed(OWNER, "SCAN_01")).get()
                .extracting(n -> n.report().contextId()).isEqualTo("cbc");
        assertThat(service.retrieveNewestMedicalReportNamed(OWNER, "تحاليل رمضانَ")).get()
                .extracting(n -> n.report().contextId()).isEqualTo("arabic");
        assertThat(service.retrieveNewestMedicalReportNamed(OWNER, "cbc")).isEmpty();
    }

    @Test
    void aForeignOrUnfinishedReportIsNeverMatched() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("foreign", "intruder", "COMPLETED", DATE, "CBC4", null),
                report("pending", "owner", "PROCESSING", DATE, "CBC4", null)));
        assertThat(service.retrieveNewestMedicalReportNamed(OWNER, "cbc4")).isEmpty();
        verifyNoInteractions(medical);
    }

    @Test
    void duplicateNamesUseTheNewestAndCountThem() {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(
                report("older", "owner", "COMPLETED", DATE.minusDays(30), "CBC4", null),
                report("newer", "owner", "COMPLETED", DATE, "cbc4", null)));
        when(medical.getReport(OWNER, "newer")).thenReturn(detail("newer"));
        var found = service.retrieveNewestMedicalReportNamed(OWNER, "CBC4").orElseThrow();
        assertThat(found.report().contextId()).isEqualTo("newer");
        assertThat(found.reportDate()).isEqualTo(DATE);
        assertThat(found.matches()).isEqualTo(2);
        verify(medical).getReport(OWNER, "newer");
        verifyNoMoreInteractions(medical);
    }

    @Test
    void searchIsBoundedToTheFiftyNewestCompletedReports() {
        var candidates = new ArrayList<MedicalReportDocument>();
        for (int i = 0; i < 50; i++) candidates.add(report("r" + i, "owner", "COMPLETED", DATE.minusDays(i), "Report " + i, null));
        candidates.add(report("old-cbc", "owner", "COMPLETED", DATE.minusDays(400), "CBC4", null));
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(candidates);
        assertThat(service.retrieveNewestMedicalReportNamed(OWNER, "cbc4")).isEmpty();
        assertThat(PersonalContextRetrievalService.MAX_REPORTS_SEARCHED_FOR_NAME).isEqualTo(50);
        verifyNoInteractions(medical);
    }

    private static MedicalReportDocument report(String id, String uid, String status, LocalDate date, String name, String file) {
        return new MedicalReportDocument(id, uid, id, name, null, List.of(), status, date, Instant.EPOCH, Instant.EPOCH, file,
                null, "NEVER_EMBED_RAW_TEXT", null, null, null, null, null, null, List.of(), null, null);
    }

    private static GetMedicalReportResponse detail(String id) {
        return new GetMedicalReportResponse(id, "Synthetic report", "CBC", List.of("CBC"), "COMPLETED", DATE, Instant.EPOCH,
                Instant.EPOCH, List.of(new BiomarkerResponse("HGB", "Hemoglobin", "CBC", 14.5, "EQ", "g/dL", 13.0, 17.0, "RANGE",
                        "NORMAL", 1)));
    }
}
